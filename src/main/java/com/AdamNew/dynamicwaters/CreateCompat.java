package com.AdamNew.dynamicwaters;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

public final class CreateCompat {
    public static final int PLAIN = 2;

    private static final double HALVES_PER_PACE = 4.0;

    private static final Vec3 FALL = new Vec3(0.0, -2.0, 0.0);

    private static final int FALL_HEIGHT = 96;

    private static final double SLACK_PACE = PLAIN / HALVES_PER_PACE;

    private static final double HOLD = 0.75;

    private static final double ALONG = 0.5;

    private CreateCompat() {
    }

    public static int speed(BlockEntity wheel, Set<BlockPos> offsets, Direction.Axis axis, int score, int now,
            boolean turning) {
        if (!(wheel.getLevel() instanceof ServerLevel level)) return now;
        final int most = PLAIN * Config.CREATE_WATER_WHEELS.get().times;
        if (score == 0 || most <= PLAIN || !HydrologyManager.riversIn(level)) return PLAIN;
        double paces = 0.0;
        int counted = 0;
        for (final BlockPos offset : offsets) {
            final BlockPos pos = wheel.getBlockPos().offset(offset);
            final FluidState water = level.getFluidState(pos);
            if (!water.is(FluidTags.WATER)) continue;
            final boolean falling = falling(water);
            final Vec3 flow = falling && riverFalls(level, pos) ? FALL : current(level, pos);
            if (flow.equals(Vec3.ZERO)) {
                if (!water.getFlow(level, pos).equals(Vec3.ZERO)) {
                    paces += SLACK_PACE;
                    counted++;
                }
                continue;
            }
            final double turned = turns(offset, axis, flow);
            if (turned * score <= 0.0) continue;
            paces += Math.abs(turned);
            counted++;
        }
        if (counted == 0) return PLAIN;
        final double halves = Mth.clamp(paces / counted * HALVES_PER_PACE, PLAIN, most);
        return turning && now <= most && Math.abs(halves - now) < HOLD ? now : (int) Math.round(halves);
    }

    private static boolean falling(FluidState water) {
        return water.hasProperty(FlowingFluid.FALLING) && water.getValue(FlowingFluid.FALLING);
    }

    private static Vec3 current(ServerLevel level, BlockPos pos) {
        final BlockPos at = SableCompat.getGlobalBlockPos(level, pos);
        return HydrologyManager.steadyRiverFlow(at.getX(), at.getY(), at.getZ(), level);
    }

    private static boolean riverFalls(ServerLevel level, BlockPos pos) {
        if (!current(level, pos).equals(Vec3.ZERO)) return true;
        final BlockPos.MutableBlockPos top = pos.mutable();
        for (int i = 0; i < FALL_HEIGHT; i++) {
            final FluidState above = level.getFluidState(top.move(Direction.UP));
            if (above.is(FluidTags.WATER) && falling(above)) continue;
            return !current(level, above.is(FluidTags.WATER) ? top : top.move(Direction.DOWN)).equals(Vec3.ZERO);
        }
        return false;
    }

    private static double turns(BlockPos offset, Direction.Axis axis, Vec3 flow) {
        final double x = offset.getX(), y = offset.getY(), z = offset.getZ();
        final double along, pace;
        switch (axis) {
            case X -> {
                along = flow.z * y - flow.y * z;
                pace = Math.sqrt(flow.y * flow.y + flow.z * flow.z);
            }
            case Y -> {
                along = flow.x * z - flow.z * x;
                pace = Math.sqrt(flow.x * flow.x + flow.z * flow.z);
            }
            default -> {
                along = flow.y * x - flow.x * y;
                pace = Math.sqrt(flow.x * flow.x + flow.y * flow.y);
            }
        }
        if (pace < 1.0E-6) return 0.0;
        final double share = along / pace / Math.sqrt(x * x + y * y + z * z);
        return Math.abs(share) > ALONG ? Math.signum(share) * pace : 0.0;
    }

    public static boolean holds(BlockEntity wheel, Set<BlockPos> offsets, int score) {
        if (score == 0 || !(wheel.getLevel() instanceof ServerLevel level) || !HydrologyManager.riversIn(level)) return false;
        final BlockPos at = SableCompat.getGlobalBlockPos(level, wheel.getBlockPos());
        if (HydrologyManager.riversKnownAt(at.getX(), at.getZ())) return false;
        HydrologyManager.warmRiverWater(at.getX(), at.getZ(), level);
        for (final BlockPos offset : offsets) {
            if (level.getFluidState(wheel.getBlockPos().offset(offset)).is(FluidTags.WATER)) return true;
        }
        return false;
    }
}
