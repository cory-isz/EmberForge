"""Render Java item models (cuboid elements) to Bedrock inventory icons.

Usage: python3 -I render.py <java_pack_dir> <out_dir> <item_model_id> [...]
Each icon is saved as <out_dir>/<namespace>_<path with / as _>.png
"""
import json
import math
import os
import sys

import numpy as np
from PIL import Image

SIZE = 64          # final icon size
SS = 4             # supersampling factor
R = SIZE * SS


def split_id(ref, default_ns="minecraft"):
    if ":" in ref:
        ns, path = ref.split(":", 1)
    else:
        ns, path = default_ns, ref
    return ns, path


def load_json(path):
    with open(path, encoding="utf-8") as f:
        return json.load(f)


def pick_static_model(node):
    """Walk an item model definition and return one plain model ref."""
    t = node.get("type", "").replace("minecraft:", "")
    if t == "model":
        return node["model"]
    if t == "condition":
        return pick_static_model(node["on_false"])
    if t == "range_dispatch":
        if "fallback" in node:
            return pick_static_model(node["fallback"])
        return pick_static_model(node["entries"][0]["model"])
    if t == "select":
        if "fallback" in node:
            return pick_static_model(node["fallback"])
        return pick_static_model(node["cases"][0]["model"])
    if t == "composite":
        return pick_static_model(node["models"][0])
    raise ValueError("unsupported item model node: %r" % t)


def resolve_model(pack, ref):
    """Merge a model with its parents. Returns dict with textures, elements, display."""
    merged = {"textures": {}, "elements": None, "display": {}, "parent_chain": []}
    seen = 0
    while ref and seen < 10:
        seen += 1
        ns, path = split_id(ref)
        merged["parent_chain"].append(f"{ns}:{path}")
        fp = os.path.join(pack, "assets", ns, "models", path + ".json")
        if not os.path.isfile(fp):
            break
        m = load_json(fp)
        for k, v in m.get("textures", {}).items():
            merged["textures"].setdefault(k, v)
        if merged["elements"] is None and "elements" in m:
            merged["elements"] = m["elements"]
        for k, v in m.get("display", {}).items():
            merged["display"].setdefault(k, v)
        ref = m.get("parent")
    return merged


def resolve_tex(textures, key, depth=0):
    v = textures.get(key.lstrip("#"))
    if v is None or depth > 10:
        return None
    if v.startswith("#"):
        return resolve_tex(textures, v, depth + 1)
    return v


def load_texture(pack, ref):
    ns, path = split_id(ref)
    fp = os.path.join(pack, "assets", ns, "textures", path + ".png")
    img = Image.open(fp).convert("RGBA")
    w, h = img.size
    arr = np.asarray(img).astype(np.float32) / 255.0
    if os.path.isfile(fp + ".mcmeta") and h > w and h % w == 0:
        # Animated: use the brightest non-empty frame as the still icon.
        best, best_score = arr[:w], -1.0
        for i in range(h // w):
            fr = arr[i * w:(i + 1) * w]
            vis = fr[..., 3] > 0.5
            if vis.any():
                score = float(fr[..., :3][vis].mean())
                if score > best_score:
                    best, best_score = fr, score
        arr = best
    return arr


def rot_matrix(axis, deg):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    if axis == "x":
        return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])
    if axis == "y":
        return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])
    return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])


def face_corners(d, f, t):
    fx, fy, fz = f
    tx, ty, tz = t
    return {
        "north": [(tx, ty, fz), (fx, ty, fz), (fx, fy, fz), (tx, fy, fz)],
        "south": [(fx, ty, tz), (tx, ty, tz), (tx, fy, tz), (fx, fy, tz)],
        "east": [(tx, ty, tz), (tx, ty, fz), (tx, fy, fz), (tx, fy, tz)],
        "west": [(fx, ty, fz), (fx, ty, tz), (fx, fy, tz), (fx, fy, fz)],
        "up": [(fx, ty, fz), (tx, ty, fz), (tx, ty, tz), (fx, ty, tz)],
        "down": [(fx, fy, tz), (tx, fy, tz), (tx, fy, fz), (fx, fy, fz)],
    }[d]


def default_uv(d, f, t):
    fx, fy, fz = f
    tx, ty, tz = t
    if d in ("north", "south"):
        return [fx, 16 - ty, tx, 16 - fy]
    if d in ("east", "west"):
        return [fz, 16 - ty, tz, 16 - fy]
    return [fx, fz, tx, tz]


SHADE = {"up": 1.0, "down": 0.55, "north": 0.85, "south": 0.85, "east": 0.7, "west": 0.7}


