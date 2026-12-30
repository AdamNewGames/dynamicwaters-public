package com.AdamNew.dynamicwaters.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

public final class Compat {
    private Compat() {
    }

    private static final int SNOW_LINE_SEA = 63;

    public static boolean coldEnoughToSnow(net.minecraft.world.level.biome.Biome biome, BlockPos pos) {
        //? if >=1.21.11 {
        /*return biome.coldEnoughToSnow(pos, SNOW_LINE_SEA);
        *///?} else {
        return biome.coldEnoughToSnow(pos);
        //?}
    }

    public static boolean warmEnoughToRain(net.minecraft.world.level.biome.Biome biome, BlockPos pos) {
        //? if >=1.21.11 {
        /*return biome.warmEnoughToRain(pos, SNOW_LINE_SEA);
        *///?} else {
        return biome.warmEnoughToRain(pos);
        //?}
    }

    public static net.minecraft.world.level.biome.Biome.Precipitation precipitationAt(
            net.minecraft.world.level.biome.Biome biome, BlockPos pos) {
        //? if >=1.21.11 {
        /*return biome.getPrecipitationAt(pos, SNOW_LINE_SEA);
        *///?} else {
        return biome.getPrecipitationAt(pos);
        //?}
    }

    public static net.minecraft.server.level.ServerLevel level(net.minecraft.server.level.ServerPlayer player) {
        //? if >=1.21.11 {
        /*return player.level();
        *///?} else {
        return player.serverLevel();
        //?}
    }

    public static boolean hasPermission(net.minecraft.commands.CommandSourceStack source, int level) {
        //? if >=1.21.11 {
        /*return source.permissions().hasPermission(new net.minecraft.server.permissions.Permission.HasCommandLevel(
                net.minecraft.server.permissions.PermissionLevel.byId(level)));
        *///?} else {
        return source.hasPermission(level);
        //?}
    }

    public static boolean solidRender(BlockState state, BlockGetter level, BlockPos pos) {
        //? if >=1.21.2 {
        /*return state.isSolidRender();
        *///?} else {
        return state.isSolidRender(level, pos);
        //?}
    }

    public static String tagName(net.minecraft.tags.TagKey<?> tag) {
        return tag.location ().toString();
    }
}
