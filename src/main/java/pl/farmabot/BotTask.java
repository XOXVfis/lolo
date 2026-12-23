package pl.farmabot;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.passive.SnifferEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.state.property.Properties;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.*;
import java.util.function.Predicate;

/**
 * Główna logika bota (maszyna stanów wołana co tick klienta).
 * Pętla: nasiona ze skrzynki -> sadzenie -> zbiór -> (karmienie, jajka) -> odkładanie do skrzynek.
 * Chodzenie: Nav (A*, ściany, drabina). Wszystko loguje do Log (komenda /farma loginy).
 */
public class BotTask {
    enum Job { NONE, BREAK, PLANT, FEED, COLLECT, CHEST }

    private static final int JOB_MAX = 900;

    private final MinecraftClient mc = MinecraftClient.getInstance();
    private final Random rnd = new Random();
    private final Nav nav = new Nav();

    public boolean running = false;
    public String status = "Bot zatrzymany.";
    private long startMs;

    private long tick;
    private int delay, jobTicks;
    private Job job = Job.NONE;

    private BlockPos target;
    private SnifferEntity feedTarget;
    private ItemEntity dropTarget;
    private BlockPos breaking;
    private int plantTries;

    private final Set<BlockPos> skip = new HashSet<>();
    private final Set<BlockPos> fullChests = new HashSet<>();
    private final Map<UUID, Long> fedAt = new HashMap<>();
    private long nextSeedCheck, nextFeed, nextPlant, nextHarvest, noCollectUntil;

    private List<BlockPos> chestList = new ArrayList<>();
    private boolean chestTake;
    private Predicate<ItemStack> chestFilter;
    private int chestIdx, chestStage, chestWait, chestRetry, chestClicks;
    private boolean tookAny;

    static boolean isSeed(ItemStack s) { return s.isOf(Items.TORCHFLOWER_SEEDS) || s.isOf(Items.PITCHER_POD); }
    static boolean isTorchSeed(ItemStack s) { return s.isOf(Items.TORCHFLOWER_SEEDS); }
    static boolean isYield(ItemStack s) { return s.isOf(Items.TORCHFLOWER) || s.isOf(Items.PITCHER_PLANT); }
    static boolean isEgg(ItemStack s) { return s.isOf(Items.SNIFFER_EGG); }

    // ---------- start / stop ----------
    public String start() {
        if (mc.player == null || mc.world == null) return "Wejdź najpierw do gry.";
        Config c = Config.get();
        String m = c.missing();
        if (m != null) return m;
        Region field = region(c.fa1, c.fa2);
        if (field != null && field.volume() > 300_000) return "Pole farmy jest za duże (max ok. 300 tys. bloków).";
        skip.clear(); fullChests.clear(); fedAt.clear();
        nextSeedCheck = 0; nextFeed = 0; nextPlant = 0; nextHarvest = 0; noCollectUntil = 0;
        job = Job.NONE; delay = 0; breaking = null;
        nav.reset();
        running = true;
        startMs = System.currentTimeMillis();
        status = "Start...";
        Log.add("=== START === gracz " + mc.player.getBlockPos().toShortString());
        return null;
    }

    public void stop(String why) {
        if (running) Log.add("=== STOP === " + why);
        running = false;
        status = why;
        job = Job.NONE;
        nav.reset();
        if (mc.interactionManager != null) mc.interactionManager.cancelBlockBreaking();
        breaking = null;
        if (mc.player != null && mc.player.currentScreenHandler != mc.player.playerScreenHandler) {
            mc.player.closeHandledScreen();
        }
    }

    public String uptime() {
        if (!running) return "0min";
        long s = (System.currentTimeMillis() - startMs) / 1000;
        return (s / 60) + "min " + (s % 60) + "s";
    }

