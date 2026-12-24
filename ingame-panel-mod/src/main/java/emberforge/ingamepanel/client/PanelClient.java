package emberforge.ingamepanel.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public final class PanelClient implements ClientModInitializer {
    private static KeyBinding openKey;
    private static boolean openNextTick;

    @Override
    public void onInitializeClient() {
        PayloadTypeRegistry.playC2S().register(PanelPayload.ID, PanelPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(PanelPayload.ID, PanelPayload.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(PanelPayload.ID,
                (payload, context) -> context.client().execute(() -> PanelNet.receive(payload.data())));

        openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.ingamepanel.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_BRACKET,
                KeyBinding.Category.create(Identifier.of("ingamepanel", "main"))));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("ipanel").executes(ctx -> {
                    openNextTick = true; // the chat screen closes after the command, so open next tick
                    return 1;
                })));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openKey.wasPressed()) {
                if (client.currentScreen == null) open(client);
            }
            if (openNextTick) {
                openNextTick = false;
                open(client);
            }
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(PanelState::reset));
    }

    public static void open(MinecraftClient client) {
        if (client.player == null) return;
        client.setScreen(new PanelScreen());
    }
}
