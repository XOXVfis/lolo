package pl.farmabot;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

public class FarmaBotClient implements ClientModInitializer {
    public static BotTask BOT;
    private static KeyBinding openKey;

    @Override
    public void onInitializeClient() {
        Config.load();
        BOT = new BotTask();

        openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.farmabot.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, "key.categories.misc"));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            BOT.tick();
            while (openKey.wasPressed()) {
                if (mc.currentScreen == null) mc.setScreen(new FarmaScreen());
            }
        });

        // /farma ... oraz /az ... (te same podkomendy). Jeśli używasz też moda "AZ" na drzewa, używaj /farma.
        // wiadomości z serwera zapisujemy do logów, gdy bot działa (np. "nie możesz tu budować")
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (BOT != null && BOT.running) Log.add("SERWER: " + message.getString());
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(root("farma"));
            dispatcher.register(root("az"));
        });
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> root(String name) {
        return ClientCommandManager.literal(name)
                .executes(ctx -> { openGui(); return 1; })
                .then(ClientCommandManager.literal("gui").executes(ctx -> { openGui(); return 1; }))
                .then(ClientCommandManager.literal("loginy").executes(ctx -> { openLogs(); return 1; }))
                .then(ClientCommandManager.literal("start").executes(ctx -> {
                    String err = BOT.start();
                    say(err == null ? "Bot wystartował." : err);
                    return 1;
                }))
                .then(ClientCommandManager.literal("stop").executes(ctx -> {
                    BOT.stop("Zatrzymano.");
                    say("Bot zatrzymany.");
                    return 1;
                }));
    }

    private static void openGui() {
        MinecraftClient mc = MinecraftClient.getInstance();
        // odroczone, bo czat zamyka się po wykonaniu komendy
        mc.send(() -> mc.setScreen(new FarmaScreen()));
    }

    private static void openLogs() {
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.send(() -> mc.setScreen(new LogScreen()));
    }

    public static void say(String s) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player != null) mc.player.sendMessage(Text.literal("§c[Farma Bot] §f" + s), false);
    }
}
