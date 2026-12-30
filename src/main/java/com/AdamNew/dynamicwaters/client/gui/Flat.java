package com.AdamNew.dynamicwaters.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.IntConsumer;

final class Flat {
    static final int PANEL = 0xEC0D131B, SIDE = 0x78090D13, LINE = 0xFF2C3C4C, ROW = 0x0CFFFFFF, ROW_HOVER = 0x2A5ABEEB;
    static final int BOX = 0xFF1E2935, BOX_HOVER = 0xFF283746, BOX_LINE = 0xFF3A4E60, BOX_LINE_HOVER = 0xFF5A7C94;
    static final int MAIN = 0xFF287092, MAIN_HOVER = 0xFF3286AE, MAIN_LINE = 0xFF5AB4D7;
    static final int ACCENT = 0x4CC2E8, WHITE = 0xE8EEF4, GREY = 0x8FA0B0, DIM = 0x66788A, YELLOW = 0xE8BA50, GREEN = 0x60D08C,
            GOLD = 0xFFD35A;
    static final int SOLID = 0xFF000000, BAR = 0xFF465A6C;

    private Flat() {
    }

    static void box(GuiGraphics graphics, int x0, int y0, int x1, int y1, int colour) {
        graphics.fill(x0 + 1, y0, x1 - 1, y0 + 1, colour);
        graphics.fill(x0, y0 + 1, x1, y1 - 1, colour);
        graphics.fill(x0 + 1, y1 - 1, x1 - 1, y1, colour);
    }

    static void frame(GuiGraphics graphics, int x0, int y0, int x1, int y1, int colour) {
        graphics.fill(x0 + 1, y0, x1 - 1, y0 + 1, colour);
        graphics.fill(x0 + 1, y1 - 1, x1 - 1, y1, colour);
        graphics.fill(x0, y0 + 1, x0 + 1, y1 - 1, colour);
        graphics.fill(x1 - 1, y0 + 1, x1, y1 - 1, colour);
    }

    static void arrow(GuiGraphics graphics, int x, int y, boolean up, int colour) {
        for (int k = 0; k < 3; k++) {
            final int at = up ? y + 2 - k : y + k;
            graphics.fill(x + k, at, x + 5 - k, at + 1, colour);
        }
    }

    private static final String[] BACK = {"..#....", ".##....", "######.", ".##...#", "..#...#", "......#", "..####."};

    private static void icon(GuiGraphics graphics, String[] rows, int x, int y, int colour) {
        for (int j = 0; j < rows.length; j++) {
            for (int i = 0; i < rows[j].length(); i++) {
                if (rows[j].charAt(i) == '#') graphics.fill(x + i, y + j, x + i + 1, y + j + 1, colour);
            }
        }
    }

    static int chip(GuiGraphics graphics, Font font, Component text, int x, int y, int colour) {
        final int w = font.width(text) + 5;
        box(graphics, x, y - 1, x + w, y + 9, 0x28000000 | colour);
        graphics.drawString(font, text, x + 3, y, colour, false);
        return x + w;
    }

    static String fit(Font font, String text, int width) {
        if (width <= 0) return "";
        if (font.width(text) <= width) return text;
        return font.plainSubstrByWidth(text, Math.max(0, width - font.width("..."))).stripTrailing() + "...";
    }

    private static Font font() {
        return Minecraft.getInstance().font;
    }

    abstract static class Widget extends Button {
        Widget(int w, int h, Component message, OnPress press) {
            super(0, 0, w, h, message, press, DEFAULT_NARRATION);
        }

        Widget tall(int h) {
            this.height = h;
            return this;
        }

        Widget at(int x, int y) {
            setX(x);
            setY(y);
            return this;
        }

        abstract void draw(GuiGraphics graphics, Font font, boolean lit);

