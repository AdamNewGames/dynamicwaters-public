package com.AdamNew.dynamicwaters.client.gui.water;

import com.AdamNew.dynamicwaters.terrain.BiomeList;
import com.AdamNew.dynamicwaters.terrain.RiverChance;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;

import java.util.ArrayList;
import java.util.List;

final class BiomeChanceEditScreen extends com.AdamNew.dynamicwaters.client.gui.DWScreen {
    private final BiomeChancesScreen parent;
    private final int index;
    private String biomesText;
    private final float[] chances;
    private EditBox biomesBox;
    private Button saveButton;

    BiomeChanceEditScreen(BiomeChancesScreen parent, int index, String biomesText, float[] chances) {
        super(Component.translatable("dynamicwaters.gui.biomeChances.editTitle"));
        this.parent = parent;
        this.index = index;
        this.biomesText = biomesText;
        this.chances = chances;
    }

    @Override
    protected void init() {
        final int cx = this.width / 2, left = cx - 130;
        int y = 46;
        biomesBox = new EditBox(this.font, left, y, 196, 20, Component.translatable("dynamicwaters.gui.biomeChances.biomes"));
        biomesBox.setMaxLength(1024);
        biomesBox.setHint(Component.literal("minecraft:desert #minecraft:is_badlands").withStyle(ChatFormatting.DARK_GRAY));
        biomesBox.setValue(biomesText);
        biomesBox.setResponder(v -> {
            biomesText = v;
            biomesBox.setTextColor(biomesOk() ? 0xE0E0E0 : 0xFF5555);
            updateSave();
        });
        addRenderableWidget(biomesBox);
        addRenderableWidget(Button.builder(Component.translatable("dynamicwaters.gui.biomeChances.pick"),
                        b -> this.minecraft.setScreen(new BiomePickerScreen(this, this::addBiome)))
                .bounds(left + 200, y, 60, 20)
                .tooltip(Tooltip.create(Component.translatable("dynamicwaters.gui.biomeChances.pick.tooltip")))
                .build());
        y += 34;
        for (RiverChance.Kind k : RiverChance.Kind.values()) {
            addRenderableWidget(new Chance(left, y, 260, k));
            y += 24;
        }
        biomesBox.setTextColor(biomesOk() ? 0xE0E0E0 : 0xFF5555);
        saveButton = addRenderableWidget(Button.builder(Component.translatable("dynamicwaters.gui.biomeChances.save"), b -> save())
                .bounds(cx - 102, this.height - 28, 100, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
                .bounds(cx + 2, this.height - 28, 100, 20).build());
        updateSave();
    }

    private void addBiome(String id) {
        final List<String> now = biomes();
        if (!now.contains(id)) now.add(id);
        biomesText = String.join(" ", now);
    }

    private List<String> biomes() {
        return split(biomesText);
    }

    static List<String> split(String text) {
        final List<String> out = new ArrayList<>();
        for (String b : text.trim().split("\\s+")) {
            if (!b.isEmpty()) out.add(b);
        }
        return out;
    }

    static boolean written(List<String> list) {
        if (list.isEmpty()) return false;
        for (String b : list) {
            if (b.equals("*")) continue;
            String n = b.startsWith("#") ? b.substring(1) : b;
            if (n.endsWith("*")) n = n.substring(0, n.length() - 1) + "x";
            if (!n.contains(":") || ResourceLocation.tryParse(n) == null) return false;
        }
        return true;
    }

    private boolean biomesOk() {
        return written(biomes());
    }

    private void updateSave() {
        if (saveButton != null) saveButton.active = biomesOk();
    }

    private void save() {
        if (!biomesOk()) return;
        parent.accept(index, new RiverChance.Rule(List.copyOf(biomes()), chances.clone()));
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
        g.drawString(this.font, Component.translatable("dynamicwaters.gui.biomeChances.biomes"), left, 34, 0x9EFFFE);

        final int y = 46 + 34 + 3 * 24 + 6;
        final List<Holder.Reference<Biome>> all = parent.biomes();
        if (all.isEmpty()) {
            g.drawString(this.font, Component.translatable("dynamicwaters.gui.biomeChances.noWorld"), left, y, 0xA0A0A0);
            return;
        }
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

    private final class Chance extends AbstractSliderButton {
        private final RiverChance.Kind kind;

        Chance(int x, int y, int width, RiverChance.Kind kind) {
            super(x, y, width, 20, Component.empty(), chances[kind.ordinal()]);
            this.kind = kind;
            updateMessage();
            setTooltip(Tooltip.create(Component.translatable("dynamicwaters.gui.biomeChances." + kind.word + ".tooltip")));
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.translatable("dynamicwaters.gui.biomeChances." + kind.word,
                    BiomeChancesScreen.percent((float) (Math.round(this.value * 20.0) / 20.0))));
        }

        @Override
        protected void applyValue() {
            chances[kind.ordinal()] = (float) (Math.round(this.value * 20.0) / 20.0);
        }
    }
}
