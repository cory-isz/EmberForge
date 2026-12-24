package emberforge.ingamepanel.client;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Raw bytes on the ingamepanel:main channel, the same bytes the Paper plugin reads and writes. */
public record PanelPayload(byte[] data) implements CustomPayload {
    public static final CustomPayload.Id<PanelPayload> ID = new CustomPayload.Id<>(Identifier.of("ingamepanel", "main"));

    public static final PacketCodec<RegistryByteBuf, PanelPayload> CODEC = PacketCodec.of(
            (value, buf) -> buf.writeBytes(value.data()),
            buf -> {
                byte[] b = new byte[buf.readableBytes()];
                buf.readBytes(b);
                return new PanelPayload(b);
            });

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
