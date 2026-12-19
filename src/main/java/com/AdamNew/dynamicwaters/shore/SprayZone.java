package com.AdamNew.dynamicwaters.shore;

import com.AdamNew.dynamicwaters.Config;
import com.AdamNew.dynamicwaters.HydrologyManager;
import com.AdamNew.dynamicwaters.RiverFalls;
import com.AdamNew.dynamicwaters.RiverFalls.Fall;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class SprayZone {
    private static final double REACH = 3.0, REACH_PER_DROP = 0.5, REACH_MOST = 16.0;

    private static final double WIDEST = 24.0;

    private static final int OVER = 3, UNDER = 2;

    private static final double GROUND_SHARE = 1.3, PLANT_SHARE = 0.6, WALL_SHARE = 0.16;

    private static final int VINE_MOST = 7;

    private static final int SPOT = 5, SALT = 0x3A7D;
    private static final Direction[] SIDES = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    private SprayZone() {
    }

    public static void lay(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
        if (!Config.WATERFALL_SPRAY_ZONE.get() || !HydrologyManager.riversIn(level.getLevel())) return;
        final double density = Config.WATERFALL_SPRAY_DENSITY.get(), reach = Config.WATERFALL_SPRAY_REACH.get();
        if (density <= 0.0) return;
        final var source = level.getLevel().getChunkSource();
        final RandomState random = source.randomState();
        final ChunkPos cp = chunk.getPos();
        final int startX = cp.getMinBlockX(), startZ = cp.getMinBlockZ();
        final double cx = startX + 8.0, cz = startZ + 8.0;

        final double corner = 11.4;
        final List<Fall> falls = RiverFalls.near(cx, cz, REACH_MOST * reach + WIDEST + corner, source.getGenerator(), level, random);
        falls.removeIf(f -> f.out(cx, cz) >= reachOf(f, reach) + corner);
        if (falls.isEmpty()) return;

        final List<BoundingBox> built = pieces(structures, cp);
        final BiomeSource biomes = source.getGenerator().getBiomeSource();
        final Map<Long, Holder<Biome>> landBiomes = new HashMap<>();
        final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                final int x = startX + lx, z = startZ + lz;
                Fall fall = null;
                double wet = 0.0;
                boolean lands = false;
                for (Fall f : falls) {
                    final double w = 1.0 - f.out(x + 0.5, z + 0.5) / reachOf(f, reach);
                    if (w > wet) {
                        wet = w;
                        fall = f;
                    }
                }
                if (fall == null) continue;
                for (Fall f : falls) lands |= f.landsOn(x + 0.5, z + 0.5);
                final int y = fall.high() + 1;
                final Holder<Biome> land = landBiome(chunk, lx, lz, x, y, z, biomes, random.sampler(), landBiomes);
                column(level, x, z, fall, falls, wet, density, lands, land, RiverBeach.kind(land, at.set(x, y, z)), built, at);
            }
        }
    }

    private static double reachOf(Fall f, double scale) {
        return Math.min(REACH_MOST, REACH + REACH_PER_DROP * f.drop()) * scale;
    }

    private static Holder<Biome> landBiome(ChunkAccess chunk, int lx, int lz, int x, int y, int z, BiomeSource biomes,
            Climate.Sampler sampler, Map<Long, Holder<Biome>> cache) {
        return ShoreSkin.landBiome(chunk.getNoiseBiome(lx >> 2, y >> 2, lz >> 2), x >> 2, y >> 2, z >> 2, biomes, sampler, cache);
    }

    private static List<BoundingBox> pieces(StructureManager structures, ChunkPos cp) {
        List<BoundingBox> out = null;
        for (StructureStart start : structures.startsForStructure(cp, s -> true)) {
            for (StructurePiece piece : start.getPieces()) {
                final BoundingBox b = piece.getBoundingBox();
                if (b.maxX() + 1 < cp.getMinBlockX() || b.minX() - 1 > cp.getMaxBlockX()
                        || b.maxZ() + 1 < cp.getMinBlockZ() || b.minZ() - 1 > cp.getMaxBlockZ()) continue;
                if (out == null) out = new ArrayList<>();
                out.add(b.inflatedBy(1));
            }
        }
        return out == null ? List.of() : out;
    }

    private static void column(WorldGenLevel level, int x, int z, Fall fall, List<Fall> falls, double wet, double density,
            boolean lands, Holder<Biome> biome, RiverBeach.Land land, List<BoundingBox> built, BlockPos.MutableBlockPos at) {
        final BankRules.Plants ground = BankRules.spray(BankRules.SPRAY_GROUND, Config.WATERFALL_SPRAY_GROUND.get(), biome, land);
        final BankRules.Plants plants = BankRules.spray(BankRules.SPRAY_PLANTS, Config.WATERFALL_SPRAY_PLANTS.get(), biome, land);
        final BankRules.Plants walls = BankRules.spray(BankRules.SPRAY_WALLS, Config.WATERFALL_SPRAY_WALLS.get(), biome, land);
        if (ground == null && plants == null && walls == null) return;

        final int[] left = new int[SIDES.length];
        final BlockState[] strand = new BlockState[SIDES.length];
        BlockState above = level.getBlockState(at.set(x, fall.high() + OVER + 1, z));
        for (int y = fall.high() + OVER; y >= fall.low() - UNDER; y--) {
            final BlockState here = level.getBlockState(at.set(x, y, z));
            final BlockState over = above;
            above = here;
            if (!solid(here)) continue;
            final boolean top = !solid(over) && over.getFluidState().isEmpty();

            int open = 0;
            for (int d = 0; d < SIDES.length; d++) {
                if (level.getBlockState(at.set(x + SIDES[d].getStepX(), y, z + SIDES[d].getStepZ())).isAir()) open |= 1 << d;
            }
            for (int d = 0; d < SIDES.length; d++) {
                if ((open & 1 << d) == 0) left[d] = 0;
            }
            if (!top && open == 0 || inside(built, x, y, z)) continue;

            final double w = wet * (y > fall.high() ? 1.0 - (y - fall.high()) / (OVER + 1.0) : 1.0) * density;
            if (w <= 0.0) continue;

            final BlockState laid = natural(here) ? ground(ground, x, y, z, top, w) : null;

            if (laid != null && !laid.equals(here) && (top || !earth(here) || earth(laid))) {
                level.setBlock(at.set(x, y, z), laid, 2);

                if (!over.isAir() && !over.canSurvive(level, at.set(x, y + 1, z))) {
                    level.setBlock(at.set(x, y, z), here, 2);
                }
            }
            if (top && over.isAir() && plants != null && !lands && y >= fall.low()
                    && Patches.hash01(x, SALT + 1 + y * 131, z) < PLANT_SHARE * Math.sqrt(w) * Math.min(1.0, density)) {
                plant(level, at, x, y + 1, z, plants.pick(Patches.hash01(x, SALT + 2 + y * 131, z)));
            }
            if (walls != null && y >= fall.low()) hang(level, at, x, y, z, open, walls, falls, w, fall.drop(), left, strand);
        }
    }

    private static BlockState ground(BankRules.Plants mix, int x, int y, int z, boolean top, double w) {
        if (mix == null) return null;

        final int a = top ? x : x + z, b = top ? z : y + Math.floorDiv(x - z, 2);
        if (Patches.blob(a, b, SPOT, SALT + (top ? 3 : 4)) < 1.0 - GROUND_SHARE * w) return null;
        final BlockState s = mix.pick(Patches.blob(a, b, SPOT - 1, SALT + (top ? 5 : 6)));
        return s.isAir() ? null : s;
    }

    private static void plant(WorldGenLevel level, BlockPos.MutableBlockPos at, int x, int y, int z, BlockState s) {
        if (s.isAir() || !s.canSurvive(level, at.set(x, y, z))) return;
        final BlockState[] parts = TallPlant.parts(s);
        if (parts == null) {
            level.setBlock(at.set(x, y, z), s, 2);
            return;
        }
        for (int k = 1; k < parts.length; k++) {
            if (!level.getBlockState(at.set(x, y + k, z)).isAir()) return;
        }
        for (int k = 0; k < parts.length; k++) level.setBlock(at.set(x, y + k, z), parts[k], 2);
    }

    private static void hang(WorldGenLevel level, BlockPos.MutableBlockPos at, int x, int y, int z, int open,
            BankRules.Plants mix, List<Fall> falls, double w, int drop, int[] left, BlockState[] strand) {
        for (int d = 0; d < SIDES.length; d++) {
            if ((open & 1 << d) == 0) continue;
            final Direction side = SIDES[d];
            final int nx = x + side.getStepX(), nz = z + side.getStepZ();
            if (left[d] <= 0) {
                if (Patches.hash01(x * 4 + d, SALT + 7 + y * 131, z) >= WALL_SHARE * w) continue;
                final BlockState s = mix.pick(Patches.hash01(x * 4 + d, SALT + 8 + y * 131, z));
                if (s.isAir()) continue;
                final BooleanProperty face = PipeBlock.PROPERTY_BY_DIRECTION.get(side.getOpposite());
                if (!s.hasProperty(face)) {
                    if (level.getBlockState(at.set(x, y - 1, z)).isAir() && s.canSurvive(level, at)) level.setBlock(at, s, 2);
                    continue;
                }
                strand[d] = s.setValue(face, true);
                left[d] = !(s.getBlock() instanceof VineBlock) ? 1 : 1 + Mth.floor(Patches.hash01(x * 4 + d, SALT + 9 + y * 131, z)
                        * Math.min(VINE_MOST, drop));
            }
            left[d]--;
            boolean lands = false;
            for (Fall f : falls) lands |= f.landsOn(nx + 0.5, nz + 0.5);
            if (lands || !level.getBlockState(at.set(nx, y, nz)).isAir() || !strand[d].canSurvive(level, at)) {
                left[d] = 0;
                continue;
            }
            level.setBlock(at, strand[d], 2);
        }
    }

    private static boolean natural(BlockState s) {
        return earth(s) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(Blocks.GRAVEL) || s.is(Blocks.COBBLESTONE)
                || s.is(Blocks.CALCITE) || s.is(Blocks.CLAY);
    }

    private static boolean earth(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(Blocks.GRASS_BLOCK);
    }

    private static boolean solid(BlockState s) {
        return !s.isAir() && s.getFluidState().isEmpty() && s.canOcclude() && !s.is(BlockTags.LEAVES);
    }

    private static boolean inside(List<BoundingBox> boxes, int x, int y, int z) {
        for (BoundingBox b : boxes) {
            if (x >= b.minX() && x <= b.maxX() && y >= b.minY() && y <= b.maxY() && z >= b.minZ() && z <= b.maxZ()) return true;
        }
        return false;
    }
}
