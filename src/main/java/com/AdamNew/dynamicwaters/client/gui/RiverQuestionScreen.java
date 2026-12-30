package com.AdamNew.dynamicwaters.client.gui;

import com.AdamNew.dynamicwaters.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import java.util.List;

public final class RiverQuestionScreen extends DWScreen {
    private static final int TEX_W = 800, TEX_H = 450;
    private static final int LINE = 10, PAD = 8, GAP = 8, BUTTON_H = 20, BOX_MAX = 560, IMAGE_MIN = 40;
    private static final int TUNNELS = 0, LOWLAND_TUNNELS = 1, STYLE = 2, CURRENT = 3;

    private record Answer(String key, ResourceLocation picture, boolean isDefault, String recommended) {
    }

    private record Page(String key, Answer left, Answer right, String speed, String note) {
    }

    private static ResourceLocation picture(String name) {
        return ResourceLocation.fromNamespaceAndPath("dynamicwaters", "textures/gui/questions/" + name + ".png");
    }

    private static final List<Page> PAGES = List.of(
            new Page("tunnels",
                    new Answer("tunnels.on", picture("tunnels_on"), false, "tunnels.on.recommended"),
                    new Answer("tunnels.off", picture("tunnels_off"), true, "recommended"),
                    "speed", "newChunks"),
            new Page("lowlandTunnels",
                    new Answer("lowlandTunnels.on", picture("lowland_tunnels_on"), false, "lowlandTunnels.on.recommended"),
                    new Answer("lowlandTunnels.off", picture("lowland_tunnels_off"), true, "recommended"),
                    "speed", "newChunks"),
            new Page("style",
                    new Answer("style.realistic", picture("rivers_realistic"), true, "style.realistic.recommended"),
                    new Answer("style.classic", picture("rivers_classic"), false, "style.classic.recommended"),
                    "speed", "newWorlds"),
            new Page("current",
                    new Answer("current.living", picture("current_living"), true, "recommended"),
                    new Answer("current.plain", picture("current_plain"), false, null),
                    "current.speed", "now"));

    private static boolean shown;

    private final Screen parent;

    private final int[] chosen = new int[PAGES.size()], asked;
    private int page;
    private int labTicks;

    private int boxX, boxY, boxW, boxH, cardW, cardH, cardY, imageW, imageH;

    private int viewY, viewH, scroll, maxScroll;
    private final int[] cardX = new int[2];
    private List<FormattedCharSequence> question = List.of(), footer = List.of();
    private final List<List<FormattedCharSequence>> descs = new java.util.ArrayList<>(List.of(List.of(), List.of()));

