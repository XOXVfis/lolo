package pl.farmabot;

import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;

/** GUI "Farma Bot" (wersja świąteczna): Hub, Skrzynki, Pole Snifera, Farma, Ustawienia. */
public class FarmaScreen extends Screen {
    private static final Identifier ART = Identifier.of("farmabot", "textures/gui/art.png");
    private static final int W = 380, H = 232;
    private static final int BG = 0xF0121214, RED = 0xFFC4161C, CARD = 0xFF18181B, CB = 0xFF35353A, MUT = 0xFF9A9AA2;
    private static final String[] NAMES = {"Hub", "Skrzynki", "Pole Snifera", "Farma", "Ustawienia"};
    private static final Item[] ICONS = {Items.TORCHFLOWER, Items.CHEST, Items.GRASS_BLOCK, Items.SNIFFER_EGG, Items.COMPARATOR};
    private static final String[] SET_NAMES = {"1. Róg 1 snifery", "2. Róg 2 snifery", "3. Skrzynka nasion",
            "4. Róg 1 pola", "5. Róg 2 pola", "6. Plon (skrzynka)", "7. Jajka (opcja)", "8. Drabina (opcja)"};
    private static final String[] TIME_NAMES = {"Bierz nasiona", "Karm snifery", "Sadź nasiona", "Zbieraj plon"};

    private static int tab = 0, sub = 0, setSub = 0;
    private int scroll = 0;
    private String note = "";
    private final List<Btn> btns = new ArrayList<>();

    private record Btn(int x, int y, int w, int h, Runnable r) {}

    public FarmaScreen() {
        super(Text.literal("Farma Bot"));
    }

    @Override
    public boolean shouldPause() { return false; }

