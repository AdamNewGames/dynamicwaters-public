package com.AdamNew.dynamicwaters;

import com.AdamNew.dynamicwaters.river.RiverGraphEdge;
import com.AdamNew.dynamicwaters.shore.Patches;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

import java.util.BitSet;
import java.util.List;

public final class RiverFallFaces {
    private static final int LEAST = 7;
    private static final double PLAIN = Boolean.getBoolean("dynamicwaters.labFallFaces") ? 0.0 : 0.3;

    private static final double LEAN = 0.16, LEAN_VARY = 0.25, LEAN_LEAST = 1.6, LEAN_MOST = 6.0;

    private static final double ROUGH = 1.7, ROUGH_ALONG = 0.24, ROUGH_DOWN = 0.10;

    private static final int RIB_DROP = 11, RIBS = 3;
    private static final double RIB_RADIUS = 5.0, RIB_EACH = 4.0;

    private static final double RIB_IN = 0.62;

    private static final double RIB_LIP = 0.7, RIB_FROM = 0.28, RIB_SPAN = 0.36;

    private static final double RIB_HALF = 0.5, RIB_HALF_LEAST = 0.05, RIB_HALF_MOST = 0.09, RIB_SPREAD = 0.9;

    private static final double LIP_ROCK = 2.4, LIP_ROCK_AT = -0.4;

    private static final double BOULDERS_OUT = 5.0, BOULDER_SHARE = 0.3;

    private static final double BOULDERS_WAY = 1.7;

    private static final double SIDE = 2.5, SIDE_CLEAR = 0.5;

    private RiverFallFaces() {
    }

    static int top(List<RiverGraphEdge> rivers, double x, double z, int water, int seaLevel, double inside) {
        float[] at = null;
        int step = 0;
        double near = Double.POSITIVE_INFINITY, radius = 0.0;
        boolean owned = false;
        for (RiverGraphEdge edge : rivers) {
            final float[] s = edge.steps();
            if (s == null) continue;
            final int own = RiverGraphEdge.STEP_FLOATS * (edge.runs() - 1);
            for (int k = 0; k + RiverGraphEdge.STEP_FLOATS <= s.length; k += RiverGraphEdge.STEP_FLOATS) {
                if (s[k + 2] < LEAST) continue;
                final int below = seaLevel - 1 + Math.round(s[k + 3]);
                if (water != below && water != below + Math.round(s[k + 2])) continue;
                final double dx = x - s[k], dz = z - s[k + 1], along = dx * s[k + 4] + dz * s[k + 5];
                if (along < LIP_ROCK_AT - LIP_ROCK || along > LEAN_MOST * (1.0 + LEAN_VARY) + ROUGH + BOULDERS_OUT + 3.0) continue;
                final double r = HydrologyManager.waterRadiusAt(edge, s[k], s[k + 1]);
                final double dSq = dx * dx + dz * dz;
                if (Math.abs(dx * s[k + 5] - dz * s[k + 4]) > r + 3.0 || dSq > near + 1.0E-3) continue;

                final boolean closer = dSq < near - 1.0E-3, mine = k < own;
                if (closer || mine && !owned) {
                    radius = r;
                    owned = mine;
                } else if (mine == owned) {
                    radius = Math.max(radius, r);
                }
                near = Math.min(near, dSq);
                at = s;
                step = k;
            }
        }
        if (at == null) return Integer.MIN_VALUE;
        final int sx = Mth.floor(at[step]), sz = Mth.floor(at[step + 1]);
        if (Patches.hash01(sx, 0x5FA1, sz) < PLAIN) return Integer.MIN_VALUE;
        final int below = seaLevel - 1 + Math.round(at[step + 3]), drop = Math.round(at[step + 2]);
        final double dx = x - at[step], dz = z - at[step + 1];
        return face(sx, sz, below, drop, radius, dx * at[step + 4] + dz * at[step + 5], dx * at[step + 5] - dz * at[step + 4],
                water != below, inside);
    }

