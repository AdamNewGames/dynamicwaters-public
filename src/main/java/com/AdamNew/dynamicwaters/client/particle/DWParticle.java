package com.AdamNew.dynamicwaters.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SpriteSet;

public abstract class DWParticle extends
        //? if >=1.21.11 {
        /*net.minecraft.client.particle.SingleQuadParticle
        *///?} else {
        net.minecraft.client.particle.TextureSheetParticle
        //?}
{
    protected DWParticle(ClientLevel level, double x, double y, double z) {
        //? if >=1.21.11 {
        /*super(level, x, y, z, null);
        *///?} else {
        super(level, x, y, z);
        //?}
    }

    protected abstract boolean translucent();

    protected final int gameLight(float partialTick) {
        //? if >=26 {
        /*return super.getLightCoords(partialTick);
        *///?} else {
        return super.getLightColor(partialTick);
        //?}
    }

    //? if >=1.21.11 {
    /*protected void pickSprite(SpriteSet sprites) {
        this.setSprite(sprites.get(this.random));
    }

    @Override
    protected Layer getLayer() {
        return translucent() ? Layer.TRANSLUCENT : Layer.OPAQUE;
    }
    *///?} else {
    @Override
    public net.minecraft.client.particle.ParticleRenderType getRenderType() {
        return translucent() ? net.minecraft.client.particle.ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT
                : net.minecraft.client.particle.ParticleRenderType.PARTICLE_SHEET_OPAQUE;
    }
    //?}
}
