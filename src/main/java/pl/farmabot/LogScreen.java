package pl.farmabot;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/** Okno z logami bota (/farma loginy). Przycisk "Kopiuj" kopiuje logi do schowka - wklej je w czacie do Claude'a. */
public class LogScreen extends Screen {
    private static final int W = 380, H = 232;
    private int scroll = -1;
    private String note = "";
    private final List<int[]> hits = new ArrayList<>();
    private final List<Runnable> actions = new ArrayList<>();

    public LogScreen() { super(Text.literal("Farma Bot - loginy")); }

    @Override
    public boolean shouldPause() { return false; }

    private void box(DrawContext c, int x, int y, int w, int h, int fill, int border) {
        c.fill(x, y, x + w, y + h, border);
        c.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    private void btn(DrawContext c, int mx, int my, int x, int y, int w, int h, String label, int col, Runnable r) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        box(c, x, y, w, h, hov ? col + 0x00202020 : col, 0xFF4A4A50);
        c.drawText(textRenderer, label, x + (w - textRenderer.getWidth(label)) / 2, y + (h - 8) / 2 + 1, 0xFFFFFFFF, false);
        hits.add(new int[]{x, y, w, h});
        actions.add(r);
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        hits.clear(); actions.clear();
        c.fill(0, 0, width, height, 0xA0000000);
        int x0 = (width - W) / 2, y0 = (height - H) / 2;
        box(c, x0, y0, W, H, 0xF0121214, 0xFFC4161C);
        c.drawText(textRenderer, "Farma Bot - loginy", x0 + 12, y0 + 8, 0xFFFFFFFF, true);

        List<String> all = Log.all();
        int top = y0 + 24, rows = (H - 24 - 36) / 10;
        int maxScroll = Math.max(0, all.size() - rows);
        if (scroll < 0 || scroll > maxScroll) scroll = Math.min(Math.max(scroll, -1), maxScroll);
        int start = scroll < 0 ? maxScroll : scroll;
        box(c, x0 + 6, top - 2, W - 12, rows * 10 + 4, 0xFF0C0C0E, 0xFF2A2A2E);
        if (all.isEmpty()) c.drawText(textRenderer, "Brak logów. Uruchom bota i wróć tutaj.", x0 + 12, top + 2, 0xFF9A9AA2, false);
        for (int i = 0; i < rows && start + i < all.size(); i++) {
            String l = all.get(start + i);
            boolean bad = l.contains("BŁĄD") || l.contains("NIE UDAŁO") || l.contains("Nieosiągaln") || l.contains("Timeout") || l.contains("brak ścieżki");
            boolean ok = l.contains("OK:");
            c.drawText(textRenderer, textRenderer.trimToWidth(l, W - 24), x0 + 10, top + 1 + i * 10,
                    bad ? 0xFFFF6B6B : (ok ? 0xFF6BFF8A : 0xFFD0D0D8), false);
        }
        int by = y0 + H - 28;
        btn(c, mx, my, x0 + 6, by, 150, 18, "Kopiuj ostatnie 250 linii", 0xFF1E7A37, () -> {
            client.keyboard.setClipboard(Log.dump(250));
            note = "Skopiowano! Wklej w czacie (Ctrl+V).";
        });
        btn(c, mx, my, x0 + 162, by, 70, 18, "Wyczyść", 0xFF2A2A2E, () -> { Log.clear(); scroll = -1; note = "Wyczyszczono."; });
        btn(c, mx, my, x0 + W - 76, by, 70, 18, "Zamknij", 0xFF8C141A, this::close);
        c.drawText(textRenderer, note, x0 + 238, by - 10, 0xFFF2B52E, false);
        c.drawText(textRenderer, "Plik: config/farmabot.log", x0 + 12, y0 + H - 8 - 0, 0xFF6A6A72, false);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            for (int i = hits.size() - 1; i >= 0; i--) {
                int[] b = hits.get(i);
                if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) {
                    actions.get(i).run();
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        int rows = (H - 24 - 36) / 10;
        int max = Math.max(0, Log.all().size() - rows);
        int cur = scroll < 0 ? max : scroll;
        scroll = Math.max(0, Math.min(max, cur - (int) Math.signum(v) * 3));
        if (scroll >= max) scroll = -1;
        return true;
    }
}