    private static int face(int sx, int sz, int below, int drop, double radius, double along, double across, boolean over,
            double inside) {
        final int lip = below + drop;
        final double lean = Mth.clamp(drop * LEAN, LEAN_LEAST, LEAN_MOST)
                * (1.0 + LEAN_VARY * (2.0 * Patches.hash01(sx, 0x5FA2, sz) - 1.0));
        final double side = Mth.clamp((inside - SIDE_CLEAR) / SIDE, 0.0, 1.0);
        final int ribs = drop < RIB_DROP || radius < RIB_RADIUS ? 0
                : Math.min(RIBS, 1 + (int) ((radius - RIB_RADIUS) / RIB_EACH));
        final double[] ribAt = new double[ribs], ribHalf = new double[ribs], ribFrom = new double[ribs], ribOut = new double[ribs];
        final double lipDraw = Patches.hash01(sx, 0x5FA4, sz);
        final int lipRib = lipDraw < RIB_LIP ? (int) (lipDraw / RIB_LIP * ribs) : -1;
        int top = Integer.MIN_VALUE;
        for (int r = 0; r < ribs; r++) {
            final int salt = 0x5FB0 + 8 * r;
            ribAt[r] = radius * RIB_IN * (2.0 * (r + 0.2 + 0.6 * Patches.hash01(sx, salt, sz)) / ribs - 1.0);
            ribHalf[r] = RIB_HALF + radius * Mth.lerp(Patches.hash01(sx, salt + 1, sz), RIB_HALF_LEAST, RIB_HALF_MOST);
            ribFrom[r] = r == lipRib ? 0.0 : RIB_FROM + RIB_SPAN * Patches.hash01(sx, salt + 3, sz);
            ribOut[r] = 1.2 + lean * (0.35 + 0.25 * Patches.hash01(sx, salt + 4, sz));
            if (ribFrom[r] > 0.0) continue;

            final double a = (along - LIP_ROCK_AT) / LIP_ROCK, c = (across - ribAt[r]) / (ribHalf[r] + 0.6);
            final double q = a * a + c * c + 0.35 * (Patches.hash01(Mth.floor(along * 7.0), 0x5FA3, Mth.floor(across * 7.0)) - 0.5);
            if (q < 1.0) top = Math.max(top, q < 0.45 ? lip + 1 : lip);
        }
        if (over || along < 0.0) return top;
        final var noise = HydrologyManager.RIVER_BED_NOISE;
        if (noise == null) return top;
        for (int y = lip - 1; y >= below && y > top; y--) {
            final double down = (lip - y) / (double) drop;
            final double rough = noise.getValue(across * ROUGH_ALONG + sx, y * ROUGH_DOWN + sz);
            double out = lean * Math.pow(down, 1.15) + 0.5 * ROUGH * rough * Math.min(1.0, 5.0 * down);
            for (int r = 0; r < ribs; r++) {
                if (down < ribFrom[r] + 0.03 * rough) continue;
                final double sway = 1.2 * noise.getValue(y * 0.08 + 37.0 * r, sx - sz);
                final double q = 1.0 - Math.abs(across - ribAt[r] - sway) / (ribHalf[r] + RIB_SPREAD * down + 0.4 * rough);
                if (q > 0.0) out = Math.max(out, 1.0 + ribOut[r] * Math.sqrt(q) * (0.55 + 0.7 * down));
            }
            if (along < out * side - 0.5) {
                top = y;
                break;
            }
        }
        if (top >= below || side <= 0.0) return top;

        final double wide = Math.min(radius, inside + Math.abs(across));
        final double way = radius * 0.3 * (2.0 * Patches.hash01(sx, 0x5FA5, sz) - 1.0);
        final int boulders = ribs == 0 || Math.abs(across - way) < BOULDERS_WAY ? 0 : 1 + ribs;
        for (int b = 0; b < boulders; b++) {
            final int salt = 0x5FD0 + 8 * b;
            final double size = Math.min(1.3 + 1.4 * Patches.hash01(sx, salt, sz), BOULDER_SHARE * wide);
            final double a = along - lean - 1.0 - BOULDERS_OUT * Patches.hash01(sx, salt + 1, sz);
            final double c = across - radius * 0.75 * (2.0 * Patches.hash01(sx, salt + 2, sz) - 1.0);
            final double q = 1.0 - (a * a + c * c) / (size * size);
            if (q <= 0.0) continue;
            final int lump = Patches.hash01(Mth.floor(along * 5.0), salt + 3, Mth.floor(across * 5.0)) < 0.3 ? 1 : 0;
            top = Math.max(top, below - lump + (int) Math.round(size * 0.75 * Math.sqrt(q)));
        }
        return top;
    }

    static void lay(HydrologyManager.RiverCarving result, List<RiverGraphEdge> rivers, double x, double z, int originalY,
            int water, int seaLevel, double inside) {
        final int top = Math.min(originalY, top(rivers, x, z, water, seaLevel, inside));
        if (top <= result.targetY) return;
        result.targetY = top;

        result.gorgeSeal = true;
        result.sealFloorY = Math.min(result.sealFloorY, water - 8);
        if (top < water) return;
        result.dressCut = false;
        result.skinLevel = Integer.MIN_VALUE;
        result.beach = 0;
        result.fallFace = true;
    }

    private static final int SOIL = 5;

    public static void bare(ChunkAccess chunk, HydrologyManager.RiverCarving[] carvings, BitSet[] protectedMap, int minH,
            int startX, int startZ) {
        final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 256; i++) {
            final HydrologyManager.RiverCarving c = carvings[i];
            if (c == null || !c.fallFace) continue;
            final int x = startX + (i & 15), z = startZ + (i >> 4);
            int soil = 0;
            while (soil < SOIL && soil(chunk.getBlockState(at.set(x, c.targetY - soil, z)))) soil++;
            if (soil == 0) continue;
            final BlockState under = chunk.getBlockState(at.set(x, c.targetY - soil, z));
            final BlockState rock = soil == SOIL || under.isAir() || !under.getFluidState().isEmpty()
                    ? Blocks.STONE.defaultBlockState() : under;
            final BitSet kept = protectedMap[i];
            for (int y = c.targetY; y > c.targetY - soil; y--) {
                if (kept != null && y >= minH && kept.get(y - minH)) continue;
                chunk.setBlockState(at.set(x, y, z), rock, false);
            }
        }
    }

    private static boolean soil(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL)
                || s.is(Blocks.MYCELIUM) || s.is(Blocks.GRAVEL) || s.is(Blocks.MUD) || s.is(Blocks.PACKED_MUD)
                || s.is(Blocks.SNOW_BLOCK);
    }
}
