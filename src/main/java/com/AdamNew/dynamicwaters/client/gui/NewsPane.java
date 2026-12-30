package com.AdamNew.dynamicwaters.client.gui;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

final class NewsPane {
    private static final int PAD = 12, BULLET = 12, LINE = 12;

    private static final int BLUE = 0x47A8EB, TEXT = 0xD0D0D0, RULE = 0x90C8D0D4;

    private static final ResourceLocation BANNER =
            ResourceLocation.fromNamespaceAndPath("dynamicwaters", "textures/gui/news/banner.png");

    private static int[] bannerSize;

    private record Line(FormattedCharSequence text, int x, int y, int colour) {
    }

    private final Font font;
    private final int x, y, w, h;
    private final List<Line> lines = new ArrayList<>();

    private final List<Integer> rules = new ArrayList<>();
    private final int textH, bannerH, bannerV, bannerVH;
    private int scroll;

    NewsPane(Font font, int x, int y, int w, int h, int scroll) {
        this.font = font;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        final int tw = textWidth();

        final int[] banner = bannerSize();
        bannerH = banner[0] > 0 ? Math.min(tw * banner[1] / banner[0], Math.max(56, view() / 2)) : 0;
        bannerVH = banner[0] > 0 ? Math.min(banner[1], banner[0] * bannerH / tw) : 0;
        bannerV = (banner[1] - bannerVH) / 2;
        int at = bannerH > 0 ? bannerH + 12 : 0;
        at = centred(Component.translatable("dynamicwaters.gui.news.heading",
                com.AdamNew.dynamicwaters.platform.Platform.modVersion("dynamicwaters"))
                .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD), tw, at, 0xFFFFFF);
        at = centred(Component.translatable("dynamicwaters.gui.news.intro"), tw, at + 4, 0xA8A8A8);
        final FormattedCharSequence bullet = Component.literal("•").getVisualOrderText();
        for (DWConfigCategories.News n : DWConfigCategories.news()) {
            at += 12;
            rules.add(at);
            at = centred(n.title().copy().withStyle(ChatFormatting.BOLD), tw, at + 14, BLUE) + 8;
            for (String p : n.points()) {
                final Component lead = n.lead(p);
                final MutableComponent point = Component.empty();
                if (lead != null) {
                    point.append(lead.copy().withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD))
                            .append(Component.literal(": ").withStyle(ChatFormatting.WHITE));
                }
                point.append(n.text(p));
                final List<FormattedCharSequence> split = font.split(point, tw - BULLET);
                for (int i = 0; i < split.size(); i++) {
                    if (i == 0) lines.add(new Line(bullet, 3, at, BLUE));
                    lines.add(new Line(split.get(i), BULLET, at, TEXT));
                    at += LINE;
                }
                at += 6;
            }
        }
        textH = at;
        scrollTo(scroll);
    }

    private int textWidth() {
        return w - 2 * PAD - 6;
    }

    private int view() {
        return h - 2 * PAD;
    }

    private static int[] bannerSize() {
        if (bannerSize == null) {
            bannerSize = new int[] {0, 0};
            try {
                final java.util.Optional<net.minecraft.server.packs.resources.Resource> res =
                        Minecraft.getInstance().getResourceManager().getResource(BANNER);
                if (res.isPresent()) {
                    try (java.io.InputStream in = res.get().open();
                            com.mojang.blaze3d.platform.NativeImage img = com.mojang.blaze3d.platform.NativeImage.read(in)) {
                        bannerSize = new int[] {img.getWidth(), img.getHeight()};
                    }
                }
            } catch (Exception e) {
                com.mojang.logging.LogUtils.getLogger().warn("Dynamic Waters: the welcome banner could not be read", e);
            }
        }
        return bannerSize;
    }

    private int centred(Component text, int tw, int at, int colour) {
        for (FormattedCharSequence l : font.split(text, tw)) {
            lines.add(new Line(l, (tw - font.width(l)) / 2, at, colour));
            at += LINE;
        }
        return at;
    }

    int scroll() {
        return scroll;
    }

    void scrollTo(int to) {
        scroll = Mth.clamp(to, 0, Math.max(0, textH - view()));
    }

    void wheel(double turn) {
        scrollTo(scroll - (int) Math.signum(turn) * 3 * LINE);
    }

    boolean page() {
        if (scroll >= textH - view()) return false;
        scrollTo(scroll + view() - 2 * LINE);
        return true;
    }

    boolean over(double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    void render(GuiGraphics graphics) {
        final int x0 = x + PAD, y0 = y + PAD - scroll, tw = textWidth(), bottom = y + h;
        graphics.enableScissor(x, y, x + w, bottom);
        if (bannerH > 0 && y0 + bannerH > y) {
            final int[] b = bannerSize();
            //? if >=1.21.11 {
            /*graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, BANNER, x0, y0, 0.0F, bannerV,
                    tw, bannerH, b[0], bannerVH, b[0], b[1]);
            *///?} else {
            graphics.blit(BANNER, x0, y0, tw, bannerH, 0.0F, bannerV, b[0], bannerVH, b[0], b[1]);
            //?}
        }
        for (int r : rules) {
            final int at = y0 + r;
            if (at >= y && at < bottom) graphics.fill(x0, at, x0 + tw, at + 1, RULE);
        }
        for (Line l : lines) {
            final int at = y0 + l.y();
            if (at + 12 < y || at - 4 > bottom) continue;
            graphics.drawString(font, l.text(), x0 + l.x(), at, l.colour());
        }
        graphics.disableScissor();
        final int most = textH - view();
        if (most > 0) {
            final int bar = Math.max(24, h * view() / textH);
            final int at = y + (h - bar) * scroll / most;
            graphics.fill(x + w - 5, at, x + w - 3, at + bar, Flat.BAR);
        }
    }
}
