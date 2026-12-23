package pl.farmabot;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class Config {
    public static class P {
        public int x, y, z;
        public P() {}
        public P(BlockPos p) { x = p.getX(); y = p.getY(); z = p.getZ(); }
        public BlockPos pos() { return new BlockPos(x, y, z); }
        public String str() { return x + " " + y + " " + z; }
    }

    public P sn1, sn2, fa1, fa2, eggChest, ladder;
    public List<P> seedChests = new ArrayList<>();
    public List<P> yieldChests = new ArrayList<>();

    // funkcje (włącz/wyłącz)
    public boolean takeSeeds = true;
    public boolean plant = true;
    public boolean harvest = true;
    public boolean feedSniffers = false;
    public boolean collectEggs = false;
    public boolean pickupDrops = true;
    public boolean deposit = true;

    // przerwy między rundami (sekundy), 0 = bez przerwy
    public int seedEvery = 60, feedEvery = 120, plantEvery = 10, harvestEvery = 10;

    public static final String[] FEATURE_NAMES = {"Bierz nasiona ze skrzynki", "Sadź nasiona", "Zbieraj plon",
            "Karm snifery", "Zbieraj jajka", "Podnoś przedmioty", "Odkładaj do skrzynek"};

    public boolean feature(int i) {
        switch (i) {
            case 0: return takeSeeds;
            case 1: return plant;
            case 2: return harvest;
            case 3: return feedSniffers;
            case 4: return collectEggs;
            case 5: return pickupDrops;
            default: return deposit;
        }
    }

    public void toggleFeature(int i) {
        switch (i) {
            case 0: takeSeeds = !takeSeeds; break;
            case 1: plant = !plant; break;
            case 2: harvest = !harvest; break;
            case 3: feedSniffers = !feedSniffers; break;
            case 4: collectEggs = !collectEggs; break;
            case 5: pickupDrops = !pickupDrops; break;
            default: deposit = !deposit; break;
        }
    }

    public int timing(int i) {
        switch (i) {
            case 0: return seedEvery;
            case 1: return feedEvery;
            case 2: return plantEvery;
            default: return harvestEvery;
        }
    }

    public void setTiming(int i, int v) {
        v = Math.max(0, Math.min(3600, v));
        switch (i) {
            case 0: seedEvery = v; break;
            case 1: feedEvery = v; break;
            case 2: plantEvery = v; break;
            default: harvestEvery = v; break;
        }
    }

    private static Config inst;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("farmabot.json");
    }

    public static Config get() {
        if (inst == null) load();
        return inst;
    }

    public static void load() {
        try {
            if (Files.exists(file())) inst = GSON.fromJson(Files.readString(file()), Config.class);
        } catch (Exception e) {
            e.printStackTrace();
        }
        if (inst == null) inst = new Config();
        if (inst.seedChests == null) inst.seedChests = new ArrayList<>();
        if (inst.yieldChests == null) inst.yieldChests = new ArrayList<>();
    }

    public static void save() {
        try {
            Files.writeString(file(), GSON.toJson(get()));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // Pozycje 0..7: 0 róg1 snifery, 1 róg2 snifery, 2 skrzynka nasion, 3 róg1 pola, 4 róg2 pola,
    // 5 plon (skrzynka), 6 jajka (skrzynka), 7 drabina
    public P get(int i) {
        switch (i) {
            case 0: return sn1;
            case 1: return sn2;
            case 2: return seedChests.isEmpty() ? null : seedChests.get(0);
            case 3: return fa1;
            case 4: return fa2;
            case 5: return yieldChests.isEmpty() ? null : yieldChests.get(0);
            case 6: return eggChest;
            default: return ladder;
        }
    }

    public void set(int i, P p) {
        switch (i) {
            case 0: sn1 = p; break;
            case 1: sn2 = p; break;
            case 2: if (seedChests.isEmpty()) seedChests.add(p); else seedChests.set(0, p); break;
            case 3: fa1 = p; break;
            case 4: fa2 = p; break;
            case 5: if (yieldChests.isEmpty()) yieldChests.add(p); else yieldChests.set(0, p); break;
            case 6: eggChest = p; break;
            default: ladder = p; break;
        }
    }

    public void clear(int i) {
        switch (i) {
            case 2: if (!seedChests.isEmpty()) seedChests.remove(0); break;
            case 5: if (!yieldChests.isEmpty()) yieldChests.remove(0); break;
            default: set(i, null); break;
        }
    }

    /** Czy dana pozycja jest wymagana przy aktualnie włączonych funkcjach. */
    public boolean required(int i) {
        switch (i) {
            case 0: case 1: return feedSniffers || collectEggs;
            case 2: return takeSeeds;
            case 3: case 4: return plant || harvest;
            case 5: return deposit;
            default: return false;
        }
    }

    public int configured() {
        int n = 0;
        for (int i = 0; i < 6; i++) if (required(i) && get(i) != null) n++;
        return n;
    }

    public int total() {
        int n = 0;
        for (int i = 0; i < 6; i++) if (required(i)) n++;
        return n;
    }

    public String missing() {
        String[] names = {"Róg 1 snifery", "Róg 2 snifery", "Skrzynka nasion", "Róg 1 pola", "Róg 2 pola", "Plon (skrzynka)"};
        for (int i = 0; i < 6; i++) if (required(i) && get(i) == null) return "Brakuje: " + names[i];
        if (!(takeSeeds || plant || harvest || feedSniffers || collectEggs || pickupDrops || deposit)) return "Włącz jakąś funkcję w Ustawienia -> Funkcje.";
        return null;
    }

    /** Blok, na który patrzysz (do 4.5 bloku); jeśli brak - blok pod nogami. */
    public static BlockPos aim() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.crosshairTarget instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK) {
            return b.getBlockPos();
        }
        return mc.player.getBlockPos().down();
    }
}
