package pl.farmabot;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.RaycastContext;

import java.util.*;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

/**
 * Nawigacja: A* po siatce bloków. Omija ściany, wchodzi na schodki (skok 1 blok),
 * schodzi z krawędzi (do 3 bloków), wspina się i schodzi po drabinach.
 * Zaznaczona drabina (ustawienie 8) jest punktem pośrednim, gdy cel jest 3+ bloki wyżej/niżej.
 */
public class Nav {
    private final MinecraftClient mc = MinecraftClient.getInstance();
    private final Random rnd = new Random();

    private List<BlockPos> path;
    private int idx;
    private long tickCount, planTick, retryAt;
    private int fails, stuckN, stuckReplans, sinceCheck, lastIdx, idxTicks, partialCount;
    private boolean unreachable, partial;
    private Vec3d lastPos;

    public void reset() {
        path = null; idx = 0; fails = 0; stuckN = 0; stuckReplans = 0; sinceCheck = 0;
        unreachable = false; lastPos = null; retryAt = 0; lastIdx = -1; idxTicks = 0; partialCount = 0;
        stopMove();
    }

    public boolean unreachable() { return unreachable; }

    public void stopMove() {
        if (mc.options == null) return;
        mc.options.forwardKey.setPressed(false);
        mc.options.jumpKey.setPressed(false);
    }

    // ---------- API ----------
    /** Idź tak, żeby oko gracza było w zasięgu "reach" od aim (i bez ściany pomiędzy, jeśli block != null). */
    public boolean approach(Vec3d aim, BlockPos block, double reach) { return run(aim, block, reach, false); }

    /** Idź na przedmiot leżący na ziemi (odległość pozioma <= tol). */
    public boolean approachFeet(Vec3d aim, double tol) { return run(aim, null, tol, true); }

    private boolean run(Vec3d aim, BlockPos block, double reach, boolean feet) {
        tickCount++;
        if (arrived(aim, block, reach, feet)) { stopMove(); path = null; fails = 0; return true; }
        if (unreachable) { stopMove(); return false; }
        boolean stale = path != null && tickCount - planTick > 100 && (feet || block == null);
        if (path == null || idx >= path.size() || stale) {
            if (path == null && tickCount < retryAt) { stopMove(); return false; }
            plan(aim, block, reach, feet);
            if (path == null) { stopMove(); return false; }
        }
        follow();
        return false;
    }

    private boolean arrived(Vec3d aim, BlockPos block, double reach, boolean feet) {
        ClientPlayerEntity p = mc.player;
        if (feet) return Math.hypot(p.getX() - aim.x, p.getZ() - aim.z) <= reach && Math.abs(p.getY() - aim.y) < 1.6;
        Vec3d eye = p.getEyePos();
        if (eye.distanceTo(aim) > reach) return false;
        return block == null || los(eye, aim, block);
    }

    private boolean goalOk(BlockPos n, Vec3d aim, BlockPos block, double reach, boolean feet) {
        if (feet) return Math.hypot(n.getX() + 0.5 - aim.x, n.getZ() + 0.5 - aim.z) <= reach && Math.abs(n.getY() - aim.y) <= 1.5;
        Vec3d eye = new Vec3d(n.getX() + 0.5, n.getY() + 1.62, n.getZ() + 0.5);
        if (eye.distanceTo(aim) > reach) return false;
        return block == null || los(eye, aim, block);
    }

    private boolean los(Vec3d from, Vec3d to, BlockPos block) {
        BlockHitResult r = mc.world.raycast(new RaycastContext(from, to,
                RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, mc.player));
        if (r.getType() == HitResult.Type.MISS) return true;
        BlockPos hp = r.getBlockPos();
        return hp.equals(block) || st(hp).getBlock() == st(block).getBlock();
    }

    // ---------- planowanie ----------
    private BlockPos feetCell() {
        ClientPlayerEntity p = mc.player;
        return new BlockPos(MathHelper.floor(p.getX()), MathHelper.floor(p.getY() + 0.5), MathHelper.floor(p.getZ()));
    }

    private void plan(Vec3d aim, BlockPos block, double reach, boolean feet) {
        BlockPos start = feetCell();
        BlockPos wp = ladderWaypoint(start, aim);
        Predicate<BlockPos> goal;
        ToDoubleFunction<BlockPos> h;
        if (wp != null) {
            final BlockPos w = wp;
            goal = n -> n.equals(w);
            h = n -> Math.sqrt(n.getSquaredDistance(w));
        } else {
            goal = n -> goalOk(n, aim, block, reach, feet);
            h = n -> Math.max(0, new Vec3d(n.getX() + 0.5, n.getY() + (feet ? 0.5 : 1.6), n.getZ() + 0.5).distanceTo(aim) - reach);
        }
        partial = false;
        List<BlockPos> r = search(start, goal, h, 4000);
        planTick = tickCount;
        if (r == null || r.isEmpty()) {
            path = null;
            fails++;
            retryAt = tickCount + 10;
            Log.add("Nav: brak ścieżki z " + start.toShortString() + " do celu " + fmt(aim) + " (próba " + fails + ")");
            if (fails >= 4) unreachable = true;
            return;
        }
        path = r; idx = 0; lastIdx = -1; idxTicks = 0;
        if (partial && ++partialCount >= 8) {
            unreachable = true;
            Log.add("Nav: 8 częściowych ścieżek z rzędu - cel nieosiągalny");
        }
        Log.add("Nav: ścieżka " + r.size() + " kroków" + (partial ? " (CZĘŚCIOWA)" : "") + (wp != null ? " przez drabinę" : "")
                + " " + start.toShortString() + " -> " + r.get(r.size() - 1).toShortString());
    }

