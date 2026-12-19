package com.AdamNew.dynamicwaters.client.gui;

import com.AdamNew.dynamicwaters.TerrainPreset;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import java.util.List;

public final class PresetQuestionScreen extends DWScreen {
    private static final int LINE = 11, PAD = 12, BUTTON_H = 20, GAP = 4;

    private static boolean shown;

    private final Screen parent;
    private final TerrainPreset preset;
    private List<FormattedCharSequence> lines = List.of();
    private int boxX, boxY, boxW, boxH;
    private int scroll, visible;
    private int labTicks;

    private PresetQuestionScreen(Screen parent, TerrainPreset preset) {
        super(Component.translatable("dynamicwaters.gui.presetQuestion.title", DWConfigCategories.presetName(preset))
                .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
        this.parent = parent;
        this.preset = preset;
    }

    public static void askOn(Screen title) {
        if (shown) return;
        final TerrainPreset preset = TerrainPreset.recommended();
        if (!TerrainPreset.toAsk(preset)) return;
        final Minecraft mc = Minecraft.getInstance();
        mc.tell(() -> {
            if (shown || mc.screen != title) return;
            shown = true;
            mc.setScreen(new PresetQuestionScreen(title, preset));
        });
    }

    private Component text() {
        final MutableComponent out = Component.empty();
        out.append(Component.translatable("dynamicwaters.gui.presetQuestion.text"));
        out.append("\n").append(DWConfigCategories.presetChanges(preset));
        out.append("\n\n").append(Component.translatable("dynamicwaters.gui.presets." + preset.name() + ".desc").withStyle(ChatFormatting.GRAY));
        if (preset.slower()) {
            out.append("\n\n").append(Component.literal("⚠ ").append(Component.translatable("dynamicwaters.gui.presets.slower"))
                    .withStyle(ChatFormatting.GOLD));
        }
        out.append("\n").append(Component.translatable("dynamicwaters.gui.presets.newWorlds").withStyle(ChatFormatting.YELLOW));
        out.append("\n").append(Component.translatable("dynamicwaters.gui.presetQuestion.later").withStyle(ChatFormatting.GRAY));
        return out;
    }

    @Override
    protected boolean ownScale() {
        return false;
    }

    @Override
    protected void init() {
        boxW = Math.min(400, this.width - 24);
        lines = this.font.split(text(), boxW - 2 * PAD);
        final int rest = PAD + LINE + 6 + 8 + BUTTON_H + PAD;
        visible = Mth.clamp((this.height - 16 - rest) / LINE, 1, lines.size());
        scroll = Mth.clamp(scroll, 0, lines.size() - visible);
        boxH = rest + visible * LINE;
        boxX = (this.width - boxW) / 2;
        boxY = (this.height - boxH) / 2;

        final int y = boxY + boxH - PAD - BUTTON_H;
        final int w = (boxW - 2 * PAD - 2 * GAP) / 3;
        final int x = boxX + PAD;
        addRenderableWidget(Button.builder(Component.translatable("dynamicwaters.gui.presetQuestion.use"), b -> {
            ConfigWriter.apply(preset);
            onClose();
        }).bounds(x, y, w, BUTTON_H).build());
        addRenderableWidget(Button.builder(Component.translatable("dynamicwaters.gui.presetQuestion.keep"), b -> onClose())
                .bounds(x + w + GAP, y, w, BUTTON_H).build());
        addRenderableWidget(Button.builder(Component.translatable("dynamicwaters.gui.presetQuestion.all"), b -> {
            TerrainPreset.markAsked(preset);
            this.minecraft.setScreen(DWConfigScreen.onPresets(parent));
        }).bounds(x + 2 * (w + GAP), y, w, BUTTON_H).build());
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        DWConfigScreen.panorama(graphics, this.width, this.height, 1.0F, partialTick);
        DWConfigScreen.tintWater(graphics, this.width, this.height);
        graphics.fill(boxX, boxY, boxX + boxW, boxY + boxH, 0xC0000810);
        graphics.fill(boxX, boxY, boxX + boxW, boxY + 1, 0x8055FFFF);
        graphics.fill(boxX, boxY + boxH - 1, boxX + boxW, boxY + boxH, 0x8055FFFF);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, boxY + PAD, 0xFFFFFF);
        final int top = boxY + PAD + LINE + 6;
        for (int i = 0; i < visible; i++) {
            graphics.drawString(this.font, lines.get(scroll + i), boxX + PAD, top + i * LINE, 0xFFFFFF);
        }
        if (scroll > 0) graphics.drawString(this.font, "▲", boxX + boxW - 11, top, 0x9EFFFE);
        if (scroll + visible < lines.size()) {
            graphics.drawString(this.font, "▼", boxX + boxW - 11, top + (visible - 1) * LINE, 0x9EFFFE);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Mth.clamp(scroll - (int) Math.signum(scrollY), 0, lines.size() - visible);
        return true;
    }

    @Override
    public void onClose() {
        TerrainPreset.markAsked(preset);
        this.minecraft.setScreen(parent);
    }

    @Override
    public void tick() {
        super.tick();
        if (ConfigLab.FOLDER == null || this.minecraft.getOverlay() != null || ++labTicks != 20) return;
        ConfigLab.shot("question");
        ConfigWriter.apply(preset);
        TerrainPreset.markAsked(preset);
        this.minecraft.setScreen(DWConfigScreen.onPresets(parent));
    }
}
