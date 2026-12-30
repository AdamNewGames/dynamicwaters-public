package com.AdamNew.dynamicwaters.client.gui.shore;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
//? if <26 {
import net.minecraft.client.renderer.block.model.BakedQuad;
//?}
//? if <1.21.11 {
import net.minecraft.client.resources.model.BakedModel;
//?}
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.GameMasterBlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class BlockSwatch {
    private record Face(TextureAtlasSprite sprite, int tint) {
    }

    private static final Map<String, List<Face>> FACES = new HashMap<>();
    private static List<Block> dressable;
    private static List<Block> plantable;
    private static List<Block> leaves;
    private static List<Block> hanging;

    private static final String[] WATER_PLANTS = {
            "minecraft:seagrass", "minecraft:tall_seagrass", "minecraft:kelp", "minecraft:sea_pickle",
            "minecraft:lily_pad", "minecraft:sugar_cane", "minecraft:frogspawn",
            "minecraft:small_dripleaf", "minecraft:big_dripleaf",
            "minecraft:tube_coral", "minecraft:brain_coral", "minecraft:bubble_coral", "minecraft:fire_coral", "minecraft:horn_coral",
            "minecraft:tube_coral_fan", "minecraft:brain_coral_fan", "minecraft:bubble_coral_fan", "minecraft:fire_coral_fan",
            "minecraft:horn_coral_fan",
    };

    private BlockSwatch() {
    }

    static Block block(String id) {
        if (RiverbankPaletteDraft.KEEP.equals(id)) return null;
        final ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) return null;
        final Block b = BuiltInRegistries.BLOCK.getOptional(rl).orElse(null);

        if (b == null && rl.getNamespace().equals("minecraft") && (rl.getPath().equals("short_grass") || rl.getPath().equals("grass"))) {
            return com.AdamNew.dynamicwaters.shore.RiverBeach.SHORT_GRASS.getBlock();
        }
        return b;
    }

    static boolean exists(String id) {
        return RiverbankPaletteDraft.KEEP.equals(id) || block(id) != null;
    }

    static boolean loose(String id) {
        return block(id) instanceof FallingBlock;
    }

    static Component name(String id) {
        if (RiverbankPaletteDraft.KEEP.equals(id)) return Component.translatable("dynamicwaters.gui.banks.keep");
        final Block b = block(id);
        return b == null ? Component.literal(id).withStyle(ChatFormatting.RED) : b.getName();
    }

    static void draw(GuiGraphics g, String id, int x, int y, int size) {
        final List<Face> faces = faces(id);
        if (faces.isEmpty()) {
            g.fill(x, y, x + size, y + size, 0xFFB000B0);
            return;
        }
        for (Face f : faces) {
            //? if >=1.21.11 {
            /*g.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, f.sprite(), x, y, size, size,
                    f.tint() == -1 ? 0xFFFFFFFF : 0xFF000000 | f.tint());
            *///?} else {
            if (f.tint() == -1) {
                g.blit(x, y, 0, size, size, f.sprite());
            } else {
                g.blit(x, y, 0, size, size, f.sprite(),
                        ((f.tint() >> 16) & 0xFF) / 255f, ((f.tint() >> 8) & 0xFF) / 255f, (f.tint() & 0xFF) / 255f, 1f);
            }
            //?}
        }
    }

    private static List<Face> faces(String id) {
        final List<Face> cached = FACES.get(id);
        if (cached != null) return cached;
        final List<Face> out = new ArrayList<>();
        final Block b = block(RiverbankPaletteDraft.KEEP.equals(id) ? "minecraft:grass_block" : id);
        if (b != null) {
            try {
                final BlockState state = b.defaultBlockState();
                final Minecraft mc = Minecraft.getInstance();
                //? if >=26 {
                /*                final net.minecraft.client.renderer.block.dispatch.BlockStateModel model =
                        mc.getModelManager().getBlockStateModelSet().get(state);
                final List<net.minecraft.client.renderer.block.dispatch.BlockStateModelPart> parts = new ArrayList<>();
                model.collectParts(RandomSource.create(42L), parts);
                final List<net.minecraft.client.resources.model.geometry.BakedQuad> quads = new ArrayList<>();
                for (var part : parts) quads.addAll(part.getQuads(Direction.NORTH));
                if (quads.isEmpty()) for (var part : parts) quads.addAll(part.getQuads(null));
                for (var q : quads) {
                    int tint = -1;
                    if (q.materialInfo().isTinted()) {
                        try {
                            final net.minecraft.client.color.block.BlockTintSource source =
                                    mc.getBlockColors().getTintSource(state, q.materialInfo().tintIndex());
                            if (source != null) tint = source.color(state);
                        } catch (Throwable t) {
                            tint = net.minecraft.world.level.GrassColor.getDefaultColor();
                        }
                    }
                    out.add(new Face(q.materialInfo().sprite(), tint));
                    if (out.size() >= 3) break;
                }
                if (out.isEmpty()) out.add(new Face(model.particleMaterial().sprite(), -1));
                *///?} else if >=1.21.11 {
                /*                final net.minecraft.client.renderer.block.model.BlockStateModel model = mc.getBlockRenderer().getBlockModel(state);
                final List<net.minecraft.client.renderer.block.model.BlockModelPart> parts = new ArrayList<>();
                model.collectParts(RandomSource.create(42L), parts);
                final List<BakedQuad> quads = new ArrayList<>();
                for (var part : parts) quads.addAll(part.getQuads(Direction.NORTH));
                if (quads.isEmpty()) for (var part : parts) quads.addAll(part.getQuads(null));
                *///?} else if neoforge {
                final BakedModel model = mc.getBlockRenderer().getBlockModel(state);
                final net.neoforged.neoforge.client.model.data.ModelData data = net.neoforged.neoforge.client.model.data.ModelData.EMPTY;
                List<BakedQuad> quads = model.getQuads(state, Direction.NORTH, RandomSource.create(42L), data, null);
                if (quads.isEmpty()) quads = model.getQuads(state, null, RandomSource.create(42L), data, null);
                //?} else {
                /*final BakedModel model = mc.getBlockRenderer().getBlockModel(state);
                List<BakedQuad> quads = model.getQuads(state, Direction.NORTH, RandomSource.create(42L));
                if (quads.isEmpty()) quads = model.getQuads(state, null, RandomSource.create(42L));
                *///?}
                //? if <26 {
                for (BakedQuad q : quads) {
                    int tint = -1;
                    if (q.isTinted()) {
                        try {
                            tint = mc.getBlockColors().getColor(state, null, null, q.getTintIndex());
                        } catch (Throwable t) {
                            tint = net.minecraft.world.level.GrassColor.getDefaultColor();
                        }
                    }
                    out.add(new Face(q.getSprite(), tint));
                    if (out.size() >= 3) break;
                }
                //?}
                //? if neoforge && <1.21.11 {
                if (out.isEmpty()) out.add(new Face(model.getParticleIcon(data), -1));
                //?} else if <1.21.11 {
                /*if (out.isEmpty()) out.add(new Face(model.getParticleIcon(), -1));
                *///?} else if <26 {
                /*if (out.isEmpty()) out.add(new Face(model.particleIcon(), -1));
                *///?}
            } catch (Throwable t) {
                out.clear();
            }
        }
        FACES.put(id, out);
        return out;
    }

    static List<Block> dressable() {
        if (dressable != null) return dressable;
        final List<Block> out = new ArrayList<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            final Item item = b.asItem();
            if (item == Items.AIR || item instanceof GameMasterBlockItem) continue;
            final BlockState s = b.defaultBlockState();
            try {
                if (s.hasBlockEntity() || !com.AdamNew.dynamicwaters.platform.Compat.solidRender(s, EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) continue;
            } catch (Throwable t) {
                continue;
            }
            out.add(b);
        }
        out.sort(Comparator.comparing(b -> b.getName().getString().toLowerCase()));
        dressable = out;
        return out;
    }

    static List<Block> plantable() {
        if (plantable != null) return plantable;
        final List<Block> out = new ArrayList<>();
        for (String id : WATER_PLANTS) {
            final Block b = block(id);
            if (b != null) out.add(b);
        }
        final List<Block> rest = new ArrayList<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            if (out.contains(b)) continue;
            final Item item = b.asItem();
            if (item == Items.AIR || item instanceof GameMasterBlockItem) continue;
            try {
                if (b.defaultBlockState().hasBlockEntity()) continue;
            } catch (Throwable t) {
                continue;
            }
            rest.add(b);
        }
        rest.sort(Comparator.comparing(b -> b.getName().getString().toLowerCase()));
        out.addAll(rest);
        plantable = out;
        return out;
    }

    static List<Block> leaves() {
        if (leaves != null) return leaves;
        final List<Block> out = new ArrayList<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            if (b instanceof net.minecraft.world.level.block.LeavesBlock
                    || b.defaultBlockState().is(net.minecraft.tags.BlockTags.LEAVES)) {
                out.add(b);
            }
        }
        out.sort(Comparator.comparing(b -> b.getName().getString().toLowerCase()));
        leaves = out;
        return out;
    }

    static List<Block> hanging() {
        if (hanging != null) return hanging;
        final List<Block> out = new ArrayList<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            if (b instanceof net.minecraft.world.level.block.VineBlock || b instanceof net.minecraft.world.level.block.MultifaceBlock
                    || b instanceof net.minecraft.world.level.block.HangingRootsBlock
                    || b instanceof net.minecraft.world.level.block.SporeBlossomBlock) {
                out.add(b);
            }
        }
        out.sort(Comparator.comparing(b -> b.getName().getString().toLowerCase()));
        hanging = out;
        return out;
    }

    static void icon(GuiGraphics g, String id, int x, int y) {
        final Block b = block(id);
        if (b != null && b.asItem() != Items.AIR) {
            com.AdamNew.dynamicwaters.client.gui.SafeItemIcon.render(g, b, x, y,
                    () -> draw(g, id, x, y, 16));
        } else {
            draw(g, id, x, y, 16);
        }
    }

    static String idOf(Block b) {
        return BuiltInRegistries.BLOCK.getKey(b).toString();
    }
}
