package com.AdamNew.dynamicwaters.client.gui;

public final class DWPanorama {
    private DWPanorama() {
    }

    //? if >=1.21.11 {
    /*private static net.minecraft.client.renderer.CubeMap cube;
    private static boolean wanted;

    public static void want() {
        wanted = true;
    }

    public static net.minecraft.client.renderer.CubeMap pick(net.minecraft.client.renderer.CubeMap vanilla) {
        if (!wanted) return vanilla;
        wanted = false;
        if (cube == null) {
            final net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                    "dynamicwaters", "textures/gui/title/background/panorama");

            net.minecraft.client.Minecraft.getInstance().getTextureManager()
                    .registerAndLoad(id, new net.minecraft.client.renderer.texture.CubeMapTexture(id));
            cube = new net.minecraft.client.renderer.CubeMap(id);
        }
        return cube;
    }

    public static void extract(net.minecraft.client.gui.GuiGraphics graphics, int width, int height) {
        want();
        //? if >=26 {
        net.minecraft.client.Minecraft.getInstance().gameRenderer.panorama().extractRenderState(graphics, width, height);
        //?} else {
        net.minecraft.client.Minecraft.getInstance().gameRenderer.getPanorama().render(graphics, width, height, true);
        //?}
    }
    *///?}
}
