package com.AdamNew.dynamicwaters.client.gui.water;

import com.AdamNew.dynamicwaters.Config;
import com.AdamNew.dynamicwaters.terrain.BiomeList;
import com.AdamNew.dynamicwaters.terrain.RiverChance;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class BiomeChancesScreen extends com.AdamNew.dynamicwaters.client.gui.DWScreen {
    private static final int ROW = 26;

    record Line(String text, RiverChance.Rule rule) {
        static Line of(String text) {
            return new Line(text, RiverChance.Rule.parse(text));
        }
    }

    private final Screen parent;
    private final List<Line> lines = new ArrayList<>();

    private final List<Holder.Reference<Biome>> biomes = worldBiomes();
    private List<List<Holder.Reference<Biome>>> usedIn = List.of();
    private int selected = -1;
    private int scroll;
    private int listX, listY, listW, visible;
    private Button editButton, deleteButton, upButton, downButton;
    private long lastClick;

    public BiomeChancesScreen(Screen parent) {
        super(Component.translatable("dynamicwaters.gui.biomeChances.title").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
        this.parent = parent;
        for (String s : Config.BIOME_WATER_CHANCE.get()) lines.add(Line.of(s));
        usedIn = usage(lines, biomes);
    }

    static List<Holder.Reference<Biome>> worldBiomes() {
        final Minecraft mc = Minecraft.getInstance();
        final RegistryAccess access = mc.getSingleplayerServer() != null ? mc.getSingleplayerServer().registryAccess()
                : mc.level != null ? mc.level.registryAccess() : null;
        if (access == null) return List.of();
        try {
            return access.registryOrThrow(Registries.BIOME).holders()
                    .filter(h -> h.is(BiomeTags.IS_OVERWORLD))
                    .sorted(Comparator.comparing(h -> h.key().location().toString()))
                    .toList();
        } catch (Throwable t) {
            return List.of();
        }
    }

    static List<List<Holder.Reference<Biome>>> usage(List<Line> lines, List<Holder.Reference<Biome>> biomes) {
        final List<List<Holder.Reference<Biome>>> out = new ArrayList<>();
        final List<BiomeList> tests = new ArrayList<>();
        for (Line l : lines) {
            out.add(new ArrayList<>());
            tests.add(l.rule() == null ? BiomeList.NONE : BiomeList.of(l.rule().biomes()));
        }
        for (Holder.Reference<Biome> b : biomes) {
            for (int i = 0; i < tests.size(); i++) {
                if (tests.get(i).test(b)) {
                    out.get(i).add(b);
                    break;
                }
            }
        }
        return out;
    }

    private void save() {
        final List<String> texts = new ArrayList<>();
        for (Line l : lines) texts.add(l.text());
        com.AdamNew.dynamicwaters.client.gui.ConfigWriter.set(Config.BIOME_WATER_CHANCE, List.copyOf(texts));
        usedIn = usage(lines, biomes);
    }

    void accept(int index, RiverChance.Rule rule) {
        final Line line = new Line(rule.text(), rule);
        if (index >= 0 && index < lines.size()) {
            lines.set(index, line);
            selected = index;
        } else {
            lines.add(line);
            selected = lines.size() - 1;
        }
        save();
    }

    List<Line> lines() {
        return lines;
    }

    List<Holder.Reference<Biome>> biomes() {
        return biomes;
    }

    @Override
    protected void init() {
        listW = Math.min(400, this.width - 40);
        listX = (this.width - listW) / 2;
        listY = 36;
        visible = Math.max(1, (this.height - listY - 60) / ROW);
        scroll = Mth.clamp(scroll, 0, maxScroll());
        final int cx = this.width / 2, y1 = this.height - 52;
        editButton = addRenderableWidget(Button.builder(Component.translatable("dynamicwaters.gui.banks.edit"), b -> edit(selected))
                .bounds(cx - 154, y1, 74, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("dynamicwaters.gui.biomeChances.add"), b -> edit(-1))
                .bounds(cx - 78, y1, 74, 20)
                .tooltip(Tooltip.create(Component.translatable("dynamicwaters.gui.biomeChances.add.tooltip")))
                .build());
        deleteButton = addRenderableWidget(Button.builder(Component.translatable("dynamicwaters.gui.banks.delete"), b -> delete())
                .bounds(cx - 2, y1, 74, 20).build());
        upButton = addRenderableWidget(Button.builder(Component.literal("▲"), b -> move(-1))
                .bounds(cx + 74, y1, 38, 20)
                .tooltip(Tooltip.create(Component.translatable("dynamicwaters.gui.biomeChances.up")))
                .build());
        downButton = addRenderableWidget(Button.builder(Component.literal("▼"), b -> move(1))
                .bounds(cx + 116, y1, 38, 20)
                .tooltip(Tooltip.create(Component.translatable("dynamicwaters.gui.biomeChances.down")))
                .build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(cx - 75, this.height - 28, 150, 20).build());
        updateButtons();
    }

    private void updateButtons() {
        final boolean some = selected >= 0 && selected < lines.size();
        if (editButton != null) editButton.active = some;
        if (deleteButton != null) deleteButton.active = some;
        if (upButton != null) upButton.active = some && selected > 0;
        if (downButton != null) downButton.active = some && selected < lines.size() - 1;
    }

    private int maxScroll() {
        return Math.max(0, lines.size() - visible);
    }

    private void edit(int index) {
        final RiverChance.Rule rule = index >= 0 && index < lines.size() && lines.get(index).rule() != null
                ? lines.get(index).rule()
                : new RiverChance.Rule(List.of(), new float[] { 1.0f, 1.0f, 1.0f });
        final String text = index >= 0 && index < lines.size() && lines.get(index).rule() == null
                ? lines.get(index).text() : String.join(" ", rule.biomes());
        this.minecraft.setScreen(new BiomeChanceEditScreen(this, index >= 0 && index < lines.size() ? index : -1,
                text, rule.chances().clone()));
    }

    private void delete() {
        if (selected < 0 || selected >= lines.size()) return;
        final int index = selected;
        this.minecraft.setScreen(new ConfirmScreen(yes -> {
            if (yes) {
                lines.remove(index);
                selected = Math.min(index, lines.size() - 1);
                save();
            }
            this.minecraft.setScreen(this);
        }, Component.translatable("dynamicwaters.gui.biomeChances.deleteConfirm", index + 1),
                Component.literal(lines.get(index).text()).withStyle(ChatFormatting.GRAY)));
    }

    private void move(int by) {
        final int j = selected + by;
        if (selected < 0 || j < 0 || j >= lines.size()) return;
        java.util.Collections.swap(lines, selected, j);
        selected = j;
        save();
        if (selected < scroll) scroll = selected;
        if (selected >= scroll + visible) scroll = selected - visible + 1;
        updateButtons();
    }

    private int at(double mx, double my) {
        if (mx < listX || mx >= listX + listW || my < listY || my >= listY + visible * ROW) return -1;
        final int i = scroll + (int) ((my - listY) / ROW);
        return i < lines.size() ? i : -1;
    }

    static Component chancesText(float[] chances) {
        return Component.translatable("dynamicwaters.gui.biomeChances.short", percent(chances[0]), percent(chances[1]),
                percent(chances[2]));
    }

    static String percent(float chance) {
        return Math.round(chance * 100.0f) + "%";
    }

    static String fit(Font font, String text, int width) {
        if (font.width(text) <= width) return text;
        return font.plainSubstrByWidth(text, Math.max(0, width - font.width("..."))) + "...";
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
        g.drawCenteredString(this.font, Component.translatable("dynamicwaters.gui.biomeChances.subtitle"), this.width / 2, 21, 0x9EFFFE);
        g.fill(listX - 2, listY - 2, listX + listW + 2, listY + visible * ROW + 2, 0x80000000);
        if (lines.isEmpty()) {
            g.drawCenteredString(this.font, Component.translatable("dynamicwaters.gui.biomeChances.empty"), this.width / 2,
                    listY + 10, 0xA0A0A0);
        }
        final int hover = at(mouseX, mouseY);
        for (int k = 0; k < visible && scroll + k < lines.size(); k++) {
            final int i = scroll + k;
            final Line l = lines.get(i);
            final int y = listY + k * ROW;
            if (i == selected) g.fill(listX, y, listX + listW, y + ROW, 0x60FFFFFF);
            else if (i == hover) g.fill(listX, y, listX + listW, y + ROW, 0x30FFFFFF);
            g.drawString(this.font, (i + 1) + ".", listX + 4, y + 4, 0x9EFFFE);
            final int textX = listX + 20;
            final int used = i < usedIn.size() ? usedIn.get(i).size() : 0;
            final Component count = l.rule() == null || biomes.isEmpty() ? Component.empty()
                    : used == 0 ? Component.translatable("dynamicwaters.gui.biomeChances.unused").withStyle(ChatFormatting.GOLD)
                    : Component.translatable("dynamicwaters.gui.biomeChances.used", used).withStyle(ChatFormatting.GREEN);
            final int cw = this.font.width(count);
            g.drawString(this.font, count, listX + listW - cw - 4, y + 4, 0xFFFFFF);
            if (l.rule() == null) {
                g.drawString(this.font, fit(this.font, l.text(), listX + listW - textX - cw - 10), textX, y + 4, 0xFF7070);
                g.drawString(this.font, Component.translatable("dynamicwaters.gui.biomeChances.bad"), textX, y + 15, 0x909090);
                continue;
            }
            g.drawString(this.font, fit(this.font, String.join("  ", l.rule().biomes()), listX + listW - textX - cw - 10),
                    textX, y + 4, 0xFFFFFF);
            g.drawString(this.font, chancesText(l.rule().chances()), textX, y + 15, 0xA0A0A0);
            if (i == hover && used > 0 && mouseX > listX + listW - cw - 6 && mouseY < y + 13) {
                final List<Component> tip = new ArrayList<>();
                tip.add(Component.translatable("dynamicwaters.gui.biomeChances.usedIn").withStyle(ChatFormatting.AQUA));
                final List<Holder.Reference<Biome>> where = usedIn.get(i);
                for (int n = 0; n < Math.min(18, where.size()); n++) {
                    tip.add(Component.literal(where.get(n).key().location().toString()).withStyle(ChatFormatting.GRAY));
                }
                if (where.size() > 18) tip.add(Component.literal("+" + (where.size() - 18)).withStyle(ChatFormatting.DARK_GRAY));
                setTooltipForNextRenderPass(tip.stream().map(Component::getVisualOrderText).toList());
            }
        }
        if (maxScroll() > 0) {
            final int barX = listX + listW + 3, total = visible * ROW;
            final int knob = Math.max(8, total * visible / (visible + maxScroll()));
            final int ky = listY + (total - knob) * scroll / maxScroll();
            g.fill(barX, listY, barX + 3, listY + total, 0x40FFFFFF);
            g.fill(barX, ky, barX + 3, ky + knob, 0xC0FFFFFF);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        final int i = at(mx, my);
        if (i >= 0 && button == 0) {
            final long now = Util.getMillis();
            if (i == selected && now - lastClick < 300L) edit(i);
            selected = i;
            lastClick = now;
            updateButtons();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        scroll = Mth.clamp(scroll - (int) Math.signum(sy), 0, maxScroll());
        return true;
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }
}
