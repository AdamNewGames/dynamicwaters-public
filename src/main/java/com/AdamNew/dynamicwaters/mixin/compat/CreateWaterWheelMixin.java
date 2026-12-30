package com.AdamNew.dynamicwaters.mixin.compat;

import com.AdamNew.dynamicwaters.CreateCompat;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = {
        "com.simibubi.create.content.kinetics.waterwheel.WaterWheelBlockEntity",
        "com.zurrtum.create.content.kinetics.waterwheel.WaterWheelBlockEntity" }, remap = false)
public abstract class CreateWaterWheelMixin {
    @Unique
    private static final String dynamicwaters$KEY = "DynamicWatersSpeed";

    @Shadow
    public int flowScore;

    @Unique
    private int dynamicwaters$speed = CreateCompat.PLAIN;

    @Shadow
    protected abstract Set<BlockPos> getOffsetsToCheck();

    @Shadow
    protected abstract Direction.Axis getAxis();

    @Inject(method = "determineAndApplyFlowScore", at = @At("HEAD"), cancellable = true, remap = false)
    private void dynamicwaters$whileRiversLoad(CallbackInfo ci) {
        if (CreateCompat.holds((BlockEntity) (Object) this, getOffsetsToCheck(), flowScore)) ci.cancel();
    }

    @Inject(method = "setFlowScoreAndUpdate", at = @At("HEAD"), remap = false)
    private void dynamicwaters$riverSpeed(int score, CallbackInfo ci) {
        final int speed = CreateCompat.speed((BlockEntity) (Object) this, getOffsetsToCheck(), getAxis(), score,
                dynamicwaters$speed, flowScore != 0);
        if (speed == dynamicwaters$speed) return;
        dynamicwaters$speed = speed;
        if (flowScore == score) flowScore = ~score;
    }

    @Inject(method = "getGeneratedSpeed", at = @At("RETURN"), cancellable = true, remap = false)
    private void dynamicwaters$generatedSpeed(CallbackInfoReturnable<Float> cir) {
        if (dynamicwaters$speed != CreateCompat.PLAIN) {
            cir.setReturnValue(cir.getReturnValueF() * dynamicwaters$speed / CreateCompat.PLAIN);
        }
    }

    @Inject(method = "write", at = @At("TAIL"), remap = false)
    //? if >=1.21.6 {
    /*private void dynamicwaters$write(net.minecraft.world.level.storage.ValueOutput tag, boolean clientPacket, CallbackInfo ci) {
    *///?} else if >=1.20.5 {
    private void dynamicwaters$write(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries,
            boolean clientPacket, CallbackInfo ci) {
    //?} else {
    /*private void dynamicwaters$write(net.minecraft.nbt.CompoundTag tag, boolean clientPacket, CallbackInfo ci) {
    *///?}
        if (dynamicwaters$speed != CreateCompat.PLAIN) tag.putInt(dynamicwaters$KEY, dynamicwaters$speed);
    }

    @Inject(method = "read", at = @At("TAIL"), remap = false)
    //? if >=1.21.6 {
    /*private void dynamicwaters$read(net.minecraft.world.level.storage.ValueInput tag, boolean clientPacket, CallbackInfo ci) {
        final int speed = tag.getIntOr(dynamicwaters$KEY, 0);
    *///?} else if >=1.20.5 {
    private void dynamicwaters$read(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries,
            boolean clientPacket, CallbackInfo ci) {
        final int speed = com.AdamNew.dynamicwaters.platform.Nbt.getInt(tag, dynamicwaters$KEY);
    //?} else {
    /*private void dynamicwaters$read(net.minecraft.nbt.CompoundTag tag, boolean clientPacket, CallbackInfo ci) {
        final int speed = com.AdamNew.dynamicwaters.platform.Nbt.getInt(tag, dynamicwaters$KEY);
    *///?}
        dynamicwaters$speed = speed > CreateCompat.PLAIN ? speed : CreateCompat.PLAIN;
    }
}
