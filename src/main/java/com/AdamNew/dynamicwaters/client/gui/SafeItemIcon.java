package com.AdamNew.dynamicwaters.client.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class SafeItemIcon {
    private static final Set<Item> BROKEN = ConcurrentHashMap.newKeySet();

    private SafeItemIcon() {
    }

    public static boolean ready(Item item) {
        //? if >=26 {
        /*return item.builtInRegistryHolder().areComponentsBound();
        *///?} else {
        return true;
        //?}
    }

    public static void render(GuiGraphics g, ItemLike from, int x, int y, Runnable fallback) {
        final Item item = from.asItem();
        if (!ready(item)) {
            if (fallback != null) fallback.run();
            else texture(g, item, x, y);
            return;
        }
        if (BROKEN.contains(item)) {
            if (fallback != null) fallback.run();
            return;
        }
        final ItemStack stack = new ItemStack(item);
        if (stack.isEmpty()) {
            if (fallback != null) fallback.run();
            return;
        }
        //? if >=1.21.11 {
        /*        try {
            g.item(stack, x, y);
        } catch (Throwable t) {
            BROKEN.add(item);
            if (fallback != null) fallback.run();
        }
        *///?} else {
        final PoseStack.Pose top = g.pose().last();
        try {
            g.renderItem(stack, x, y);
        } catch (Throwable t) {
            while (g.pose().last() != top && !g.pose().clear()) g.pose().popPose();
            com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
            BROKEN.add(item);
            if (fallback != null) fallback.run();
        }
        //?}
    }

    private static void texture(GuiGraphics g, Item item, int x, int y) {
        //? if >=1.21.11 {
        /*final String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).getPath();
        final String path = switch (id) {
            case "stone", "blue_ice", "gravel", "lily_pad", "fern", "oak_sapling" -> "block/" + id;
            case "clock" -> "item/clock_00";
            case "compass" -> "item/compass_16";
            default -> "item/" + id;
        };

        final int tint = id.equals("lily_pad") ? 0xFF71C35C : id.equals("fern") ? 0xFF7CBD6B : -1;

        final int in = id.equals("stone") || id.equals("blue_ice") || id.equals("gravel") ? 2 : 0;
        g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,
                net.minecraft.resources.ResourceLocation.withDefaultNamespace("textures/" + path + ".png"), x + in, y + in, 0.0F, 0.0F,
                16 - 2 * in, 16 - 2 * in, 16, 16, 16, 16, tint);
        *///?}
    }
}