    private RiverQuestionScreen(Screen parent) {
        super(Component.translatable("dynamicwaters.gui.riverQuestions.title").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
        this.parent = parent;
        chosen[TUNNELS] = Config.MOUNTAIN_RIVER_TUNNELS.get() ? 0 : 1;
        chosen[LOWLAND_TUNNELS] = Config.LOWLAND_RIVER_TUNNELS.get() != Config.RiverTunnels.OFF ? 0 : 1;
        chosen[STYLE] = Config.LOWLAND_RIVER_STYLE.get() == Config.LowlandRiverStyle.CLASSIC ? 1 : 0;
        chosen[CURRENT] = Config.REALISTIC_CURRENT.get() || Config.LIVING_CURRENT.get() ? 0 : 1;
        asked = chosen.clone();
    }

    public static boolean toAsk() {
        return !shown && Config.RIVER_QUESTIONS.get();
    }

    public static boolean askOn(Screen title) {
        if (!toAsk()) return false;
        final Minecraft mc = Minecraft.getInstance();
        mc.tell(() -> {
            if (shown || mc.screen != title) return;
            shown = true;
            mc.setScreen(new RiverQuestionScreen(title));
        });
        return true;
    }

    private Page page() {
        return PAGES.get(page);
    }

    private static Component t(String key) {
        return Component.translatable("dynamicwaters.gui.riverQuestions." + key);
    }

    @Override
    protected boolean ownScale() {
        return false;
    }

    @Override
    protected void init() {
        boxW = Math.min(BOX_MAX, this.width - 16);
        cardW = (boxW - 2 * PAD - GAP) / 2;
        final Page p = page();
        question = this.font.split(Component.empty()
                .append(Component.translatable("dynamicwaters.gui.riverQuestions.step", page + 1, PAGES.size())
                        .withStyle(ChatFormatting.GRAY)).append(" ")
                .append(t(p.key() + ".question").copy().withStyle(ChatFormatting.WHITE)), boxW - 2 * PAD);
        footer = this.font.split(Component.empty()
                .append(t(p.speed()).copy().withStyle(ChatFormatting.GREEN)).append(" ")
                .append(t(p.note()).copy().withStyle(ChatFormatting.YELLOW)).append("\n")
                .append(t("later").copy().withStyle(ChatFormatting.GRAY)), boxW - 2 * PAD);
        int descLines = 0;
        for (int i = 0; i < 2; i++) {
            final Answer a = i == 0 ? p.left() : p.right();
            final Component desc = a.recommended() == null ? t(a.key() + ".desc") : Component.empty()
                    .append(t(a.recommended()).copy().withStyle(ChatFormatting.GREEN)).append("\n")
                    .append(t(a.key() + ".desc"));
            descs.set(i, this.font.split(desc, cardW - 8));
            descLines = Math.max(descLines, descs.get(i).size());
        }

        final int cardText = 4 + 4 + LINE + 3 + descLines * LINE + 4;
        final int head = PAD + LINE + 4 + question.size() * LINE + 6;
        final int foot = 6 + footer.size() * LINE;
        final int tail = 6 + BUTTON_H + PAD;
        final int room = this.height - 8;
        imageH = Math.max(IMAGE_MIN, Math.min(cardW * TEX_H / TEX_W, room - head - cardText - foot - tail));
        imageW = Math.min(cardW - 8, imageH * TEX_W / TEX_H);
        imageH = imageW * TEX_H / TEX_W;
        cardH = imageH + cardText;
        final int content = cardH + foot;
        boxH = Math.min(room, head + content + tail);
        viewH = Math.max(0, boxH - head - tail);
        maxScroll = Math.max(0, content - viewH);
        scroll = Mth.clamp(scroll, 0, maxScroll);
        boxX = (this.width - boxW) / 2;
        boxY = Math.max(4, (this.height - boxH) / 2);
        viewY = boxY + head;
        cardY = viewY - scroll;
        cardX[0] = boxX + PAD;
        cardX[1] = boxX + PAD + cardW + GAP;

        final int y = boxY + boxH - PAD - BUTTON_H, w = Math.min(120, (boxW - 2 * PAD - GAP) / 2);
        final boolean last = page == PAGES.size() - 1;
        addRenderableWidget(Button.builder(page == 0 ? t("skip") : t("back"), b -> {
            if (page == 0) onClose();
            else turn(page - 1);
        }).bounds(boxX + PAD, y, w, BUTTON_H).build());
        addRenderableWidget(Button.builder(last ? t("done") : t("next"), b -> {
            if (last) done();
            else turn(page + 1);
        }).bounds(boxX + boxW - PAD - w, y, w, BUTTON_H).build());
    }

    private void turn(int to) {
        page = to;
        scroll = 0;
        this.rebuildWidgets();
    }

    private void done() {
        ConfigWriter.set(Config.MOUNTAIN_RIVER_TUNNELS, chosen[TUNNELS] == 0);
        if (chosen[LOWLAND_TUNNELS] != asked[LOWLAND_TUNNELS]) {
            ConfigWriter.set(Config.LOWLAND_RIVER_TUNNELS, chosen[LOWLAND_TUNNELS] == 0 ? Config.RiverTunnels.NEW : Config.RiverTunnels.OFF);
        }
        ConfigWriter.set(Config.LOWLAND_RIVER_STYLE, chosen[STYLE] == 1 ? Config.LowlandRiverStyle.CLASSIC : Config.LowlandRiverStyle.REALISTIC);
        if (chosen[CURRENT] != asked[CURRENT]) {
            ConfigWriter.set(Config.REALISTIC_CURRENT, chosen[CURRENT] == 0);
            ConfigWriter.set(Config.LIVING_CURRENT, chosen[CURRENT] == 0);
        }
        answered();
        this.minecraft.setScreen(parent);
    }

    private static void answered() {
        ConfigWriter.set(Config.RIVER_QUESTIONS, false);
    }

    private int cardAt(double mouseX, double mouseY) {
        if (mouseY < Math.max(cardY, viewY) || mouseY >= Math.min(cardY + cardH, viewY + viewH)) return -1;
        for (int i = 0; i < 2; i++) {
            if (mouseX >= cardX[i] && mouseX < cardX[i] + cardW) return i;
        }
        return -1;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        final int card = cardAt(mouseX, mouseY);
        if (button != 0 || card < 0) return false;
        chosen[page] = card;
        this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (maxScroll <= 0) return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        scroll = Mth.clamp(scroll - (int) Math.signum(scrollY) * 3 * LINE, 0, maxScroll);
        cardY = viewY - scroll;
        return true;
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
        int y = boxY + PAD + LINE + 4;
        for (FormattedCharSequence line : question) {
            graphics.drawCenteredString(this.font, line, this.width / 2, y, 0xFFFFFF);
            y += LINE;
        }
        final int hover = cardAt(mouseX, mouseY);
        graphics.enableScissor(boxX, viewY, boxX + boxW, viewY + viewH);
        for (int i = 0; i < 2; i++) renderCard(graphics, i, hover == i);
        y = cardY + cardH + 6;
        for (FormattedCharSequence line : footer) {
            graphics.drawCenteredString(this.font, line, this.width / 2, y, 0xFFFFFF);
            y += LINE;
        }
        graphics.disableScissor();

        if (maxScroll > 0 && viewH > 0) {
            final int content = viewH + maxScroll;
            final int barX = boxX + boxW - PAD / 2 - 1;
            final int thumb = Math.max(8, viewH * viewH / content);
            final int thumbY = viewY + (viewH - thumb) * scroll / maxScroll;
            graphics.fill(barX - 1, viewY, barX + 1, viewY + viewH, 0x40FFFFFF);
            graphics.fill(barX - 1, thumbY, barX + 1, thumbY + thumb, 0xC055FFFF);
        }
    }

    private void renderCard(GuiGraphics graphics, int i, boolean hover) {
        final Answer a = i == 0 ? page().left() : page().right();
        final boolean on = chosen[page] == i;
        final int x = cardX[i], y = cardY;
        graphics.fill(x, y, x + cardW, y + cardH, on ? 0x5022AACC : hover ? 0x30FFFFFF : 0x30000000);
        final int edge = on ? 0xFF55FFFF : hover ? 0xFFB0B0B0 : 0xFF404850;
        final int t = on ? 2 : 1;
        graphics.fill(x, y, x + cardW, y + t, edge);
        graphics.fill(x, y + cardH - t, x + cardW, y + cardH, edge);
        graphics.fill(x, y, x + t, y + cardH, edge);
        graphics.fill(x + cardW - t, y, x + cardW, y + cardH, edge);
        final int ix = x + (cardW - imageW) / 2, iy = y + 4;
        //? if >=1.21.11 {
        /*graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, a.picture(), ix, iy, 0.0F, 0.0F,
                imageW, imageH, TEX_W, TEX_H, TEX_W, TEX_H);
        *///?} else {
        graphics.blit(a.picture(), ix, iy, imageW, imageH, 0.0F, 0.0F, TEX_W, TEX_H, TEX_W, TEX_H);
        //?}
        if (!on) graphics.fill(ix, iy, ix + imageW, iy + imageH, 0x50000000);
        final MutableComponent name = t(a.key()).copy().withStyle(on ? ChatFormatting.AQUA : ChatFormatting.WHITE, ChatFormatting.BOLD);
        if (a.isDefault()) name.append(Component.literal(" ").append(t("default")).withStyle(ChatFormatting.GRAY));
        int ty = iy + imageH + 4;
        graphics.drawCenteredString(this.font, name, x + cardW / 2, ty, 0xFFFFFF);
        ty += LINE + 3;
        for (FormattedCharSequence line : descs.get(i)) {
            graphics.drawString(this.font, line, x + 4, ty, on ? 0xFFFFFF : 0xC0C0C0);
            ty += LINE;
        }
    }

    @Override
    public void onClose() {
        answered();
        this.minecraft.setScreen(parent);
    }

    @Override
    public void tick() {
        super.tick();
        if (ConfigLab.FOLDER == null || this.minecraft.getOverlay() != null || ++labTicks % 20 != 0) return;
        ConfigLab.shot("rivers_" + page);
        if (page + 1 < PAGES.size()) turn(page + 1);
        else done();
    }
}
