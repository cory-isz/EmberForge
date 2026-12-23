"""Build the Bedrock resource pack and Geyser v2 mappings for AltarLegendaryWH items.

Usage: python3 -I build_pack.py <icons_dir> <java_pack_png> <out_dir>
"""
import json
import os
import shutil
import sys
import uuid
import zipfile

# (java item, item_model, bedrock name, display name, handheld)
ITEMS = [
    ("minecraft:netherite_sword", "altar:bone_blade", "bone_blade", "Bone Blade", True),
    ("minecraft:netherite_sword", "altar:bloodlust", "bloodlust", "Bloodlust", True),
    ("minecraft:netherite_sword", "altar:nightpiercer", "nightpiercer", "Nightpiercer", True),
    ("minecraft:netherite_sword", "altar:pure_blade", "pure_blade", "Pure Blade", True),
    ("minecraft:netherite_sword", "altar:shadow_blade", "shadow_blade", "Shadow Blade", True),
    ("minecraft:netherite_sword", "altar:windweaver", "windweaver", "Windweaver", True),
    ("minecraft:netherite_sword", "altar:hyperion", "hyperion", "Hyperion", True),
    ("minecraft:netherite_sword", "altar:wither_blade", "wither_blade", "Wither Blade", True),
    ("minecraft:netherite_sword", "altar:earth_gauntlet", "earth_gauntlet", "Earth Gauntlet", True),
    ("minecraft:netherite_sword", "altar:cutlass", "cutlass", "Cutlass", True),
    ("minecraft:netherite_sword", "altar:echo", "echo", "Echo", True),
    ("minecraft:netherite_sword", "altar:eclipse", "eclipse", "Eclipse", True),
    ("minecraft:crossbow", "altar:vulcan_crossbow", "vulcan_crossbow", "Vulcan's Crossbow", True),
    ("minecraft:crossbow", "altar:pale_gun", "pale_gun", "Pale Gun", True),
    ("minecraft:mace", "minecraft:mace/lv1", "knightfall_lv1", "Knightfall", True),
    ("minecraft:mace", "minecraft:mace/lv2", "knightfall_lv2", "Knightfall", True),
    ("minecraft:mace", "minecraft:mace/lv3", "knightfall_lv3", "Knightfall", True),
    ("minecraft:trident", "altar:frost_scythe", "frost_scythe", "Frost Scythe", True),
    ("minecraft:trident", "altar:wand_of_illusion", "wand_of_illusion", "Wand of Illusion", True),
    ("minecraft:netherite_axe", "altar:paladins_battle_axe", "paladins_battle_axe", "Paladin's Battle Axe", True),
    ("minecraft:clay_ball", "altar:crazyslots", "crazyslots", "Crazy Slots", False),
    ("minecraft:bow", "altar:striker", "striker", "Striker", True),
    ("minecraft:paper", "altar:nuke_remote", "nuke_remote", "Nuke Remote", False),
]

# Fixed UUIDs so a rebuild is seen as the same pack by Bedrock clients.
HEADER_UUID = str(uuid.uuid5(uuid.NAMESPACE_URL, "conquest-smp/altar-bedrock-pack/header"))
MODULE_UUID = str(uuid.uuid5(uuid.NAMESPACE_URL, "conquest-smp/altar-bedrock-pack/module"))


def icon_file(model):
    ns, path = model.split(":", 1)
    return f"{ns}_{path.replace('/', '_')}.png"


def main():
    icons, pack_png, out = sys.argv[1], sys.argv[2], sys.argv[3]
    root = os.path.join(out, "pack")
    if os.path.isdir(root):
        shutil.rmtree(root)
    tex_dir = os.path.join(root, "textures", "items", "conquest_altar")
    os.makedirs(tex_dir)

    texture_data = {}
    mappings = {}
    for java_item, model, name, display, handheld in ITEMS:
        src = os.path.join(icons, icon_file(model))
        if not os.path.isfile(src):
            raise SystemExit(f"missing icon for {model}: {src}")
        shutil.copyfile(src, os.path.join(tex_dir, name + ".png"))
        short = f"conquest_altar_{name}"
        texture_data[short] = {"textures": f"textures/items/conquest_altar/{name}"}
        mappings.setdefault(java_item, []).append({
            "type": "definition",
            "model": model,
            "bedrock_identifier": f"conquest:{name}",
            "display_name": display,
            "bedrock_options": {
                "icon": short,
                "display_handheld": handheld,
                "allow_offhand": True,
            },
        })

    manifest = {
        "format_version": 2,
        "header": {
            "name": "Conquest SMP Altar Items",
            "description": "Bedrock icons for AltarLegendaryWH weapons",
            "uuid": HEADER_UUID,
            "version": [1, 0, 0],
            "min_engine_version": [1, 20, 0],
        },
        "modules": [{
            "type": "resources",
            "uuid": MODULE_UUID,
            "version": [1, 0, 0],
        }],
    }
    with open(os.path.join(root, "manifest.json"), "w") as f:
        json.dump(manifest, f, indent=2)
    with open(os.path.join(root, "textures", "item_texture.json"), "w") as f:
        json.dump({
            "resource_pack_name": "conquest_altar",
            "texture_name": "atlas.items",
            "texture_data": texture_data,
        }, f, indent=2)
    shutil.copyfile(pack_png, os.path.join(root, "pack_icon.png"))

    mcpack = os.path.join(out, "ConquestAltarItems.mcpack")
    with zipfile.ZipFile(mcpack, "w", zipfile.ZIP_DEFLATED) as z:
        for dp, _, fs in os.walk(root):
            for fn in sorted(fs):
                full = os.path.join(dp, fn)
                z.write(full, os.path.relpath(full, root))

    with open(os.path.join(out, "conquest_altar_items.json"), "w") as f:
        json.dump({"format_version": 2, "items": mappings}, f, indent=2)
    print("built", mcpack, len(ITEMS), "items")


if __name__ == "__main__":
    main()
