package com.AdamNew.dynamicwaters.client.gui.water;

import com.AdamNew.dynamicwaters.RiverBiomeRules;
import com.AdamNew.dynamicwaters.terrain.BiomeList;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.biome.Biome;

import java.util.ArrayList;
import java.util.List;

final class RiverBiomeEditScreen extends com.AdamNew.dynamicwaters.client.gui.DWScreen {
    private static final int LAND_Y = 46, RIVER_Y = 86;

    private final RiverBiomesScreen parent;
    private final int index;
    private String biomesText, riverText;
    private EditBox biomesBox, riverBox;
    private Button saveButton;

    RiverBiomeEditScreen(RiverBiomesScreen parent, int index, String biomesText, String riverText) {
        super(Component.translatable("dynamicwaters.gui.riverBiomes.editTitle"));
        this.parent = parent;
        this.index = index;
        this.biomesText = biomesText;
        this.riverText = riverText;
    }

    @Override
    protected void init() {
        final int cx = this.width / 2, left = cx - 130;
        biomesBox = box(left, LAND_Y, "dynamicwaters.gui.biomeChances.biomes", "minecraft:plains #minecraft:is_savanna", biomesText);
        riverBox = box(left, RIVER_Y, "dynamicwaters.gui.riverBiomes.river", "mymod:plains_river", riverText);
        biomesBox.setResponder(v -> {
            biomesText = v;
            check();
        });
        riverBox.setResponder(v -> {
            riverText = v;
            check();
        });
        addRenderableWidget(Button.builder(Component.translatable("dynamicwaters.gui.biomeChances.pick"),
                        b -> this.minecraft.setScreen(new BiomePickerScreen(this, this::addBiome)))
                .bounds(left + 200, LAND_Y, 60, 20)
                .tooltip(Tooltip.create(Component.translatable("dynamicwaters.gui.biomeChances.pick.tooltip")))
                .build());
        addRenderableWidget(Button.builder(Component.translatable("dynamicwaters.gui.riverBiomes.pick"),
                        b -> this.minecraft.setScreen(new BiomePickerScreen(this, id -> riverText = id, false)))
                .bounds(left + 200, RIVER_Y, 60, 20)
                .tooltip(Tooltip.create(Component.translatable("dynamicwaters.gui.riverBiomes.pick.tooltip")))
                .build());
        saveButton = addRenderableWidget(Button.builder(Component.translatable("dynamicwaters.gui.biomeChances.save"), b -> save())
                .bounds(cx - 102, this.height - 28, 100, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
                .bounds(cx + 2, this.height - 28, 100, 20).build());
        check();
    }

    private EditBox box(int x, int y, String name, String hint, String value) {
        final EditBox box = new EditBox(this.font, x, y, 196, 20, Component.translatable(name));
        box.setMaxLength(1024);
        box.setHint(Component.literal(hint).withStyle(ChatFormatting.DARK_GRAY));
        box.setValue(value);
        return addRenderableWidget(box);
    }

    private void addBiome(String id) {
        final List<String> now = biomes();
        if (!now.contains(id)) now.add(id);
        biomesText = String.join(" ", now);
    }

    private List<String> biomes() {
        return BiomeChanceEditScreen.split(biomesText);
    }

    private boolean riverOk() {
        final String river = riverText.trim();
        return river.contains(":") && !river.startsWith("#") && !river.endsWith("*") && BiomeChanceEditScreen.written(List.of(river));
    }

    private void check() {
        final boolean land = BiomeChanceEditScreen.written(biomes()), river = riverOk();
        biomesBox.setTextColor(land ? 0xE0E0E0 : 0xFF5555);
        riverBox.setTextColor(river ? 0xE0E0E0 : 0xFF5555);
        if (saveButton != null) saveButton.active = land && river;
    }

    private void save() {
        if (!saveButton.active) return;
        parent.accept(index, new RiverBiomeRules.Rule(List.copyOf(biomes()), riverText.trim()));
        this.minecraft.setScreen(parent);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (this.minecraft.level == null) com.AdamNew.dynamicwaters.client.gui.DWConfigScreen.backdrop(g, this.width, this.height, partialTick);
        else super.renderBackground(g, mouseX, mouseY, partialTick);
        com.AdamNew.dynamicwaters.client.gui.DWConfigScreen.tintWater(g, this.width, this.height);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(this.font, this.title, this.width / 2, 8, 0xFFFFFF);
        final int left = this.width / 2 - 130;
        g.drawString(this.font, Component.translatable("dynamicwaters.gui.riverBiomes.land"), left, LAND_Y - 12, 0x9EFFFE);
        g.drawString(this.font, Component.translatable("dynamicwaters.gui.riverBiomes.river"), left, RIVER_Y - 12, 0x9EFFFE);
        int y = RIVER_Y + 26;
        final List<Holder.Reference<Biome>> all = parent.biomes();
        if (all.isEmpty()) {
            g.drawString(this.font, Component.translatable("dynamicwaters.gui.biomeChances.noWorld"), left, y, 0xA0A0A0);
            return;
        }
        if (riverOk() && BiomePickerScreen.ownColor(riverText.trim()) < 0) {
            g.drawString(this.font, Component.translatable("dynamicwaters.gui.riverBiomes.noBiome"), left, y, 0xFFAA00);
        }
        y += 14;
        final BiomeList test = BiomeList.of(biomes());
        final List<String> hit = new ArrayList<>();
        for (Holder.Reference<Biome> b : all) {
            if (test.test(b)) hit.add(b.key().location().toString());
        }
        g.drawString(this.font, Component.translatable("dynamicwaters.gui.biomeChances.matches", hit.size()), left, y,
                hit.isEmpty() ? 0xFFAA00 : 0x80FF80);
        final int rows = Math.max(0, (this.height - 40 - (y + 12)) / 10);
        for (int k = 0; k < Math.min(rows, hit.size()); k++) {
            final boolean last = k == rows - 1 && hit.size() > rows;
            g.drawString(this.font, last ? "+" + (hit.size() - k) : hit.get(k), left + 8, y + 12 + k * 10, 0x909090);
        }
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }
}
