package com.AdamNew.dynamicwaters.client;

import com.AdamNew.dynamicwaters.entity.IceFloe;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.Blocks;

//? if >=1.21.11 {
/*public class IceFloeRenderer extends EntityRenderer<IceFloe, IceFloeRenderer.State> {
*///?} else {
public class IceFloeRenderer extends EntityRenderer<IceFloe> {
//?}

    private static final float TWO_PLATES_FROM = 0.5f;

    //? if >=1.21.11 {
    /*    public static final class State extends net.minecraft.client.renderer.entity.state.EntityRenderState {
        float size;
        float yRot;
        long shape;
        //? if >=26 {
        final net.minecraft.client.renderer.block.BlockModelRenderState ice = new net.minecraft.client.renderer.block.BlockModelRenderState();
        //?}
    }

    //? if >=26 {
    private static final net.minecraft.client.renderer.block.model.BlockDisplayContext DISPLAY =
            net.minecraft.client.renderer.block.model.BlockDisplayContext.create();
    private final net.minecraft.client.renderer.block.BlockModelResolver blocks;
    //?}

    public IceFloeRenderer(EntityRendererProvider.Context context) {
        super(context);
        //? if >=26 {
        this.blocks = context.getBlockModelResolver();
        //?}
        this.shadowRadius = 0.0f;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(IceFloe floe, State state, float partialTick) {
        super.extractRenderState(floe, state, partialTick);
        state.size = floe.size();
        state.yRot = floe.getYRot();
        state.shape = shapeOf(floe);
        //? if >=26 {
        blocks.update(state.ice, Blocks.ICE.defaultBlockState(), DISPLAY);
        //?}
    }

    @Override
    public void submit(State state, PoseStack pose, net.minecraft.client.renderer.SubmitNodeCollector out,
            net.minecraft.client.renderer.state.CameraRenderState camera) {
        draw(state.size, state.yRot, state.shape, pose,
                //? if >=26 {
                () -> state.ice.submit(pose, out, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor));
                //?} else {
                () -> out.submitBlock(pose, Blocks.ICE.defaultBlockState(), state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor));
                //?}
        super.submit(state, pose, out, camera);
    }
    *///?} else {
    private final net.minecraft.client.renderer.block.BlockRenderDispatcher blocks;

    public IceFloeRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.blocks = context.getBlockRenderDispatcher();
        this.shadowRadius = 0.0f;
    }

    @Override
    public void render(IceFloe floe, float yaw, float partialTick, PoseStack pose,
            net.minecraft.client.renderer.MultiBufferSource buffers, int light) {
        draw(floe.size(), floe.getYRot(), shapeOf(floe), pose, () -> blocks.renderSingleBlock(Blocks.ICE.defaultBlockState(),
                pose, buffers, light, OverlayTexture.NO_OVERLAY));
        super.render(floe, yaw, partialTick, pose, buffers, light);
    }

    @Override
    public net.minecraft.resources.ResourceLocation getTextureLocation(IceFloe floe) {
        return net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS;
    }
    //?}

    private static long shapeOf(IceFloe floe) {
        return it.unimi.dsi.fastutil.HashCommon.mix(floe.getUUID().getLeastSignificantBits());
    }

    private static void draw(float size, float yRot, long shape, PoseStack pose, Runnable block) {
        final float high = IceFloe.thickness(size);
        final float stretch = 1.0f + 0.3f * share(shape, 0);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-yRot));
        plate(pose, block, size * stretch, high, size / stretch, 0.0f, 0.0f, 0.0f, 0.0f);
        if (size >= TWO_PLATES_FROM) {
            final float side = size * (0.5f + 0.3f * share(shape, 1));
            final float low = high * 0.75f;
            final float angle = share(shape, 2) * (float) (Math.PI * 2.0);
            final float out = size * 0.45f;
            plate(pose, block, side, low, side * 0.8f, (float) Math.cos(angle) * out, high - low,
                    (float) Math.sin(angle) * out, 15.0f + 50.0f * share(shape, 3));
        }
        pose.popPose();
    }

    private static float share(long shape, int slot) {
        return ((shape >>> (slot * 8)) & 0xFF) / 255.0f;
    }

    private static void plate(PoseStack pose, Runnable block, float wide, float high, float deep, float x, float y, float z,
            float turn) {
        pose.pushPose();
        pose.translate(x, y, z);
        pose.mulPose(Axis.YP.rotationDegrees(turn));
        pose.scale(wide, high, deep);
        pose.translate(-0.5, 0.0, -0.5);
        block.run();
        pose.popPose();
    }
}