    // ---------- helpers ----------
    private boolean hit(int mx, int my, int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    private void box(DrawContext c, int x, int y, int w, int h, int fill, int border) {
        c.fill(x, y, x + w, y + h, border);
        c.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    private void txt(DrawContext c, String s, int x, int y, int col) {
        c.drawText(textRenderer, s, x, y, col, false);
    }

    private static int light(int col) {
        int r = Math.min(255, ((col >> 16) & 255) + 28), g = Math.min(255, ((col >> 8) & 255) + 28), b = Math.min(255, (col & 255) + 28);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private void btn(DrawContext c, int mx, int my, int x, int y, int w, int h, String label, int col, Runnable r) {
        boolean hov = hit(mx, my, x, y, w, h);
        box(c, x, y, w, h, hov ? light(col) : col, 0xFF4A4A50);
        int tw = textRenderer.getWidth(label);
        txt(c, label, x + (w - tw) / 2, y + (h - 8) / 2 + 1, 0xFFFFFFFF);
        btns.add(new Btn(x, y, w, h, r));
    }

    private void drawArt(DrawContext c, int x, int y) {
        box(c, x - 1, y - 1, 94, 70, 0xFF1A0C0E, 0xFF6B1A1F);
        c.drawTexture(RenderPipelines.GUI_TEXTURED, ART, x, y, 0f, 0f, 92, 68, 276, 204, 276, 204);
    }

    // ---------- dekoracje świąteczne ----------
    private void garland(DrawContext c, int x0, int y0) {
        long t = System.currentTimeMillis();
        int blink = (int) ((t / 450) % 2);
        int[] cols = {0xFFFF4040, 0xFFFFD84A, 0xFF4AFF7A, 0xFF4AB8FF};
        for (int dx = 6; dx < W - 6; dx++) {
            int seg = dx % 38;
            int yy = y0 + 2 + (int) Math.round(3 * Math.sin(Math.PI * seg / 38.0));
            c.fill(x0 + dx, yy, x0 + dx + 1, yy + 1, 0xFF2E7D32);
            if (seg == 19 || (seg == 0 && dx > 6)) {
                int col = cols[((dx / 19) + blink) % 4];
                c.fill(x0 + dx, yy, x0 + dx + 1, yy + 2, 0xFF222222);
                c.fill(x0 + dx - 1, yy + 2, x0 + dx + 2, yy + 5, col);
            }
        }
    }

    private void hat(DrawContext c, int hx, int hy) {
        int R = 0xFFD42A2A, D = 0xFFA01616, Wt = 0xFFF4F4F4;
        c.fill(hx + 7, hy + 3, hx + 15, hy + 5, R);
        c.fill(hx + 5, hy + 5, hx + 17, hy + 8, R);
        c.fill(hx + 3, hy + 8, hx + 19, hy + 11, R);
        c.fill(hx + 14, hy + 1, hx + 21, hy + 4, R);
        c.fill(hx + 19, hy + 2, hx + 23, hy + 6, R);
        c.fill(hx + 22, hy + 4, hx + 27, hy + 9, Wt);
        c.fill(hx + 3, hy + 8, hx + 6, hy + 11, D);
        c.fill(hx + 1, hy + 11, hx + 21, hy + 14, Wt);
    }

    private void tree(DrawContext c, int tx, int ty) {
        int G1 = 0xFF1F7A33, G2 = 0xFF2FA84A;
        c.fill(tx + 6, ty, tx + 9, ty + 3, 0xFFFFD84A);
        c.fill(tx + 6, ty + 3, tx + 9, ty + 5, G2);
        c.fill(tx + 4, ty + 5, tx + 11, ty + 8, G1);
        c.fill(tx + 3, ty + 8, tx + 12, ty + 11, G2);
        c.fill(tx + 1, ty + 11, tx + 14, ty + 14, G1);
        c.fill(tx, ty + 14, tx + 15, ty + 17, G2);
        c.fill(tx + 6, ty + 17, tx + 9, ty + 20, 0xFF6B4423);
        c.fill(tx + 6, ty + 6, tx + 8, ty + 8, 0xFFFF4040);
        c.fill(tx + 4, ty + 10, tx + 6, ty + 12, 0xFFFFD84A);
        c.fill(tx + 9, ty + 12, tx + 11, ty + 14, 0xFF4AB8FF);
        c.fill(tx + 3, ty + 15, tx + 5, ty + 17, 0xFFFF4040);
        c.fill(tx + 10, ty + 15, tx + 12, ty + 17, 0xFFFFD84A);
    }

    private void snow(DrawContext c, int x0, int y0) {
        long t = System.currentTimeMillis();
        for (int i = 0; i < 34; i++) {
            int speed = 28 + (i % 4) * 11;
            double fy = ((t / speed) + i * 37L) % (H - 4);
            double fx = ((i * 97L) % (W - 6)) + Math.sin(t / 700.0 + i) * 5;
            int sx = x0 + 2 + (int) Math.max(0, Math.min(W - 6, fx));
            int sy = y0 + 2 + (int) fy;
            int sz = (i % 3 == 0) ? 2 : 1;
            c.fill(sx, sy, sx + sz, sy + sz, 0xB0FFFFFF);
        }
    }

    // ---------- render ----------
    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        btns.clear();
        c.fill(0, 0, width, height, 0xA0000000);
        int x0 = (width - W) / 2, y0 = (height - H) / 2;
        box(c, x0, y0, W, H, BG, RED);

        Text title = Text.literal("Farma ").formatted(Formatting.WHITE, Formatting.BOLD)
                .append(Text.literal("Bot").formatted(Formatting.RED, Formatting.BOLD));
        c.drawText(textRenderer, title, x0 + 12, y0 + 9, 0xFFFFFFFF, true);
        txt(c, "Anarchia.gg", x0 + 12, y0 + 21, MUT);
        btn(c, mx, my, x0 + W - 22, y0 + 8, 16, 14, "X", 0xFF8C141A, this::close);
        btn(c, mx, my, x0 + W - 74, y0 + 8, 48, 14, "Loginy", 0xFF2A2A2E, () -> client.setScreen(new LogScreen()));
        tree(c, x0 + W - 100, y0 + 10);
        tree(c, x0 + W - 122, y0 + 14);

        for (int i = 0; i < 5; i++) {
            int bx = x0 + 6, by = y0 + 34 + i * 24;
            boolean sel = tab == i;
            boolean hov = hit(mx, my, bx, by, 96, 22);
            box(c, bx, by, 96, 22, sel ? 0xFF2A1013 : (hov ? 0xFF222226 : 0xFF161618), sel ? RED : 0xFF161618);
            c.drawItem(new ItemStack(ICONS[i]), bx + 3, by + 3);
            txt(c, NAMES[i], bx + 24, by + 7, sel ? 0xFFFFFFFF : 0xFFB8B8C0);
            final int ti = i;
            btns.add(new Btn(bx, by, 96, 22, () -> { tab = ti; scroll = 0; note = ""; }));
        }
        drawArt(c, x0 + 7, y0 + 158);

        int cx = x0 + 108, cy = y0 + 34, cw = W - 114;
        box(c, cx, cy, cw, H - 40, 0xFF141416, 0xFF2A2A2E);
        switch (tab) {
            case 0: hub(c, mx, my, cx, cy, cw); break;
            case 1: chests(c, mx, my, cx, cy, cw); break;
            case 2: area(c, mx, my, cx, cy, cw, "Pole Snifera", "Zaznacz dwa rogi pola, gdzie są snifery. Patrz na blok w rogu i kliknij.", 0, 1); break;
            case 3: area(c, mx, my, cx, cy, cw, "Farma Snifery", "Zaznacz dwa rogi farmy, gdzie bot sadzi i zbiera nasiona (farmland).", 3, 4); break;
            default: settings(c, mx, my, cx, cy, cw); break;
        }
        txt(c, textRenderer.trimToWidth(note, cw - 8), cx + 6, y0 + H - 12, 0xFFF2B52E);

        // świąteczne dodatki (na wierzchu, nie zmieniają układu)
        garland(c, x0, y0);
        hat(c, x0 + 6, y0 - 8);
        snow(c, x0, y0);
    }

    // ---------- Hub ----------
    private void hub(DrawContext c, int mx, int my, int x, int y, int w) {
        BotTask b = FarmaBotClient.BOT;
        Config cf = Config.get();
        box(c, x + 4, y + 4, w - 8, 54, CARD, CB);
        txt(c, "Status bota:", x + 10, y + 9, MUT);
        txt(c, b.running ? "RUNNING" : "STOPPED", x + 10, y + 20, b.running ? 0xFF4CD964 : 0xFFFF4047);
        txt(c, "Uptime:", x + w - 80, y + 9, MUT);
        txt(c, b.uptime(), x + w - 80, y + 20, 0xFFFFFFFF);
        int bw = (w - 28) / 2;
        btn(c, mx, my, x + 10, y + 34, bw, 18, "> Start", 0xFF1E7A37, () -> {
            String err = b.start();
            if (err == null) { note = ""; close(); } else note = err;
        });
        btn(c, mx, my, x + 18 + bw, y + 34, bw, 18, "[] Stop", 0xFF8C141A, () -> { b.stop("Zatrzymano."); note = "Bot zatrzymany."; });

        box(c, x + 4, y + 62, w - 8, 60, CARD, CB);
        int n = cf.configured();
        txt(c, "Konfiguracja: " + n + "/" + cf.total(), x + 10, y + 67, 0xFFFFFFFF);
        c.fill(x + 10, y + 79, x + w - 10, y + 83, 0xFF2A2A2E);
        int tot = Math.max(1, cf.total());
        c.fill(x + 10, y + 79, x + 10 + (w - 20) * n / tot, y + 83, RED);
        btn(c, mx, my, x + 10, y + 90, bw, 16, (cf.feedSniffers ? "[X] " : "[ ] ") + "Karm snifery", 0xFF2A2A2E,
                () -> { cf.feedSniffers = !cf.feedSniffers; Config.save(); });
        btn(c, mx, my, x + 18 + bw, y + 90, bw, 16, (cf.collectEggs ? "[X] " : "[ ] ") + "Zbieraj jajka", 0xFF2A2A2E,
                () -> { cf.collectEggs = !cf.collectEggs; Config.save(); });
        txt(c, textRenderer.trimToWidth(b.status, w - 20), x + 10, y + 110, 0xFFF2B52E);

        box(c, x + 4, y + 126, w - 8, 60, CARD, CB);
        txt(c, "Informacje", x + 10, y + 131, 0xFFFFFFFF);
        txt(c, "+ Sadzi, zbiera i odkłada plony", x + 10, y + 144, 0xFF4CD964);
        txt(c, "+ Omija ściany, schodzi po drabinie", x + 10, y + 155, 0xFF4CD964);
        txt(c, "+ Problem? /farma loginy", x + 10, y + 166, 0xFF4CD964);
    }

    // ---------- Skrzynki ----------
    private void chests(DrawContext c, int mx, int my, int x, int y, int w) {
        Config cf = Config.get();
        int bw = (w - 16) / 2;
        btn(c, mx, my, x + 4, y + 4, bw, 16, "Nasiona", sub == 0 ? 0xFF8C141A : 0xFF2A2A2E, () -> { sub = 0; scroll = 0; });
        btn(c, mx, my, x + 12 + bw, y + 4, bw, 16, "Plony", sub == 1 ? 0xFF8C141A : 0xFF2A2A2E, () -> { sub = 1; scroll = 0; });
        List<Config.P> l = sub == 0 ? cf.seedChests : cf.yieldChests;
        txt(c, sub == 0 ? "Skrzynki, do których wpadają nasiona." : "Skrzynki na plony (kolejna, gdy pełna).", x + 6, y + 25, MUT);
        int rows = 6;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, l.size() - rows)));
        for (int i = 0; i < rows; i++) {
            int idx = scroll + i;
            if (idx >= l.size()) break;
            int ry = y + 38 + i * 18;
            box(c, x + 4, ry, w - 8, 16, CARD, CB);
            txt(c, "#" + (idx + 1) + "   " + l.get(idx).str(), x + 10, ry + 4, 0xFFFFFFFF);
            final int di = idx;
            btn(c, mx, my, x + w - 24, ry + 1, 16, 14, "x", 0xFF8C141A, () -> { l.remove(di); Config.save(); });
        }
        if (l.isEmpty()) txt(c, "Brak skrzynek. Dodaj poniżej.", x + 10, y + 42, MUT);
        btn(c, mx, my, x + 4, y + 150, w - 8, 18, "+ Zaznacz skrzynkę (patrz na nią)", 0xFF2A2A2E, () -> {
            l.add(new Config.P(Config.aim()));
            Config.save();
            note = "Dodano skrzynkę (" + l.size() + ").";
        });
        txt(c, "Rolka myszy przewija listę.", x + 6, y + 172, MUT);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            for (int i = btns.size() - 1; i >= 0; i--) {
                Btn b = btns.get(i);
                if (mx >= b.x() && mx < b.x() + b.w() && my >= b.y() && my < b.y() + b.h()) {
                    b.r().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        scroll -= (int) Math.signum(v);
        return true;
    }

    // ---------- Pole Snifera / Farma ----------
    private void area(DrawContext c, int mx, int my, int x, int y, int w, String title, String desc, int i1, int i2) {
        Config cf = Config.get();
        box(c, x + 4, y + 4, w - 8, 120, CARD, CB);
        c.drawText(textRenderer, Text.literal(title).formatted(Formatting.BOLD), x + 10, y + 10, 0xFFFFFFFF, false);
        int yy = y + 24;
        for (OrderedText ot : textRenderer.wrapLines(Text.literal(desc), w - 28)) {
            c.drawText(textRenderer, ot, x + 10, yy, MUT, false);
            yy += 10;
        }
        Config.P p1 = cf.get(i1), p2 = cf.get(i2);
        txt(c, "Róg 1: " + (p1 == null ? "-" : p1.str()), x + 10, y + 64, p1 == null ? MUT : 0xFF4CD964);
        txt(c, "Róg 2: " + (p2 == null ? "-" : p2.str()), x + 10, y + 76, p2 == null ? MUT : 0xFF4CD964);
        String label = p1 == null ? "Zaznacz róg 1" : (p2 == null ? "Zaznacz róg 2" : "Zaznacz od nowa");
        btn(c, mx, my, x + 10, y + 92, w - 28, 18, label, 0xFF2A2A2E, () -> {
            if (cf.get(i1) == null || cf.get(i2) != null) {
                cf.clear(i2);
                cf.set(i1, new Config.P(Config.aim()));
                note = "Róg 1 ustawiony. Spójrz na drugi róg i kliknij ponownie.";
            } else {
                cf.set(i2, new Config.P(Config.aim()));
                note = "Róg 2 ustawiony.";
            }
            Config.save();
        });
    }

    // ---------- Ustawienia ----------
    private static String fmt(int sec) {
        if (sec == 0) return "bez przerwy";
        if (sec < 60) return sec + " s";
        return (sec / 60) + " min" + (sec % 60 == 0 ? "" : " " + (sec % 60) + " s");
    }

    private void settings(DrawContext c, int mx, int my, int x, int y, int w) {
        Config cf = Config.get();
        int bw = (w - 20) / 3;
        String[] subs = {"Pozycje", "Funkcje", "Czasy"};
        for (int i = 0; i < 3; i++) {
            final int si = i;
            btn(c, mx, my, x + 4 + i * (bw + 4), y + 4, bw, 16, subs[i], setSub == i ? 0xFF8C141A : 0xFF2A2A2E, () -> setSub = si);
        }

        if (setSub == 0) {
            for (int i = 0; i < 8; i++) {
                int ry = y + 24 + i * 20;
                box(c, x + 4, ry, w - 8, 18, CARD, CB);
                boolean req = cf.required(i);
                txt(c, SET_NAMES[i], x + 9, ry + 5, req ? 0xFFFFFFFF : 0xFF8A8A92);
                Config.P p = cf.get(i);
                txt(c, p == null ? "-" : p.str(), x + 112, ry + 5, p == null ? MUT : 0xFF4CD964);
                final int si = i;
                btn(c, mx, my, x + w - 66, ry + 2, 44, 14, "Ustaw", 0xFF2A2A2E, () -> {
                    cf.set(si, new Config.P(Config.aim()));
                    Config.save();
                    note = SET_NAMES[si].substring(3) + " ustawiono.";
                });
                btn(c, mx, my, x + w - 20, ry + 2, 14, 14, "x", 0xFF8C141A, () -> { cf.clear(si); Config.save(); });
            }
        } else if (setSub == 1) {
            for (int i = 0; i < 7; i++) {
                int ry = y + 26 + i * 22;
                box(c, x + 4, ry, w - 8, 20, CARD, CB);
                txt(c, Config.FEATURE_NAMES[i], x + 9, ry + 6, 0xFFFFFFFF);
                boolean on = cf.feature(i);
                final int fi = i;
                btn(c, mx, my, x + w - 56, ry + 3, 48, 14, on ? "WŁ" : "WYŁ", on ? 0xFF1E7A37 : 0xFF8C141A, () -> {
                    cf.toggleFeature(fi);
                    Config.save();
                });
            }
        } else {
            txt(c, "Przerwa między rundami:", x + 6, y + 26, MUT);
            for (int i = 0; i < 4; i++) {
                int ry = y + 40 + i * 26;
                box(c, x + 4, ry, w - 8, 22, CARD, CB);
                txt(c, TIME_NAMES[i] + " co", x + 9, ry + 7, 0xFFFFFFFF);
                txt(c, fmt(cf.timing(i)), x + w - 112, ry + 7, 0xFF4CD964);
                final int ti = i;
                btn(c, mx, my, x + w - 46, ry + 3, 18, 16, "-", 0xFF2A2A2E, () -> {
                    cf.setTiming(ti, cf.timing(ti) - (hasShiftDown() ? 30 : 5));
                    Config.save();
                });
                btn(c, mx, my, x + w - 24, ry + 3, 18, 16, "+", 0xFF2A2A2E, () -> {
                    cf.setTiming(ti, cf.timing(ti) + (hasShiftDown() ? 30 : 5));
                    Config.save();
                });
            }
            txt(c, "Klik: 5 s, Shift: 30 s. 0 = bez przerwy.", x + 6, y + 148, MUT);
        }
    }
}