    private static String fmt(Vec3d v) {
        return String.format("%.1f %.1f %.1f", v.x, v.y, v.z);
    }

    private BlockPos ladderWaypoint(BlockPos cur, Vec3d aim) {
        Config.P lp = Config.get().get(7);
        if (lp == null) return null;
        BlockPos l = lp.pos();
        if (!climbable(l)) return null;
        BlockPos top = l, bot = l;
        while (climbable(top.up())) top = top.up();
        while (climbable(bot.down())) bot = bot.down();
        double py = mc.player.getY(), ty = aim.y;
        boolean onCol = cur.getX() == l.getX() && cur.getZ() == l.getZ() && cur.getY() >= bot.getY() && cur.getY() <= top.getY();
        BlockPos wp = null;
        if (py - ty >= 3) wp = (onCol || cur.isWithinDistance(top, 1.6)) ? bot : top;
        else if (ty - py >= 3) wp = (onCol || cur.isWithinDistance(bot, 1.6)) ? top : bot;
        if (wp != null && wp.equals(cur)) return null;
        return wp;
    }

    // ---------- świat ----------
    private BlockState st(BlockPos p) { return mc.world.getBlockState(p); }

    private boolean climbable(BlockPos p) { return st(p).isIn(BlockTags.CLIMBABLE); }

    private boolean danger(BlockState s) {
        return s.isOf(Blocks.FIRE) || s.isOf(Blocks.SOUL_FIRE) || s.isOf(Blocks.CACTUS) || s.isOf(Blocks.SWEET_BERRY_BUSH)
                || s.isOf(Blocks.WITHER_ROSE) || s.isOf(Blocks.COBWEB) || s.isOf(Blocks.MAGMA_BLOCK)
                || s.isOf(Blocks.CAMPFIRE) || s.isOf(Blocks.SOUL_CAMPFIRE) || s.isOf(Blocks.POWDER_SNOW);
    }

    private boolean passable(BlockPos p) {
        BlockState s = st(p);
        if (!s.getFluidState().isEmpty() || danger(s)) return false;
        return s.getCollisionShape(mc.world, p).isEmpty();
    }

    private boolean free(BlockPos p) { return passable(p) || climbable(p); }

    private boolean floor(BlockPos below) {
        BlockState s = st(below);
        if (s.isIn(BlockTags.CLIMBABLE)) return false;
        if (danger(s) || !s.getFluidState().isEmpty()) return false;
        VoxelShape sh = s.getCollisionShape(mc.world, below);
        if (sh.isEmpty()) return false;
        return sh.getMax(Direction.Axis.Y) <= 1.0001;
    }

    private boolean standable(BlockPos p) {
        if (!free(p) || !free(p.up())) return false;
        return climbable(p) || floor(p.down());
    }