def render(pack, item_model):
    ns, path = split_id(item_model)
    idef = load_json(os.path.join(pack, "assets", ns, "items", path + ".json"))
    model_ref = pick_static_model(idef["model"])
    m = resolve_model(pack, model_ref)

    # Flat item (item/generated): the layer0 texture is the icon.
    if not m["elements"]:
        tex = resolve_tex(m["textures"], "layer0")
        img = Image.fromarray((load_texture(pack, tex) * 255).astype(np.uint8))
        return img.resize((SIZE, SIZE), Image.NEAREST)

    gui = m["display"].get("gui", {})
    g_rot = gui.get("rotation", [0, 0, 0])
    g_tr = np.array(gui.get("translation", [0, 0, 0]), dtype=float)
    g_sc = np.array(gui.get("scale", [1, 1, 1]), dtype=float)
    G = rot_matrix("x", g_rot[0]) @ rot_matrix("y", g_rot[1]) @ rot_matrix("z", g_rot[2])

    tex_cache = {}
    quads = []  # (screen_pts[4x3], uv[4x2], texarray, shade)
    for el in m["elements"]:
        f, t = el["from"], el["to"]
        er = el.get("rotation")
        for d, face in el.get("faces", {}).items():
            tref = resolve_tex(m["textures"], face.get("texture", ""))
            if tref is None:
                continue
            if tref not in tex_cache:
                try:
                    tex_cache[tref] = load_texture(pack, tref)
                except FileNotFoundError:
                    tex_cache[tref] = None
            tex = tex_cache[tref]
            if tex is None:
                continue
            pts = np.array(face_corners(d, f, t), dtype=float)
            if er and er.get("angle", 0):
                o = np.array(er["origin"], dtype=float)
                pts = (rot_matrix(er["axis"], er["angle"]) @ (pts - o).T).T + o
            # display transform about the model centre
            pts = (G @ ((pts - 8.0) * g_sc).T).T + 8.0 + g_tr
            u1, v1, u2, v2 = face.get("uv", default_uv(d, f, t))
            uv = [(u1, v1), (u2, v1), (u2, v2), (u1, v2)]
            k = (face.get("rotation", 0) // 90) % 4
            uv = uv[k:] + uv[:k]
            quads.append((pts, np.array(uv, dtype=float) / 16.0, tex, SHADE[d]))

    if not quads:
        raise ValueError("no drawable faces")

    allp = np.concatenate([q[0] for q in quads])
    lo, hi = allp[:, :2].min(0), allp[:, :2].max(0)
    span = max(hi - lo) or 1.0
    scale = (R * 0.92) / span
    centre = (lo + hi) / 2

    color = np.zeros((R, R, 4), dtype=np.float32)
    zbuf = np.full((R, R), -1e9, dtype=np.float32)

    def to_screen(p):
        x = (p[:, 0] - centre[0]) * scale + R / 2
        y = R / 2 - (p[:, 1] - centre[1]) * scale
        return np.stack([x, y, p[:, 2]], 1)

    for pts, uv, tex, shade in quads:
        s = to_screen(pts)
        th, tw = tex.shape[:2]
        for tri in ((0, 1, 2), (0, 2, 3)):
            a, b, c = s[list(tri)]
            ua, ub, uc = uv[list(tri)]
            x0 = int(max(0, math.floor(min(a[0], b[0], c[0]))))
            x1 = int(min(R - 1, math.ceil(max(a[0], b[0], c[0]))))
            y0 = int(max(0, math.floor(min(a[1], b[1], c[1]))))
            y1 = int(min(R - 1, math.ceil(max(a[1], b[1], c[1]))))
            if x1 < x0 or y1 < y0:
                continue
            den = (b[1] - c[1]) * (a[0] - c[0]) + (c[0] - b[0]) * (a[1] - c[1])
            if abs(den) < 1e-9:
                continue
            ys, xs = np.mgrid[y0:y1 + 1, x0:x1 + 1]
            px, py = xs + 0.5, ys + 0.5
            w0 = ((b[1] - c[1]) * (px - c[0]) + (c[0] - b[0]) * (py - c[1])) / den
            w1 = ((c[1] - a[1]) * (px - c[0]) + (a[0] - c[0]) * (py - c[1])) / den
            w2 = 1 - w0 - w1
            inside = (w0 >= -1e-4) & (w1 >= -1e-4) & (w2 >= -1e-4)
            if not inside.any():
                continue
            z = w0 * a[2] + w1 * b[2] + w2 * c[2]
            u = w0 * ua[0] + w1 * ub[0] + w2 * uc[0]
            v = w0 * ua[1] + w1 * ub[1] + w2 * uc[1]
            tx = np.clip((u * tw).astype(int), 0, tw - 1)
            ty = np.clip((v * th).astype(int), 0, th - 1)
            texel = tex[ty, tx]
            region = zbuf[y0:y1 + 1, x0:x1 + 1]
            ok = inside & (texel[..., 3] > 0.5) & (z > region)
            region[ok] = z[ok]
            cregion = color[y0:y1 + 1, x0:x1 + 1]
            rgb = texel[..., :3] * shade
            cregion[ok, :3] = rgb[ok]
            cregion[ok, 3] = 1.0

    img = Image.fromarray((color * 255).astype(np.uint8), "RGBA")
    # Crop to what was actually drawn, so invisible faces don't shrink the icon.
    box = img.getchannel("A").getbbox()
    if box:
        img = img.crop(box)
        side = int(max(img.size) / 0.92)
        sq = Image.new("RGBA", (side, side), (0, 0, 0, 0))
        sq.paste(img, ((side - img.width) // 2, (side - img.height) // 2))
        img = sq
    return img.resize((SIZE, SIZE), Image.BOX)


def main():
    pack, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    for mid in sys.argv[3:]:
        ns, path = split_id(mid)
        name = f"{ns}_{path.replace('/', '_')}"
        try:
            render(pack, mid).save(os.path.join(out, name + ".png"))
            print("ok", mid)
        except Exception as e:  # report and keep going
            print("FAIL", mid, type(e).__name__, e)


if __name__ == "__main__":
    main()