        //? if >=1.21.11 {
        /*@Override
        protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        *///?} else {
        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        //?}
            draw(graphics, font(), this.active && isHoveredOrFocused());
        }
    }

    static final class Push extends Widget {
        private final boolean main;

        Push(int w, int h, Component message, boolean main, OnPress press) {
            super(w, h, message, press);
            this.main = main;
        }

        @Override
        void draw(GuiGraphics graphics, Font font, boolean lit) {
            final int x0 = getX(), y0 = getY(), x1 = x0 + getWidth(), y1 = y0 + getHeight();
            if (!this.active) {
                box(graphics, x0, y0, x1, y1, 0x601E2935);
            } else {
                box(graphics, x0, y0, x1, y1, main ? (lit ? MAIN_HOVER : MAIN) : (lit ? BOX_HOVER : BOX));
                frame(graphics, x0, y0, x1, y1, main ? MAIN_LINE : lit ? BOX_LINE_HOVER : BOX_LINE);
            }
            final String text = fit(font, getMessage().getString(), getWidth() - 4);
            graphics.drawString(font, text, x0 + (getWidth() - font.width(text) + 1) / 2, y0 + (getHeight() - 8) / 2,
                    this.active ? WHITE : DIM);
        }
    }

    static final class Reset extends Widget {
        Reset(int w, int h, OnPress press) {
            super(w, h, Component.translatable("dynamicwaters.gui.reset"), press);
        }

        @Override
        void draw(GuiGraphics graphics, Font font, boolean lit) {
            final int x0 = getX(), y0 = getY(), x1 = x0 + getWidth(), y1 = y0 + getHeight();
            box(graphics, x0, y0, x1, y1, lit ? BOX_HOVER : BOX);
            frame(graphics, x0, y0, x1, y1, lit ? BOX_LINE_HOVER : BOX_LINE);
            icon(graphics, BACK, x0 + (getWidth() - 7) / 2, y0 + (getHeight() - 7) / 2, SOLID | YELLOW);
        }
    }

    static final class Toggle extends Widget {
        private final Component label;
        private boolean on;

        Toggle(int w, int h, Component label, boolean on, java.util.function.Consumer<Boolean> change) {
            super(w, h, label, b -> ((Toggle) b).flip(change));
            this.label = label;
            this.on = on;
            setMessage(CommonComponents.optionNameValue(label, word()));
        }

        private Component word() {
            return Component.translatable(on ? "dynamicwaters.gui.on" : "dynamicwaters.gui.off");
        }

        private void flip(java.util.function.Consumer<Boolean> change) {
            on = !on;
            setMessage(CommonComponents.optionNameValue(label, word()));
            change.accept(on);
        }

        @Override
        void draw(GuiGraphics graphics, Font font, boolean lit) {
            final int x1 = getX() + getWidth(), x0 = x1 - 24, y0 = getY() + (getHeight() - 12) / 2, y1 = y0 + 12;
            box(graphics, x0, y0, x1, y1, on ? (lit ? MAIN_HOVER : MAIN) : (lit ? 0xFF46535F : 0xFF36424D));
            final int k = on ? x1 - 11 : x0 + 1;
            box(graphics, k, y0 + 1, k + 10, y1 - 1, on ? 0xFFE6F6FD : 0xFF98A5B1);
            final Component word = word();
            graphics.drawString(font, word, x0 - 6 - font.width(word), y0 + 2, on ? ACCENT : GREY);
        }
    }

    static final class Pick extends Widget {
        final List<Component> names;
        private final List<Component> shortNames;
        private final IntConsumer change;
        private final Component label;
        int index;

        Pick(int w, int h, Component label, List<Component> names, List<Component> shortNames, int index, IntConsumer change,
                java.util.function.Consumer<Pick> open) {
            super(w, h, label, b -> open.accept((Pick) b));
            this.label = label;
            this.names = names;
            this.shortNames = shortNames;
            this.index = index;
            this.change = change;
            setMessage(CommonComponents.optionNameValue(label, names.get(index)));
        }

        int widest(Font font) {
            int most = 0;
            for (Component n : shortNames) most = Math.max(most, font.width(n));
            return most + 20;
        }

        void choose(int i) {
            index = i;
            setMessage(CommonComponents.optionNameValue(label, names.get(i)));
            change.accept(i);
        }

        @Override
        void draw(GuiGraphics graphics, Font font, boolean lit) {
            final int x0 = getX(), x1 = x0 + getWidth(), y0 = getY(), y1 = y0 + getHeight();
            box(graphics, x0, y0, x1, y1, lit ? BOX_HOVER : BOX);
            frame(graphics, x0, y0, x1, y1, lit ? BOX_LINE_HOVER : BOX_LINE);
            graphics.drawString(font, fit(font, shortNames.get(index).getString(), getWidth() - 20), x0 + 6,
                    y0 + (getHeight() - 8) / 2, ACCENT);
            arrow(graphics, x1 - 11, y0 + getHeight() / 2 - 1, false, SOLID | GREY);
        }
    }

    static final class Slider extends AbstractSliderButton {
        static final int NUMBER = 36;
        private final double min, max, step, curve;
        private final DoubleFunction<String> text;
        private final DoubleConsumer change;
        private double shown;

        Slider(int w, int h, double min, double max, double step, double curve, double initial, DoubleFunction<String> text,
                DoubleConsumer change) {
            super(0, 0, w, h, Component.empty(), max > min ? Math.pow((initial - min) / (max - min), 1.0 / curve) : 0.0);
            this.min = min;
            this.max = max;
            this.step = step;
            this.curve = curve;
            this.text = text;
            this.change = change;

            this.shown = initial;
            setMessage(Component.literal(text.apply(initial)));
        }

        private double current() {
            final double raw = min + (max - min) * Math.pow(this.value, curve);
            return Math.max(min, Math.min(max, Math.round(raw / step) * step));
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal(text.apply(shown)));
        }

        @Override
        protected void applyValue() {
            final double now = current();
            if (now == shown) return;
            shown = now;
            change.accept(now);
        }

        //? if >=26 {
        /*@Override
        public void extractWidgetRenderState(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        *///?} else {
        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        //?}
            final int x0 = getX() + 4, x1 = getX() + getWidth() - 4, mid = getY() + getHeight() / 2;
            final int knob = x0 + (int) Math.round((x1 - x0) * this.value);
            graphics.fill(x0, mid - 1, x1, mid + 1, 0xFF344250);
            graphics.fill(x0, mid - 1, knob, mid + 1, SOLID | ACCENT);
            box(graphics, knob - 2, mid - 5, knob + 3, mid + 5, isHoveredOrFocused() ? 0xFFFFFFFF : 0xFFD6E6EE);
            final String number = getMessage().getString();
            graphics.drawString(font(), number, getX() + getWidth() + NUMBER - font().width(number), mid - 4, WHITE);
        }
    }
}
