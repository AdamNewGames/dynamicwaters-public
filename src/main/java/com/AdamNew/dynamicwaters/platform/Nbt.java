package com.AdamNew.dynamicwaters.platform;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

public final class Nbt {
    private Nbt() {
    }

    public static String string(CompoundTag tag, String key) {
        //? if >=1.21.5 {
        /*return tag.getStringOr(key, "");
        *///?} else {
        return tag.getString(key);
        //?}
    }

    public static int getInt(CompoundTag tag, String key) {
        //? if >=1.21.5 {
        /*return tag.getIntOr(key, 0);
        *///?} else {
        return tag.getInt(key);
        //?}
    }

    public static long getLong(CompoundTag tag, String key) {
        //? if >=1.21.5 {
        /*return tag.getLongOr(key, 0L);
        *///?} else {
        return tag.getLong(key);
        //?}
    }

    public static float getFloat(CompoundTag tag, String key) {
        //? if >=1.21.5 {
        /*return tag.getFloatOr(key, 0.0F);
        *///?} else {
        return tag.getFloat(key);
        //?}
    }

    public static boolean getBoolean(CompoundTag tag, String key) {
        //? if >=1.21.5 {
        /*return tag.getBooleanOr(key, false);
        *///?} else {
        return tag.getBoolean(key);
        //?}
    }

    public static double getDouble(CompoundTag tag, String key) {
        //? if >=1.21.5 {
        /*return tag.getDoubleOr(key, 0.0);
        *///?} else {
        return tag.getDouble(key);
        //?}
    }

    public static int[] intArray(CompoundTag tag, String key) {
        //? if >=1.21.5 {
        /*return tag.getIntArray(key).orElse(new int[0]);
        *///?} else {
        return tag.getIntArray(key);
        //?}
    }

    public static long[] longArray(CompoundTag tag, String key) {
        //? if >=1.21.5 {
        /*return tag.getLongArray(key).orElse(new long[0]);
        *///?} else {
        return tag.getLongArray(key);
        //?}
    }

    public static byte[] byteArray(CompoundTag tag, String key) {
        //? if >=1.21.5 {
        /*return tag.getByteArray(key).orElse(new byte[0]);
        *///?} else {
        return tag.getByteArray(key);
        //?}
    }

    public static ListTag compounds(CompoundTag tag, String key) {
        //? if >=1.21.5 {
        /*return tag.getListOrEmpty(key);
        *///?} else {
        return tag.getList(key, net.minecraft.nbt.Tag.TAG_COMPOUND);
        //?}
    }

    public static CompoundTag compound(ListTag list, int i) {
        //? if >=1.21.5 {
        /*return list.getCompoundOrEmpty(i);
        *///?} else {
        return list.getCompound(i);
        //?}
    }
}
