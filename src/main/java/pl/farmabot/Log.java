package pl.farmabot;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Proste logi bota: bufor w pamięci (GUI /farma loginy) + plik config/farmabot.log. */
public class Log {
    private static final ArrayDeque<String> LINES = new ArrayDeque<>();
    private static final long T0 = System.currentTimeMillis();

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("farmabot.log");
    }

    public static synchronized void add(String s) {
        long sec = (System.currentTimeMillis() - T0) / 1000;
        String l = String.format("[%02d:%02d] %s", (sec / 60) % 100, sec % 60, s);
        LINES.addLast(l);
        while (LINES.size() > 1000) LINES.removeFirst();
        System.out.println("[FarmaBot] " + s);
        try {
            Files.writeString(file(), l + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception ignored) {
        }
    }

    public static void error(String ctx, Throwable t) {
        add("BŁĄD w " + ctx + ": " + t);
        StackTraceElement[] st = t.getStackTrace();
        for (int i = 0; i < Math.min(6, st.length); i++) add("    at " + st[i]);
    }

    public static synchronized List<String> all() {
        return new ArrayList<>(LINES);
    }

    public static synchronized void clear() {
        LINES.clear();
    }

    /** Nagłówek z konfiguracją i stanem - żeby logi były czytelne po wklejeniu. */
    public static String header() {
        StringBuilder b = new StringBuilder();
        b.append("=== FARMA BOT LOG ===\n");
        try {
            Config c = Config.get();
            MinecraftClient mc = MinecraftClient.getInstance();
            b.append("MC 1.21.6, mod 1.1.1\n");
            if (mc.player != null) b.append("Gracz: ").append(mc.player.getBlockPos().toShortString()).append("\n");
            BotTask bot = FarmaBotClient.BOT;
            if (bot != null) b.append("Bot: running=").append(bot.running).append(", status=").append(bot.status).append("\n");
            String[] n = {"snifer1", "snifer2", "skrz.nasion", "pole1", "pole2", "plon", "jajka", "drabina"};
            for (int i = 0; i < n.length; i++) {
                Config.P p = c.get(i);
                b.append(n[i]).append("=").append(p == null ? "-" : p.str()).append("  ");
            }
            b.append("\nSkrzynek nasion=").append(c.seedChests.size()).append(", plonów=").append(c.yieldChests.size()).append("\n");
            b.append("Funkcje: nasiona=").append(c.takeSeeds).append(" sadz=").append(c.plant).append(" zbiór=").append(c.harvest)
                    .append(" karm=").append(c.feedSniffers).append(" jajka=").append(c.collectEggs)
                    .append(" drop=").append(c.pickupDrops).append(" odkładaj=").append(c.deposit).append("\n");
            b.append("Czasy (s): nasiona=").append(c.seedEvery).append(" karm=").append(c.feedEvery)
                    .append(" sadz=").append(c.plantEvery).append(" zbiór=").append(c.harvestEvery).append("\n");
        } catch (Exception e) {
            b.append("(błąd nagłówka: ").append(e).append(")\n");
        }
        return b.toString();
    }

    public static String dump(int last) {
        List<String> all = all();
        StringBuilder b = new StringBuilder(header());
        b.append("--- ostatnie ").append(Math.min(last, all.size())).append(" linii ---\n");
        for (int i = Math.max(0, all.size() - last); i < all.size(); i++) b.append(all.get(i)).append("\n");
        return b.toString();
    }
}
