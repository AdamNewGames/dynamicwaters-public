package com.AdamNew.dynamicwaters;

import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.level.material.Fluids;

public final class StreetGround {
    private static final int PLANTS_MOST = 12;

    private StreetGround() {
    }

    public static StructureBlockInfo lay(WorldGenLevel level, StructureBlockInfo laid, BoundingBox within,
            Function<StructureBlockInfo, StructureBlockInfo> rules) {
        if (laid == null || !HydrologyManager.riversIn(level.getLevel())) return laid;
        final int x = laid.pos().getX(), z = laid.pos().getZ(), top = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
        final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int ground = top;
        while (ground > top - PLANTS_MOST && plant(level, at.set(x, ground, z))) ground--;
        if (ground == top - PLANTS_MOST) return laid;
        final BlockPos pos = laid.pos().below(top - ground);
        final boolean here = within == null || within.isInside(pos);

        if (here && ground < top && !laid.state().is(BlockTags.DIRT)) {
            for (int y = top; y > ground; y--) level.setBlock(at.set(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        }
        final StructureBlockInfo lower = ground == top ? laid : new StructureBlockInfo(pos, laid.state(), laid.nbt());
        final BlockState under = level.getBlockState(pos);
        if (!under.getFluidState().is(Fluids.WATER)) return lower;

        if (here && !under.is(Blocks.WATER)) level.setBlock(pos, Blocks.WATER.defaultBlockState(), 2);
        return rules.apply(lower);
    }

    private static boolean plant(WorldGenLevel level, BlockPos pos) {
        final BlockState state = level.getBlockState(pos);
        if (state.isAir() || !state.getFluidState().isEmpty()) return state.is(Blocks.LILY_PAD);
        return state.is(BlockTags.LEAVES) || state.is(Blocks.AZALEA) || state.is(Blocks.FLOWERING_AZALEA) || state.is(Blocks.MOSS_CARPET)
                || state.is(Blocks.BIG_DRIPLEAF) || state.is(Blocks.LILY_PAD) || state.is(Blocks.BAMBOO)
                || state.getCollisionShape(level, pos).isEmpty();
    }
}