    private static final Direction[] HDIR = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};

    private void neighbors(BlockPos n, List<BlockPos> out, List<Double> cost) {
        if (climbable(n)) {
            BlockPos u = n.up();
            if (climbable(u) && free(u.up())) { out.add(u); cost.add(1.4); }
            BlockPos d = n.down();
            if (climbable(d)) { out.add(d); cost.add(1.0); }
        } else {
            BlockPos d0 = n.down();
            if (climbable(d0)) { out.add(d0); cost.add(1.3); }
        }
        for (Direction dir : HDIR) {
            BlockPos t = n.offset(dir);
            if (standable(t)) { out.add(t); cost.add(climbable(t) ? 1.3 : 1.0); continue; }
            if (!free(t)) {
                BlockPos tu = t.up();
                if (standable(tu) && free(n.up()) && free(n.up(2))) { out.add(tu); cost.add(2.0); }
                continue;
            }
            if (free(t.up())) {
                for (int k = 1; k <= 3; k++) {
                    BlockPos c = t.down(k);
                    if (!free(c)) break;
                    if (standable(c)) { out.add(c); cost.add(1.5 + 0.5 * k); break; }
                }
            }
        }
    }

    private static class Node {
        final BlockPos pos; final double g, f; final Node parent;
        Node(BlockPos pos, double g, double f, Node parent) { this.pos = pos; this.g = g; this.f = f; this.parent = parent; }
    }

    private List<BlockPos> search(BlockPos start, Predicate<BlockPos> goal, ToDoubleFunction<BlockPos> h, int max) {
        PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingDouble(n -> n.f));
        Map<BlockPos, Double> best = new HashMap<>();
        double h0 = h.applyAsDouble(start);
        Node s = new Node(start, 0, h0, null);
        open.add(s);
        best.put(start, 0.0);
        Node bestNode = s;
        double bestH = h0;
        int count = 0;
        List<BlockPos> nb = new ArrayList<>();
        List<Double> cs = new ArrayList<>();
        while (!open.isEmpty() && count < max) {
            Node cur = open.poll();
            if (cur.g > best.getOrDefault(cur.pos, 1e18)) continue;
            count++;
            if (goal.test(cur.pos)) return build(cur);
            double hh = h.applyAsDouble(cur.pos);
            if (hh < bestH) { bestH = hh; bestNode = cur; }
            nb.clear(); cs.clear();
            neighbors(cur.pos, nb, cs);
            for (int i = 0; i < nb.size(); i++) {
                BlockPos np = nb.get(i);
                double g = cur.g + cs.get(i);
                if (g < best.getOrDefault(np, 1e18)) {
                    best.put(np, g);
                    open.add(new Node(np, g, g + h.applyAsDouble(np), cur));
                }
            }
        }
        if (bestNode != s && bestH < h0 - 0.5) { partial = true; return build(bestNode); }
        return null;
    }

    private List<BlockPos> build(Node n) {
        LinkedList<BlockPos> l = new LinkedList<>();
        while (n.parent != null) { l.addFirst(n.pos); n = n.parent; }
        return new ArrayList<>(l);
    }

    // ---------- wykonanie ----------
    private boolean steer(double dx, double dz) {
        ClientPlayerEntity p = mc.player;
        float want = (float) (Math.atan2(dz, dx) * 57.29577951308232) - 90f;
        p.setYaw(BotTask.turn(p.getYaw(), want, 18f + rnd.nextInt(14)));
        p.setPitch(BotTask.turn(p.getPitch(), 10f, 8f));
        return Math.abs(MathHelper.wrapDegrees(want - p.getYaw())) < 45;
    }

    private void follow() {
        ClientPlayerEntity p = mc.player;
        BlockPos cur = feetCell();

        // pomiń osiągnięte węzły
        while (idx < path.size()) {
            BlockPos nx = path.get(idx);
            double hd = Math.hypot(nx.getX() + 0.5 - p.getX(), nx.getZ() + 0.5 - p.getZ());
            if (cur.equals(nx) && hd < 0.45) { idx++; continue; }
            break;
        }
        if (idx >= path.size()) { stopMove(); return; }
        BlockPos nx = path.get(idx);

        // zboczył z trasy?
        if (cur.getManhattanDistance(nx) > 3) { Log.add("Nav: zboczył z trasy, liczę od nowa"); path = null; stopMove(); return; }

        // brak postępu w węźle
        if (idx == lastIdx) idxTicks++; else { lastIdx = idx; idxTicks = 0; }
        if (idxTicks > 120) { Log.add("Nav: utknął na węźle " + nx.toShortString()); path = null; idxTicks = 0; bumpStuck(); stopMove(); return; }

        // utknięcie (brak ruchu)
        if (++sinceCheck >= 20) {
            sinceCheck = 0;
            Vec3d pos = p.getPos();
            if (lastPos != null && pos.distanceTo(lastPos) < 0.12) stuckN++; else stuckN = 0;
            lastPos = pos;
            if (stuckN >= 3) { stuckN = 0; Log.add("Nav: stoi w miejscu przy " + cur.toShortString() + ", nowa trasa"); path = null; bumpStuck(); stopMove(); return; }
        }

        double dx = nx.getX() + 0.5 - p.getX(), dz = nx.getZ() + 0.5 - p.getZ();
        double hd = Math.hypot(dx, dz);
        boolean vertical = nx.getX() == cur.getX() && nx.getZ() == cur.getZ();
        boolean up = nx.getY() > cur.getY();
        boolean onLad = climbable(cur);

        if (vertical) {
            if (hd > 0.3) mc.options.forwardKey.setPressed(steer(dx, dz)); else mc.options.forwardKey.setPressed(false);
            mc.options.jumpKey.setPressed(up && onLad);
        } else {
            boolean aligned = steer(dx, dz);
            mc.options.forwardKey.setPressed(aligned);
            boolean onFarmland = st(cur.down()).isOf(Blocks.FARMLAND);
            boolean needJump = up && hd < 1.4 && (p.isOnGround() || onLad);
            boolean stuckJump = p.horizontalCollision && p.isOnGround() && !onFarmland && nx.getY() >= cur.getY();
            mc.options.jumpKey.setPressed(needJump || stuckJump);
        }
    }

    private void bumpStuck() {
        if (++stuckReplans >= 6) {
            unreachable = true;
            Log.add("Nav: za dużo prób - cel uznany za nieosiągalny");
        }
    }
}