    // ---------- tick ----------
    public void tick() {
        tick++;
        if (!running) return;
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null || mc.interactionManager == null) { running = false; return; }
        if (!p.isAlive()) { stop("Gracz nie żyje - zatrzymano."); return; }
        if (tick % 200 == 0) {
            Log.add("STAN: " + status + " | job=" + job + " | poz=" + p.getBlockPos().toShortString()
                    + " | nasiona=" + count(BotTask::isSeed) + " plon=" + count(BotTask::isYield)
                    + " jajka=" + count(BotTask::isEgg) + " wolne=" + emptySlots());
        }
        if (delay > 0) { delay--; return; }
        boolean container = p.currentScreenHandler != p.playerScreenHandler;
        if (mc.currentScreen != null && !container) { nav.stopMove(); return; } // pauza gdy otwarte inne GUI
        if (tick % 6000 == 0) skip.clear();
        try {
            switch (job) {
                case NONE: decide(); break;
                case BREAK: doBreak(); break;
                case PLANT: doPlant(); break;
                case FEED: doFeed(); break;
                case COLLECT: doCollect(); break;
                case CHEST: doChest(); break;
            }
        } catch (Exception e) {
            Log.error("tick/" + job, e);
            stop("Błąd: " + e.getClass().getSimpleName() + " - wpisz /farma loginy");
            FarmaBotClient.say("Błąd bota. Wpisz /farma loginy i wyślij mi logi.");
        }
    }

    // ---------- decyzje ----------
    private Region region(Config.P a, Config.P b) { return (a == null || b == null) ? null : new Region(a, b); }

    private void decide() {
        Config c = Config.get();
        Region field = region(c.fa1, c.fa2);
        Region sn = region(c.sn1, c.sn2);
        int empty = emptySlots();
        int yieldN = count(BotTask::isYield), eggN = count(BotTask::isEgg), seedN = count(BotTask::isSeed);

        if (empty <= 1 && (yieldN > 0 || eggN > 0)) {
            if (c.deposit) { if (startDeposit(yieldN, eggN)) return; }
            else { stop("Ekwipunek pełny (odkładanie wyłączone)."); return; }
        }

        if ((c.harvest || c.collectEggs) && tick >= nextHarvest) {
            if (c.harvest && field != null) {
                BlockPos mature = nearest(field, this::isMature);
                if (mature != null) { begin(Job.BREAK, "Zbieram plon", "cel " + mature.toShortString()); target = mature; return; }
            }
            if (c.collectEggs && sn != null) {
                BlockPos egg = nearest(sn, pos -> mc.world.getBlockState(pos).isOf(Blocks.SNIFFER_EGG) && !skip.contains(pos));
                if (egg != null) { begin(Job.BREAK, "Zbieram jajko", "cel " + egg.toShortString()); target = egg; return; }
            }
            nextHarvest = tick + c.harvestEvery * 20L;
        }

        if (c.pickupDrops && tick >= noCollectUntil) {
            ItemEntity drop = findDrop(field, sn);
            if (drop != null) { begin(Job.COLLECT, "Zbieram przedmioty", "przedmiot " + drop.getStack().getItem()); dropTarget = drop; return; }
        }

        if (c.feedSniffers && sn != null && count(BotTask::isTorchSeed) > 0 && tick >= nextFeed) {
            SnifferEntity s = findHungry(sn);
            if (s != null) { begin(Job.FEED, "Karmię sniffera", "snifer " + s.getBlockPos().toShortString()); feedTarget = s; return; }
            nextFeed = tick + Math.max(100, c.feedEvery * 20L);
        }

        if (c.plant && field != null && seedN > 0 && tick >= nextPlant) {
            BlockPos spot = nearest(field, pos -> !skip.contains(pos)
                    && mc.world.getBlockState(pos).isOf(Blocks.FARMLAND)
                    && mc.world.getBlockState(pos.up()).isAir());
            if (spot != null) { begin(Job.PLANT, "Sadzę nasiona", "farmland " + spot.toShortString()); target = spot; plantTries = 0; return; }
            nextPlant = tick + c.plantEvery * 20L;
        }

        if (c.takeSeeds && seedN == 0 && tick >= nextSeedCheck && !c.seedChests.isEmpty()) {
            List<BlockPos> l = new ArrayList<>();
            for (Config.P p : c.seedChests) l.add(p.pos());
            startChest(l, true, BotTask::isSeed, "Biorę nasiona ze skrzynki");
            return;
        }

        if (c.deposit && (yieldN > 0 || eggN > 0)) {
            if (startDeposit(yieldN, eggN)) return;
        }

        status = "Czekam na wzrost roślin / nasiona...";
        nav.stopMove();
        delay = 40;
    }

    private void begin(Job j, String st, String info) {
        job = j; status = st; jobTicks = 0;
        nav.reset();
        Log.add("Zadanie: " + st + " (" + info + ")");
    }

    private void finish() {
        job = Job.NONE; jobTicks = 0; target = null; feedTarget = null; dropTarget = null;
        if (breaking != null && mc.interactionManager != null) mc.interactionManager.cancelBlockBreaking();
        breaking = null;
        nav.reset();
        delay = 2 + rnd.nextInt(4);
    }

    private boolean isMature(BlockPos pos) {
        if (skip.contains(pos)) return false;
        BlockState s = mc.world.getBlockState(pos);
        if (s.isOf(Blocks.TORCHFLOWER)) return true;
        if (s.isOf(Blocks.PITCHER_CROP)) {
            return s.contains(Properties.AGE_4) && s.get(Properties.AGE_4) >= 4
                    && s.contains(Properties.DOUBLE_BLOCK_HALF)
                    && s.get(Properties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER;
        }
        return false;
    }

    // ---------- zadania ----------
    private void doBreak() {
        jobTicks++;
        BlockState s = mc.world.getBlockState(target);
        if (s.isAir()) { Log.add("OK: zebrano " + target.toShortString()); finish(); return; }
        if (jobTicks > JOB_MAX) { Log.add("Timeout zbioru " + target.toShortString()); skip.add(target); finish(); return; }
        Vec3d c = Vec3d.ofCenter(target);
        if (!nav.approach(c, target, 3.6)) {
            if (nav.unreachable()) { Log.add("Nieosiągalne: " + target.toShortString()); skip.add(target); finish(); }
            return;
        }
        if (!look(c)) return;
        if (breaking == null || !breaking.equals(target)) {
            mc.interactionManager.attackBlock(target, Direction.UP);
            breaking = target;
        } else {
            mc.interactionManager.updateBlockBreakingProgress(target, Direction.UP);
        }
        mc.player.swingHand(Hand.MAIN_HAND);
    }

    private void doPlant() {
        jobTicks++;
        if (jobTicks > JOB_MAX) { Log.add("Timeout sadzenia " + target.toShortString()); skip.add(target); finish(); return; }
        if (!mc.world.getBlockState(target).isOf(Blocks.FARMLAND)) { Log.add("Cel nie jest już farmlandem: " + target.toShortString()); finish(); return; }
        if (!mc.world.getBlockState(target.up()).isAir()) { Log.add("OK: zasadzono " + target.toShortString()); finish(); return; }
        Vec3d c = new Vec3d(target.getX() + 0.5, target.getY() + 0.94, target.getZ() + 0.5);
        if (!nav.approach(c, target, 3.6)) {
            if (nav.unreachable()) { Log.add("Nieosiągalne: " + target.toShortString()); skip.add(target); finish(); }
            return;
        }
        if (!look(c)) return;
        nav.stopMove();
        if (!select(BotTask::isSeed)) { delay = 4; return; }
        PlayerInventory inv = mc.player.getInventory();
        int sel = inv.getSelectedSlot();
        String before = "slot=" + sel + " w slocie=" + inv.getStack(sel).getItem() + " w ręce=" + mc.player.getMainHandStack().getItem()
                + " nasiona=" + count(BotTask::isSeed);
        ActionResult res = interact(target, Direction.UP);
        plantTries++;
        Log.add("Sadzenie " + target.toShortString() + " próba " + plantTries + " [" + before + "] wynik=" + res);
        delay = 10;
        if (plantTries >= 4) { Log.add("NIE UDAŁO SIĘ zasadzić po 4 próbach: " + target.toShortString()); skip.add(target); finish(); }
    }

    private void doFeed() {
        jobTicks++;
        SnifferEntity s = feedTarget;
        if (s == null || !s.isAlive() || s.isInLove() || jobTicks > JOB_MAX || count(BotTask::isTorchSeed) == 0) {
            finish(); return;
        }
        Vec3d c = s.getPos().add(0, s.getHeight() * 0.6, 0);
        if (!nav.approach(c, null, 2.6)) {
            if (nav.unreachable()) { Log.add("Nieosiągalny snifer"); fedAt.put(s.getUuid(), tick); finish(); }
            return;
        }
        if (!look(c)) return;
        nav.stopMove();
        if (!select(BotTask::isTorchSeed)) { delay = 4; return; }
        mc.interactionManager.interactEntity(mc.player, s, Hand.MAIN_HAND);
        mc.player.swingHand(Hand.MAIN_HAND);
        fedAt.put(s.getUuid(), tick);
        Log.add("Nakarmiono sniffera " + s.getBlockPos().toShortString());
        finish();
        delay = 8;
    }

    private void doCollect() {
        jobTicks++;
        ItemEntity d = dropTarget;
        if (d == null || d.isRemoved()) { finish(); return; }
        if (jobTicks > 400) { Log.add("Timeout zbierania przedmiotu"); noCollectUntil = tick + 300; finish(); return; }
        if (!nav.approachFeet(d.getPos(), 0.6)) {
            if (nav.unreachable()) { Log.add("Nieosiągalny przedmiot"); noCollectUntil = tick + 400; finish(); }
        }
    }

    // ---------- skrzynki ----------
    private boolean startDeposit(int yieldN, int eggN) {
        Config c = Config.get();
        boolean eggSeparate = c.eggChest != null && !fullChests.contains(c.eggChest.pos());
        if (eggN > 0 && eggSeparate) {
            startChest(new ArrayList<>(List.of(c.eggChest.pos())), false, BotTask::isEgg, "Odkładam jajka");
            return true;
        }
        Predicate<ItemStack> f = eggSeparate ? BotTask::isYield : (s -> isYield(s) || isEgg(s));
        if (count(f) <= 0) return false;
        List<BlockPos> l = new ArrayList<>();
        for (Config.P p : c.yieldChests) if (!fullChests.contains(p.pos())) l.add(p.pos());
        if (l.isEmpty()) { stop("Wszystkie skrzynki plonów są pełne/niedostępne - zatrzymano."); return true; }
        startChest(l, false, f, "Odkładam plony do skrzynek");
        return true;
    }

    private void startChest(List<BlockPos> chests, boolean take, Predicate<ItemStack> f, String st) {
        begin(Job.CHEST, st, chests.size() + " skrzynek, pierwsza " + chests.get(0).toShortString());
        chestList = chests; chestTake = take; chestFilter = f;
        chestIdx = 0; chestStage = 0; chestWait = 0; chestRetry = 0; chestClicks = 0; tookAny = false;
    }

    private void endChest() {
        if (mc.player.currentScreenHandler != mc.player.playerScreenHandler) mc.player.closeHandledScreen();
        if (chestTake) nextSeedCheck = tick + Config.get().seedEvery * 20L;
        Log.add("Koniec zadania skrzynkowego (wzięto/odłożono: " + (chestTake ? tookAny : true) + ")");
        finish();
        delay = 6;
    }

    private void nextChest() {
        if (mc.player.currentScreenHandler != mc.player.playerScreenHandler) mc.player.closeHandledScreen();
        chestIdx++; chestStage = 0; chestWait = 0; chestRetry = 0; chestClicks = 0; delay = 6;
        nav.reset();
    }

    private void doChest() {
        jobTicks++;
        if (chestIdx >= chestList.size()) { endChest(); return; }
        BlockPos cp = chestList.get(chestIdx);
        if (jobTicks > JOB_MAX * 2) {
            Log.add("Timeout skrzynki " + cp.toShortString());
            if (!chestTake) fullChests.add(cp);
            endChest(); return;
        }
        ScreenHandler h = mc.player.currentScreenHandler;
        boolean open = h != mc.player.playerScreenHandler && mc.currentScreen instanceof HandledScreen;

        if (chestStage == 0) {
            Vec3d c = Vec3d.ofCenter(cp);
            if (!nav.approach(c, cp, 3.4)) {
                if (nav.unreachable()) {
                    Log.add("Nieosiągalna skrzynka " + cp.toShortString());
                    if (!chestTake) fullChests.add(cp);
                    nextChest();
                }
                return;
            }
            if (!look(c)) return;
            nav.stopMove();
            interact(cp, Direction.UP);
            Log.add("Otwieram skrzynkę " + cp.toShortString() + " (blok: " + mc.world.getBlockState(cp).getBlock().getName().getString() + ")");
            chestStage = 1; chestWait = 0; delay = 2;
            return;
        }
        if (chestStage == 1) {
            if (open) { Log.add("Skrzynka otwarta, slotów: " + h.slots.size()); chestStage = 2; delay = 5; return; }
            if (++chestWait > 30) {
                Log.add("Skrzynka się nie otworzyła (ekran: "
                        + (mc.currentScreen == null ? "brak" : mc.currentScreen.getClass().getSimpleName()) + "), próba " + (chestRetry + 1));
                if (++chestRetry >= 3) { if (!chestTake) fullChests.add(cp); nextChest(); }
                else chestStage = 0;
            }
            return;
        }
        if (!open) { chestStage = 0; return; }
        int size = h.slots.size() - 36;
        if (size <= 0) { nextChest(); return; }
        if (++chestClicks > 150) { Log.add("Za dużo kliknięć w skrzynce"); nextChest(); return; }

        if (chestTake) {
            for (int i = 0; i < size; i++) {
                ItemStack s = h.getSlot(i).getStack();
                if (!s.isEmpty() && chestFilter.test(s)) {
                    mc.interactionManager.clickSlot(h.syncId, i, 0, SlotActionType.QUICK_MOVE, mc.player);
                    tookAny = true;
                    delay = 3 + rnd.nextInt(2);
                    return;
                }
            }
            Log.add(tookAny ? "Wzięto nasiona." : "Brak nasion w tej skrzynce.");
            if (tookAny) endChest(); else nextChest();
        } else {
            for (int i = size; i < h.slots.size(); i++) {
                ItemStack s = h.getSlot(i).getStack();
                if (!s.isEmpty() && chestFilter.test(s)) {
                    if (!hasRoom(h, size, s)) {
                        fullChests.add(cp);
                        FarmaBotClient.say("Skrzynka " + cp.toShortString() + " pełna - idę do następnej.");
                        Log.add("Skrzynka pełna: " + cp.toShortString());
                        nextChest();
                        return;
                    }
                    mc.interactionManager.clickSlot(h.syncId, i, 0, SlotActionType.QUICK_MOVE, mc.player);
                    delay = 3 + rnd.nextInt(2);
                    return;
                }
            }
            endChest();
        }
    }

    private boolean hasRoom(ScreenHandler h, int size, ItemStack s) {
        for (int i = 0; i < size; i++) {
            ItemStack c = h.getSlot(i).getStack();
            if (c.isEmpty()) return true;
            if (ItemStack.areItemsAndComponentsEqual(c, s) && c.getCount() < c.getMaxCount()) return true;
        }
        return false;
    }

    // ---------- wyszukiwanie ----------
    private BlockPos nearest(Region r, Predicate<BlockPos> f) {
        if (r == null) return null;
        Vec3d pp = mc.player.getPos();
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int x = r.min.getX(); x <= r.max.getX(); x++)
            for (int y = r.min.getY(); y <= r.max.getY(); y++)
                for (int z = r.min.getZ(); z <= r.max.getZ(); z++) {
                    m.set(x, y, z);
                    if (!f.test(m)) continue;
                    double d = pp.squaredDistanceTo(x + 0.5, y + 0.5, z + 0.5);
                    if (d < bd) { bd = d; best = m.toImmutable(); }
                }
        return best;
    }

    private ItemEntity findDrop(Region field, Region sn) {
        Predicate<ItemEntity> f = e -> {
            ItemStack s = e.getStack();
            return !e.isRemoved() && (isSeed(s) || isYield(s) || isEgg(s));
        };
        List<ItemEntity> l = new ArrayList<>();
        if (field != null) l.addAll(mc.world.getEntitiesByClass(ItemEntity.class, field.box().expand(2, 3, 2), f));
        if (sn != null) l.addAll(mc.world.getEntitiesByClass(ItemEntity.class, sn.box().expand(2, 3, 2), f));
        ItemEntity best = null;
        double bd = Double.MAX_VALUE;
        for (ItemEntity e : l) {
            double d = e.squaredDistanceTo(mc.player);
            if (d < bd) { bd = d; best = e; }
        }
        return best;
    }

    private SnifferEntity findHungry(Region sn) {
        List<SnifferEntity> l = mc.world.getEntitiesByClass(SnifferEntity.class, sn.box().expand(2, 3, 2),
                s -> s.isAlive() && !s.isBaby() && s.getBreedingAge() == 0 && !s.isInLove()
                        && tick - fedAt.getOrDefault(s.getUuid(), -1000L) > 200);
        SnifferEntity best = null;
        double bd = Double.MAX_VALUE;
        for (SnifferEntity s : l) {
            double d = s.squaredDistanceTo(mc.player);
            if (d < bd) { bd = d; best = s; }
        }
        return best;
    }

    // ---------- ekwipunek ----------
    private int count(Predicate<ItemStack> f) {
        int n = 0;
        PlayerInventory inv = mc.player.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getStack(i);
            if (!s.isEmpty() && f.test(s)) n += s.getCount();
        }
        return n;
    }

    private int emptySlots() {
        int n = 0;
        PlayerInventory inv = mc.player.getInventory();
        for (int i = 0; i < 36; i++) if (inv.getStack(i).isEmpty()) n++;
        return n;
    }

    /** Ustawia przedmiot w ręce. false = trzeba chwilę poczekać (przenosi z plecaka na pasek). */
    private boolean select(Predicate<ItemStack> f) {
        PlayerInventory inv = mc.player.getInventory();
        for (int i = 0; i < 9; i++) {
            ItemStack s = inv.getStack(i);
            if (!s.isEmpty() && f.test(s)) {
                if (inv.getSelectedSlot() != i) {
                    inv.setSelectedSlot(i);
                    if (mc.getNetworkHandler() != null) mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(i));
                }
                return true;
            }
        }
        for (int i = 9; i < 36; i++) {
            ItemStack s = inv.getStack(i);
            if (!s.isEmpty() && f.test(s)) {
                int hb = 8;
                for (int k = 0; k < 9; k++) if (inv.getStack(k).isEmpty()) { hb = k; break; }
                mc.interactionManager.clickSlot(0, i, hb, SlotActionType.SWAP, mc.player);
                return false;
            }
        }
        return false;
    }

    // ---------- celowanie ----------
    private boolean look(Vec3d t) {
        ClientPlayerEntity p = mc.player;
        Vec3d e = p.getEyePos();
        double dx = t.x - e.x, dy = t.y - e.y, dz = t.z - e.z;
        double hd = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Math.atan2(dz, dx) * 57.29577951308232) - 90f;
        float pitch = (float) -(Math.atan2(dy, hd) * 57.29577951308232);
        float ny = turn(p.getYaw(), yaw, 18f + rnd.nextInt(14));
        float np = turn(p.getPitch(), pitch, 18f + rnd.nextInt(14));
        p.setYaw(ny);
        p.setPitch(np);
        return Math.abs(MathHelper.wrapDegrees(yaw - ny)) < 3 && Math.abs(pitch - np) < 3;
    }

    static float turn(float cur, float target, float max) {
        float d = MathHelper.wrapDegrees(target - cur);
        if (Math.abs(d) <= max) return cur + d;
        return cur + Math.signum(d) * max;
    }

    private ActionResult interact(BlockPos pos, Direction side) {
        BlockHitResult bhr = null;
        HitResult hr = mc.player.raycast(5.0, 0f, false);
        if (hr instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK && b.getBlockPos().equals(pos)) {
            bhr = b;
        }
        if (bhr == null) {
            Log.add("  (raycast nie trafia w " + pos.toShortString() + ", używam trafienia sztucznego)");
            Vec3d hit = Vec3d.ofCenter(pos).add(side.getOffsetX() * 0.5, side.getOffsetY() * 0.5 - (side == Direction.UP ? 0.06 : 0), side.getOffsetZ() * 0.5);
            bhr = new BlockHitResult(hit, side, pos, false);
        }
        ActionResult r = mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND, bhr);
        mc.player.swingHand(Hand.MAIN_HAND);
        return r;
    }
}
