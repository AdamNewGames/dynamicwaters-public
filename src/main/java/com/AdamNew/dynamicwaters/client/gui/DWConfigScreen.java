package com.AdamNew.dynamicwaters.client.gui;

import com.AdamNew.dynamicwaters.Config;
import com.AdamNew.dynamicwaters.TerrainPreset;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
//? if <1.21.11 {
import net.minecraft.client.renderer.CubeMap;
import net.minecraft.client.renderer.PanoramaRenderer;
//?}
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;

public class DWConfigScreen extends DWScreen {
    //? if <1.21.11 {
    private static final CubeMap CUBE_MAP = new CubeMap(
            ResourceLocation.fromNamespaceAndPath("dynamicwaters", "textures/gui/title/background/panorama"));
    private static final PanoramaRenderer PANORAMA = new PanoramaRenderer(CUBE_MAP);
    //?}

    private static final int PANEL_MAX = 760;

    private static final int BAR_H = 26, HEAD_H = 30, FOOT_H = 28, SIDE_HEAD = 14;

    private static final int ROW_H = 29, CONTROL_W = 108, CONTROL_H = 15, RESET_W = 14;

    private static final long REST = 350;

    private static int lastCategory;
    static final Set<String> UNFOLDED = new HashSet<>();

    private final Screen lastScreen;
    final List<DWConfigCategories.Category> categories = DWConfigCategories.all();
    private final List<CategoryButton> sidebar = new ArrayList<>();
    private String query = "";
    EditBox search;
    OptionList list;
    NewsPane news;
    private int newsScroll;

    private int x0, y0, x1, y1, sideX, left, right, controlW;
    private int searchX0, searchX1;
    private int sideScroll, sideHeight;

    AbstractWidget master;
    Flat.Push resetAll;

    private long resetAsked;

    Popup popup;

    private boolean clicking;

    private Row pointed, pointedNow;

    boolean openCard;
    private long pointedSince;
    private Object cardOf;
    private List<FormattedCharSequence> card = List.of();

    private double keepScroll;

    public DWConfigScreen(Screen lastScreen) {
        super(Component.translatable("dynamicwaters.gui.title").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
        this.lastScreen = lastScreen;
        if (lastCategory < 0 || lastCategory >= categories.size()) lastCategory = 0;
    }

    public static DWConfigScreen onPresets(Screen lastScreen) {
        final DWConfigScreen screen = new DWConfigScreen(lastScreen);
        for (int i = 0; i < screen.categories.size(); i++) {
            if (screen.categories.get(i).id().equals(DWConfigCategories.PRESETS)) lastCategory = i;
        }
        return screen;
    }

    private DWConfigCategories.Category category() {
        return categories.get(lastCategory);
    }

    private boolean searching() {
        return !query.isBlank();
    }

    boolean welcome() {
        return !searching() && category().id().equals(DWConfigCategories.WELCOME);
    }

    double scrolled() {
        return list.getScrollAmount();
    }

    @Override
    protected void init() {
        final double scroll = list != null ? scrolled() : keepScroll;
        popup = null;
        master = null;
        final int mx = this.width >= 560 ? 16 : 5, my = this.height >= 300 ? 12 : 4;
        final int w = Math.min(PANEL_MAX, this.width - 2 * mx);
        x0 = (this.width - w) / 2;
        x1 = x0 + w;
        y0 = my;
        y1 = this.height - my;
        final int inner = w >= 520 ? 14 : 8;
        sideX = x0 + Mth.clamp(w * 142 / 608, 112, 156);
        left = sideX + inner;
        right = x1 - inner - 2;
        controlW = Mth.clamp((right - left) / 4, 84, CONTROL_W);

        final Line corner = new Line(x1 - 8, y0 + 6);
        final int scale = DWScreen.screenScale();
        corner.add(sizeButton("+", scale + 1, "dynamicwaters.gui.size.larger", scale < DWScreen.largestScale()));
        corner.add(sizeButton("-", scale - 1, "dynamicwaters.gui.size.smaller", scale > 1));
        searchX1 = corner.x - 4;
        searchX0 = searchX1 - Mth.clamp(w / 4, 90, 150);
        search = new EditBox(this.font, searchX0 + 6, y0 + 10, searchX1 - searchX0 - 12, 10,
                Component.translatable("dynamicwaters.gui.search"));
        search.setBordered(false);
        search.setMaxLength(60);
        search.setHint(Component.translatable("dynamicwaters.gui.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setValue(query);
        search.setResponder(s -> {
            if (!s.equals(query)) {
                query = s;
                show(0.0);
            }
        });
        addRenderableWidget(search);

        sidebar.clear();
        for (int i = 0; i < categories.size(); i++) {
            final CategoryButton b = new CategoryButton(sideX - x0 - 10, i);
            sidebar.add(b);
            addRenderableWidget(b);
        }
        placeSidebar();

        final int listTop = y0 + BAR_H + HEAD_H, listBottom = y1 - FOOT_H;
        list = new OptionList(this.minecraft, right - left + 28, listBottom - listTop, listTop, ROW_H);
        list.placeAt(left);
        addRenderableWidget(list);

        final Line foot = new Line(right + 2, y1 - FOOT_H + 7);
        foot.add(new Flat.Push(Math.min(78, (right - left) / 4), 16, CommonComponents.GUI_DONE, true, b -> onClose()));
        final int resetW = 10 + Math.max(this.font.width(Component.translatable("dynamicwaters.gui.resetAll")),
                this.font.width(Component.translatable("dynamicwaters.gui.resetAll.sure")));
        resetAll = new Flat.Push(Math.min(resetW, (right - left) / 2), 16, Component.translatable("dynamicwaters.gui.resetAll"), false,
                b -> resetCategory());
        resetAll.setTooltip(Tooltip.create(Component.translatable("dynamicwaters.gui.resetAll.tooltip")));
        foot.add(resetAll);

        news = new NewsPane(this.font, sideX + 1, y0 + BAR_H + 1, x1 - sideX - 2, listBottom - y0 - BAR_H - 1, newsScroll);
        show(scroll);
    }

    private final class Line {
        int x;
        final int y;

        Line(int right, int y) {
            this.x = right;
            this.y = y;
        }

        void add(Flat.Widget widget) {
            x -= widget.getWidth();
            addRenderableWidget(widget.at(x, y));
            x -= 4;
        }
    }

    private Flat.Push sizeButton(String sign, int scale, String tip, boolean active) {
        final Flat.Push b = new Flat.Push(15, 15, Component.literal(sign), false, pressed -> {
            ConfigWriter.set(Config.CONFIG_SCREEN_SCALE, scale);

            final Minecraft mc = this.minecraft;
            mc.tell(this::rescale);
        });
        b.setTooltip(Tooltip.create(Component.translatable(tip)));
        b.active = active;
        return b;
    }

    private void placeSidebar() {
        final int top = y0 + BAR_H + 5, bottom = y1 - 5;
        final int headings = DWConfigCategories.Group.values().length - 1;
        final int rowH = Mth.clamp((bottom - top - headings * SIDE_HEAD) / categories.size(), 16, 19);
        sideHeight = categories.size() * rowH + headings * SIDE_HEAD;
        sideScroll = Mth.clamp(sideScroll, 0, Math.max(0, sideHeight - (bottom - top)));
        int y = top - sideScroll;
        DWConfigCategories.Group group = DWConfigCategories.Group.TOP;
        for (CategoryButton b : sidebar) {
            final DWConfigCategories.Group g = categories.get(b.index).group();
            if (g != group) {
                y += SIDE_HEAD;
                group = g;
            }
            b.tall(rowH).at(x0 + 5, y);
            b.visible = y >= top - 1 && y + rowH <= bottom + 1;
            y += rowH;
        }
    }

    void select(int index) {
        lastCategory = index;
        newsScroll = 0;
        news.scrollTo(0);
        if (!query.isEmpty()) {
            query = "";
            search.setValue("");
        }
        show(0.0);
    }

    private void show(double scroll) {
        popup = null;
        resetAsked = 0L;
        pointed = null;
        if (master != null) removeWidget(master);
        master = null;
        final DWConfigCategories.Category c = category();
        if (!searching() && c.master() != null) {
            master = controlFor(c.master());
            if (master instanceof Flat.Pick pick) pick.setWidth(Mth.clamp(pick.widest(this.font), controlW, CONTROL_W));
            master.setX(right - master.getWidth());
            master.setY(y0 + BAR_H + 9);
            addRenderableWidget(master);
        }
        fillList(scroll);
    }

    private void fillList(double scroll) {
        final List<Row> rows = new ArrayList<>();
        final String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            final DWConfigCategories.Category c = category();
            if (c.id().equals(DWConfigCategories.PRESETS)) {
                final TerrainPreset first = TerrainPreset.recommended();
                for (TerrainPreset.Group group : TerrainPreset.Group.values()) {
                    rows.add(new HeadingRow(Component.translatable("dynamicwaters.gui.presets.group." + group.name())));
                    if (first != null && first.group == group) rows.add(new PresetRow(first));
                    for (TerrainPreset p : TerrainPreset.values()) {
                        if (p.group == group && p != first) rows.add(new PresetRow(p));
                    }
                }
            }
            for (DWConfigCategories.Section s : c.sections()) {
                if (s.id() != null) rows.add(new HeadingRow(s.title()));
                for (DWConfigCategories.Option o : s.options()) addRows(rows, o);
            }
            //? neoforge {
            if (c.id().equals("general")) {
                rows.add(new HeadingRow(Component.translatable("dynamicwaters.gui.section.files")));
                rows.add(new EditorRow("dynamicwaters.gui.fullEditor", () -> fullEditor(this)));
            }
            //?}
            if (!c.advanced().isEmpty()) {
                rows.add(new AdvancedRow(c));
                if (UNFOLDED.contains(c.id())) for (DWConfigCategories.Option o : c.advanced()) addRows(rows, o);
            }
        } else {
            final List<Row> mentions = new ArrayList<>();
            for (DWConfigCategories.Category c : categories) {
                final boolean all = has(q, c.title());
                final List<Row> found = new ArrayList<>();
                if (c.id().equals(DWConfigCategories.PRESETS)) {
                    for (TerrainPreset p : TerrainPreset.values()) {
                        if (all || has(q, DWConfigCategories.presetName(p))) found.add(new PresetRow(p));
                        else if (has(q, describe(p))) mentions.add(new PresetRow(p));
                    }
                }
                for (DWConfigCategories.Option o : c.options()) {
                    if (all || has(q, o.label()) || has(q, o.name()) || o.key().toLowerCase(Locale.ROOT).contains(q)) addRows(found, o);
                    else if (has(q, o.brief()) || has(q, description(o))) addRows(mentions, o);
                }
                if (found.isEmpty()) continue;
                rows.add(new HeadingRow(c.title()));
                rows.addAll(found);
            }
            if (!mentions.isEmpty()) {
                rows.add(new HeadingRow(Component.translatable("dynamicwaters.gui.searchMentions")));
                rows.addAll(mentions);
            }
        }
        list.setRows(rows);
        list.setScrollAmount(scroll);
    }

    private static boolean has(String q, Component text) {
        return text.getString().toLowerCase(Locale.ROOT).contains(q);
    }

    private void addRows(List<Row> rows, DWConfigCategories.Option o) {
        final AbstractWidget control = controlFor(o);
        if (control == null) return;
        rows.add(new OptionRow(o, control));

        switch (o.key()) {
            case "riverbankPalettes" -> rows.add(new EditorRow("dynamicwaters.gui.banks",
                    () -> new com.AdamNew.dynamicwaters.client.gui.shore.RiverbankPalettesScreen(this)));
            case "waterPlants" -> rows.add(new EditorRow("dynamicwaters.gui.plants",
                    () -> new com.AdamNew.dynamicwaters.client.gui.shore.WaterPlantSetsScreen(this)));
            case "riverbankPlantDensity" -> rows.add(new EditorRow("dynamicwaters.gui.bankRules",
                    () -> new com.AdamNew.dynamicwaters.client.gui.shore.RiverbankRulesScreen(this)));
            case "waterfallSprayDensity" -> rows.add(new EditorRow("dynamicwaters.gui.sprayRules",
                    () -> com.AdamNew.dynamicwaters.client.gui.shore.RiverbankRulesScreen.spray(this)));
            case "riverWaterColor" -> rows.add(new EditorRow("dynamicwaters.gui.waterColors",
                    () -> new com.AdamNew.dynamicwaters.client.gui.water.WaterColorsScreen(this)));
            case "normalRiverDensity", "mountainRiverDensity", "lakeDensity" -> {
                rows.add(new EditorRow("dynamicwaters.gui.biomeChances",
                        () -> new com.AdamNew.dynamicwaters.client.gui.water.BiomeChancesScreen(this)));
                if (!o.key().equals("lakeDensity")) rows.add(riverBiomes());
            }
            case "mountainRiverBiome", "lakeBiome" -> rows.add(riverBiomes());
            default -> {
            }
        }
    }

    private EditorRow riverBiomes() {
        return new EditorRow("dynamicwaters.gui.riverBiomes",
                () -> new com.AdamNew.dynamicwaters.client.gui.water.RiverBiomesScreen(this));
    }

    //? neoforge {
    private static Screen fullEditor(Screen parent) {
        return net.neoforged.fml.ModList.get().getModContainerById("dynamicwaters").<Screen>map(container ->
                new net.neoforged.neoforge.client.gui.ConfigurationScreen(container, parent,
                        (screen, type, modConfig, title) -> new DWConfigSectionScreen(screen, type, modConfig, title))).orElse(parent);
    }
    //?}

    private static ModConfigSpec.ValueSpec specOf(ModConfigSpec.ConfigValue<?> value) {
        try {
            final Object raw = Config.SPEC.getSpec().get(value.getPath());
            return raw instanceof ModConfigSpec.ValueSpec vs ? vs : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static double[] bounds(ModConfigSpec.ValueSpec spec) {
        if (spec == null) return null;
        //? if fabric && <1.21 {
        /*        try {
            final Object range = spec.getRange();
            if (range == null) return null;
            final java.lang.reflect.Method min = range.getClass().getMethod("getMin");
            final java.lang.reflect.Method max = range.getClass().getMethod("getMax");
            min.setAccessible(true);
            max.setAccessible(true);
            return new double[] {((Number) min.invoke(range)).doubleValue(), ((Number) max.invoke(range)).doubleValue()};
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
        *///?} else {
        final ModConfigSpec.Range<?> range = spec.getRange();
        return range == null ? null
                : new double[] {((Number) range.getMin()).doubleValue(), ((Number) range.getMax()).doubleValue()};
        //?}
    }

    private static boolean changed(ModConfigSpec.ConfigValue<?> value) {
        final ModConfigSpec.ValueSpec spec = specOf(value);
        if (spec == null || spec.getDefault() == null) return false;
        final Object d = spec.getDefault(), c = value.get();
        if (d instanceof Number a && c instanceof Number b) return Math.abs(a.doubleValue() - b.doubleValue()) > 1e-6;
        return !java.util.Objects.equals(d, c);
    }

    private static int changes(List<DWConfigCategories.Option> options) {
        int n = 0;
        for (DWConfigCategories.Option o : options) if (changed(o.value())) n++;
        return n;
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static void setDefault(DWConfigCategories.Option option) {
        final ModConfigSpec.ValueSpec spec = specOf(option.value());
        if (spec == null || spec.getDefault() == null) return;
        ConfigWriter.set((ModConfigSpec.ConfigValue) option.value(), spec.getDefault());
    }

    private void resetCategory() {
        final long now = net.minecraft.Util.getMillis();
        if (now > resetAsked) {
            resetAsked = now + 4000L;
            return;
        }
        for (DWConfigCategories.Option o : category().options()) if (changed(o.value())) setDefault(o);
        show(scrolled());
    }

    private static String defaultText(DWConfigCategories.Option option, Object def) {
        if (def instanceof Boolean b) return net.minecraft.client.resources.language.I18n.get(b ? "dynamicwaters.gui.on" : "dynamicwaters.gui.off");
        if (def instanceof Enum<?> e) {
            return DWConfigCategories.enumStatusShort(e.getDeclaringClass().getSimpleName(), e).getString();
        }
        if (def instanceof Number n) return number(option, n.doubleValue());
        return String.valueOf(def);
    }

    private static String number(DWConfigCategories.Option option, double v) {
        switch (option.unit()) {
            case "x": {
                final String two = String.format("%.2f", v);
                return (two.endsWith("0") ? two.substring(0, two.length() - 1) : two) + "×";
            }
            case "%":
                return Math.round(v) + "%";
            case "+%":
                return "+" + Math.round(v * 100.0) + "%";
            case "y":
                return "Y " + Math.round(v);
            default:
                return String.valueOf(Math.round(v));
        }
    }

    private static Component description(DWConfigCategories.Option option) {
        final String tipKey = "dynamicwaters.configuration." + option.key() + ".tooltip";
        if (net.minecraft.locale.Language.getInstance().has(tipKey)) return Component.translatable(tipKey);
        final ModConfigSpec.ValueSpec spec = specOf(option.value());
        if (spec != null && spec.getComment() != null && !spec.getComment().isBlank()) return Component.literal(spec.getComment());
        return Component.empty();
    }

    private static Component describe(Object s) {
        final MutableComponent out = Component.empty();
        if (s instanceof DWConfigCategories.Option o) {
            out.append(o.label().copy().withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
            out.append("\n").append(description(o).copy().withStyle(ChatFormatting.WHITE));
            final ModConfigSpec.ValueSpec spec = specOf(o.value());
            if (spec != null && spec.getDefault() != null) {
                out.append("\n").append(Component.translatable("dynamicwaters.gui.defaultValue", defaultText(o, spec.getDefault()))
                        .withStyle(ChatFormatting.GRAY));
            }
        } else if (s instanceof TerrainPreset p) {
            out.append(DWConfigCategories.presetName(p).copy().withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
            out.append("\n").append(Component.translatable("dynamicwaters.gui.presets." + p.name() + ".desc").withStyle(ChatFormatting.WHITE));
            out.append("\n").append(DWConfigCategories.presetChanges(p));
            if (p.slower()) out.append("\n").append(Component.translatable("dynamicwaters.gui.presets.slower").withStyle(ChatFormatting.GOLD));
            out.append("\n").append(Component.translatable(p.group == TerrainPreset.Group.TERRAIN ? "dynamicwaters.gui.presets.newWorlds"
                    : "dynamicwaters.gui.worldgenNote").withStyle(ChatFormatting.YELLOW));
        } else if (s instanceof String prefix) {
            out.append(Component.translatable(prefix + ".label").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
            out.append("\n").append(Component.translatable(prefix + ".button.tooltip").withStyle(ChatFormatting.WHITE));
        }
        return out;
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private AbstractWidget controlFor(DWConfigCategories.Option option) {
        final ModConfigSpec.ConfigValue<?> value = option.value();
        if (value instanceof ModConfigSpec.BooleanValue bool) {
            return new Flat.Toggle(controlW, CONTROL_H, option.name(), bool.get(), v -> ConfigWriter.set(bool, v));
        }
        if (value instanceof ModConfigSpec.EnumValue<?> en) return enumControl((ModConfigSpec.EnumValue) en, option);
        if (value instanceof ModConfigSpec.IntValue iv) {
            return slider(option, iv.get(), 1.0, v -> ConfigWriter.set(iv, (int) Math.round(v)));
        }
        if (value instanceof ModConfigSpec.DoubleValue dv) {
            return slider(option, dv.get(), 0.05, v -> ConfigWriter.set(dv, Math.round(v * 1000.0) / 1000.0));
        }
        return null;
    }

    private AbstractWidget slider(DWConfigCategories.Option option, double value, double step, java.util.function.DoubleConsumer change) {
        final double[] range = bounds(specOf(option.value()));
        final double min = range != null ? range[0] : 0.0, max = range != null ? range[1] : Math.max(1.0, value * 4.0);
        double by = step, curve = 1.0;
        if (max - min > 1000.0) {
            by = 5.0;
            curve = 2.5;
        } else if (step < 1.0 && max - min > 3.0) {
            by = 0.1;
            curve = 2.0;
        }
        return new Flat.Slider(controlW - Flat.Slider.NUMBER, CONTROL_H, min, max, by, curve, value, v -> number(option, v), change);
    }

    private <E extends Enum<E>> AbstractWidget enumControl(ModConfigSpec.EnumValue<E> ev, DWConfigCategories.Option option) {
        final Class<E> type = ev.get().getDeclaringClass();
        final E[] values = type.getEnumConstants();
        final List<Component> names = new ArrayList<>(), shortNames = new ArrayList<>();
        for (E v : values) {
            names.add(DWConfigCategories.enumStatus(type.getSimpleName(), v));
            shortNames.add(DWConfigCategories.enumStatusShort(type.getSimpleName(), v));
        }
        return new Flat.Pick(controlW, CONTROL_H, option.name(), names, shortNames, ev.get().ordinal(), i -> ConfigWriter.set(ev, values[i]), pick -> {
            if (clicking) popup = new Popup(pick);
            else pick.choose((pick.index + 1) % pick.names.size());
        });
    }

    final class Popup {
        private static final int ITEM = 13;
        private final Flat.Pick of;
        final int x, y, w, h;

        Popup(Flat.Pick of) {
            this.of = of;
            int widest = of.getWidth();
            for (Component n : of.names) widest = Math.max(widest, DWConfigScreen.this.font.width(n) + 18);
            w = widest;
            h = of.names.size() * ITEM + 4;
            x = Math.max(2, of.getX() + of.getWidth() - w);
            final int under = of.getY() + of.getHeight() + 1;
            y = under + h <= DWConfigScreen.this.height - 2 ? under : Math.max(2, of.getY() - h - 1);
        }

        int at(double mouseX, double mouseY) {
            if (mouseX < x || mouseX >= x + w || mouseY < y + 2) return -1;
            final int i = (int) (mouseY - y - 2) / ITEM;
            return i < of.names.size() ? i : -1;
        }

        void draw(GuiGraphics graphics, int mouseX, int mouseY) {
            final Font font = DWConfigScreen.this.font;
            Flat.box(graphics, x, y, x + w, y + h, 0xFF16202A);
            Flat.frame(graphics, x, y, x + w, y + h, Flat.BOX_LINE_HOVER);
            final int over = at(mouseX, mouseY);
            for (int i = 0; i < of.names.size(); i++) {
                final int top = y + 2 + i * ITEM;
                if (i == over) graphics.fill(x + 2, top, x + w - 2, top + ITEM, 0xFF2A5C78);
                if (i == of.index) graphics.fill(x + 2, top + 1, x + 4, top + ITEM - 1, Flat.SOLID | Flat.ACCENT);
                graphics.drawString(font, of.names.get(i).getString(), x + 8, top + 3, i == of.index ? Flat.ACCENT : Flat.WHITE);
            }
        }
    }

    public static void tintWater(GuiGraphics graphics, int width, int height) {
        graphics.fillGradient(0, 0, width, height, 0x66003366, 0xAA001133);
    }

    static void panorama(GuiGraphics graphics, int width, int height, float fade, float partialTick) {
        //? if >=1.21.11 {
        /*DWPanorama.extract(graphics, width, height);
        *///?} else if >=1.20.5 {
        PANORAMA.render(graphics, width, height, fade, partialTick);
        //?} else {
        /*PANORAMA.render(partialTick, fade);
        *///?}
    }

    public static void backdrop(GuiGraphics graphics, int width, int height, float partialTick) {
        panorama(graphics, width, height, 1.0F, partialTick);
        graphics.fill(0, 0, width, height, 0xB0060A10);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (this.minecraft.level == null) panorama(graphics, this.width, this.height, 1.0F, partialTick);
        else super.renderBackground(graphics, mouseX, mouseY, partialTick);
        tintWater(graphics, this.width, this.height);

        Flat.box(graphics, x0, y0, x1, y1, Flat.PANEL);
        Flat.frame(graphics, x0, y0, x1, y1, Flat.LINE);
        final int top = y0 + BAR_H;
        graphics.fill(x0 + 1, top, sideX, y1 - 1, Flat.SIDE);
        graphics.fill(x0 + 1, top, x1 - 1, top + 1, Flat.LINE);
        graphics.fill(sideX, top + 1, sideX + 1, y1 - 1, Flat.LINE);
        graphics.fill(sideX + 1, y1 - FOOT_H, x1 - 1, y1 - FOOT_H + 1, Flat.LINE);
        Flat.box(graphics, searchX0, y0 + 6, searchX1, y0 + 21, 0xFF06090D);
        Flat.frame(graphics, searchX0, y0 + 6, searchX1, y0 + 21, search.isFocused() ? Flat.BOX_LINE_HOVER : Flat.LINE);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        final boolean welcome = welcome();

        //? if >=1.20.5 {
        list.visible = !welcome;
        //?}
        final int changes = searching() ? 0 : changes(category().options());
        resetAll.visible = changes > 0;
        resetAll.setMessage(Component.translatable(net.minecraft.Util.getMillis() < resetAsked ? "dynamicwaters.gui.resetAll.sure"
                : "dynamicwaters.gui.resetAll"));
        pointedNow = null;

        final Popup open = popup;
        super.render(graphics, open != null ? -1 : mouseX, open != null ? -1 : mouseY, partialTick);

        final Font font = this.font;
        SafeItemIcon.render(graphics, net.minecraft.world.item.Items.HEART_OF_THE_SEA, x0 + 8, y0 + 5, null);
        graphics.drawString(font, this.title, x0 + 29, y0 + 9, 0xFFFFFF);
        final String version = com.AdamNew.dynamicwaters.platform.Platform.modVersion("dynamicwaters");
        final int versionX = x0 + 29 + font.width(this.title) + 6;
        if (versionX + font.width(version) < searchX0 - 4) graphics.drawString(font, version, versionX, y0 + 9, Flat.DIM);
        drawSidebar(graphics);

        if (welcome) {
            news.render(graphics);
        } else {
            drawHead(graphics);
            if (list.rowCount() == 0) {
                graphics.drawCenteredString(font, Component.translatable("dynamicwaters.gui.noResults"), (left + right) / 2,
                        y0 + BAR_H + HEAD_H + 14, Flat.GREY);
            }
            if (changes > 0) {
                final String text = Component.translatable("dynamicwaters.gui.changes", changes).getString();
                graphics.drawString(font, Flat.fit(font, text, resetAll.getX() - 8 - left), left, y1 - FOOT_H + 11, Flat.YELLOW);
            }
        }
        if (open != null) {
            Gfx.above(graphics, () -> open.draw(graphics, mouseX, mouseY));
            return;
        }
        if (pointedNow != pointed) {
            pointed = pointedNow;
            pointedSince = net.minecraft.Util.getMillis();
        }
        final Row row = pointed;
        if (row != null && (net.minecraft.Util.getMillis() - pointedSince >= REST || openCard)) {
            Gfx.above(graphics, () -> drawCard(graphics, row));
        }
    }

    private void drawSidebar(GuiGraphics graphics) {
        final int top = y0 + BAR_H + 5, bottom = y1 - 5;
        DWConfigCategories.Group group = DWConfigCategories.Group.TOP;
        for (CategoryButton b : sidebar) {
            final DWConfigCategories.Group g = categories.get(b.index).group();
            if (g == group) continue;
            group = g;
            final int y = b.getY() - 10;
            if (y >= top && y + 8 <= bottom) {
                graphics.drawString(this.font, Component.translatable("dynamicwaters.gui.group." + g.name()), x0 + 11, y, Flat.DIM);
            }
        }
        final int view = bottom - top;
        if (sideHeight > view) {
            final int bar = view * view / sideHeight;
            final int y = top + (view - bar) * sideScroll / (sideHeight - view);
            graphics.fill(sideX - 3, y, sideX - 1, y + bar, Flat.BAR);
        }
    }

    private void drawHead(GuiGraphics graphics) {
        final Font font = this.font;
        final int y = y0 + BAR_H + 9;
        if (searching()) {
            graphics.drawString(font, Component.translatable("dynamicwaters.gui.searchResults", list.found())
                    .withStyle(ChatFormatting.BOLD), left, y + 3, Flat.WHITE);
            return;
        }
        final DWConfigCategories.Category c = category();
        SafeItemIcon.render(graphics, c.icon(), left, y - 1, null);
        final int x = left + 22, room = (master != null ? master.getX() - 8 : right) - x;
        graphics.drawString(font, c.title().copy().withStyle(ChatFormatting.BOLD), x, y - 2, Flat.WHITE);
        graphics.drawString(font, Flat.fit(font, c.description().getString(), room), x, y + 9, Flat.GREY);
    }

    private void drawCard(GuiGraphics graphics, Row row) {
        final Object subject = row.subject();
        if (subject == null) return;
        final int w = Math.min(right - left - 20, 380);
        if (subject != cardOf) {
            cardOf = subject;
            card = this.font.split(describe(subject), w - 16);
        }
        final int h = card.size() * 10 + 12;
        final int under = row.lowest + 2, over = row.highest - 2 - h;
        final int y = under + h <= this.height - 2 ? under : over >= 2 ? over : Math.max(2, this.height - 2 - h);
        final int x = left + 8;
        Flat.box(graphics, x, y, x + w, y + h, 0xFA101A24);
        Flat.frame(graphics, x, y, x + w, y + h, 0xFF3F6A82);
        for (int i = 0; i < card.size(); i++) {
            graphics.drawString(this.font, card.get(i), x + 8, y + 7 + i * 10, 0xFFFFFF);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (popup != null) {
            final Popup was = popup;
            popup = null;
            final int i = was.at(mouseX, mouseY);
            if (i >= 0) {
                was.of.playDownSound(this.minecraft.getSoundManager());
                if (i != was.of.index) was.of.choose(i);
            }
            return true;
        }

        if (mouseX >= searchX0 && mouseX < searchX1 && mouseY >= y0 + 6 && mouseY < y0 + 21 && !search.isMouseOver(mouseX, mouseY)) {
            setFocused(search);
            return true;
        }
        clicking = true;
        try {
            return super.mouseClicked(mouseX, mouseY, button);
        } finally {
            clicking = false;
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        popup = null;
        if (welcome() && news.over(mouseX, mouseY)) {
            news.wheel(scrollY);
            newsScroll = news.scroll();
            return true;
        }
        if (mouseX < sideX && mouseY > y0 + BAR_H) {
            sideScroll -= (int) Math.signum(scrollY) * 16;
            placeSidebar();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        if (popup == null) return true;
        popup = null;
        return false;
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(this.lastScreen);
    }

    private final class CategoryButton extends Flat.Widget {
        private final int index;

        CategoryButton(int w, int index) {
            super(w, 18, categories.get(index).title(), btn -> select(index));
            this.index = index;
        }

        @Override
        void draw(GuiGraphics graphics, Font font, boolean lit) {
            final DWConfigCategories.Category c = categories.get(index);
            final boolean chosen = !searching() && index == lastCategory;
            final int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            if (chosen) {
                Flat.box(graphics, x, y, x + w, y + h, 0xFF1E4A62);
                graphics.fill(x, y + 1, x + 2, y + h - 1, Flat.SOLID | Flat.ACCENT);
            } else if (lit) {
                Flat.box(graphics, x, y, x + w, y + h, Flat.ROW_HOVER);
            }
            SafeItemIcon.render(graphics, c.icon(), x + 6, y + (h - 16) / 2, null);
            final int colour = !c.enabled().getAsBoolean() ? Flat.DIM : chosen ? 0xFFFFFF : 0xC8D2DC;
            graphics.drawString(font, Flat.fit(font, c.title().getString(), w - 29), x + 27, y + (h - 8) / 2, colour);
        }
    }

    final class OptionList extends ContainerObjectSelectionList<Row> {
        OptionList(Minecraft mc, int width, int height, int y, int rowH) {
            //? if >=1.20.5 {
            super(mc, width, height, y, rowH);
            //?} else {
            /*super(mc, width, y + height, y, y + height, rowH);
            setRenderBackground(false);
            setRenderTopAndBottom(false);
            *///?}
        }

        void placeAt(int x) {
            //? if >=1.21.11 {
            /*setX(x - 14);
            *///?} else if >=1.20.5 {
            setX(x - 16);
            //?} else {
            /*setLeftPos(x - 16);
            *///?}
        }

        @Override
        public int getRowWidth() {
            //? if >=1.21.11 {
            /*return this.width - 24;
            *///?} else {
            return this.width - 28;
            //?}
        }

        void setRows(List<Row> rows) {
            replaceEntries(rows);
        }

        int rowCount() {
            return children().size();
        }

        int found() {
            int n = 0;
            for (Row r : children()) if (!(r instanceof HeadingRow)) n++;
            return n;
        }

        @Override
        protected int getScrollbarPosition() {
            return DWConfigScreen.this.right + 4;
        }

        //? if >=1.20.5 {
        private void bar(GuiGraphics graphics, int content, int most) {
            if (most <= 0) return;
            final int h = getHeight(), bar = Mth.clamp(h * h / content, 24, h);
            final int y = getY() + (int) ((h - bar) * this.getScrollAmount() / most);
            graphics.fill(DWConfigScreen.this.right + 6, y, DWConfigScreen.this.right + 8, y + bar, Flat.BAR);
        }
        //?}

        //? if >=1.21.11 {
        /*@Override
        protected void renderListBackground(GuiGraphics graphics) {
        }

        @Override
        protected void renderListSeparators(GuiGraphics graphics) {
        }

        @Override
        protected void renderScrollbar(GuiGraphics graphics, int mouseX, int mouseY) {
            bar(graphics, contentHeight(), maxScrollAmount());
        }
        *///?} else if >=1.20.5 {
        @Override
        protected void renderListBackground(GuiGraphics graphics) {
        }

        @Override
        protected void renderListSeparators(GuiGraphics graphics) {
        }

        @Override
        protected boolean scrollbarVisible() {
            return false;
        }

        @Override
        protected void renderDecorations(GuiGraphics graphics, int mouseX, int mouseY) {
            bar(graphics, getMaxPosition(), getMaxScroll());
        }
        //?}
    }

    abstract class Row extends ContainerObjectSelectionList.Entry<Row> {
        protected final List<AbstractWidget> widgets = new ArrayList<>();

        int highest, lowest;

        Object subject() {
            return null;
        }

        final void back(GuiGraphics graphics, int top, int left, int width, int height, boolean hovering, int edge) {
            highest = top - 1;
            lowest = top + height + 1;
            Flat.box(graphics, left - 2, highest, left + width + 2, lowest, hovering ? Flat.ROW_HOVER : Flat.ROW);
            if (edge != 0) graphics.fill(left - 2, highest + 1, left, lowest - 1, Flat.SOLID | edge);
        }

        final void words(GuiGraphics graphics, int x, int end, String name, int colour, String brief, Component chip, int chipColour) {
            final Font font = DWConfigScreen.this.font;

            final boolean room = chip != null && font.width(name) + font.width(chip) + 12 <= end - x;
            final String shown = Flat.fit(font, name, end - x);
            final int y = brief.isEmpty() ? (highest + lowest - 8) / 2 : highest + 5;
            graphics.drawString(font, shown, x, y, colour);
            if (room) Flat.chip(graphics, font, chip, x + font.width(shown) + 6, y, chipColour);
            if (!brief.isEmpty()) graphics.drawString(font, Flat.fit(font, brief, end - x), x, y + 11, Flat.GREY);
        }

        final void point(boolean hovering, int mouseX, int end) {
            if (hovering && mouseX < end) pointedNow = this;
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return widgets;
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return widgets;
        }

        //? if >=1.21.11 {
        /*        @Override
        public final void extractContent(GuiGraphics graphics, int mouseX, int mouseY, boolean hovering, float partialTick) {
            render(graphics, 0, getContentY(), getContentX(), getContentWidth(), getContentHeight(), mouseX, mouseY,
                    hovering, partialTick);
        }

        public abstract void render(GuiGraphics graphics, int index, int top, int left, int width, int height, int mouseX,
                int mouseY, boolean hovering, float partialTick);
        *///?}
    }

    private final class OptionRow extends Row {
        private final DWConfigCategories.Option option;
        private final AbstractWidget control;
        private final Flat.Reset reset;

        OptionRow(DWConfigCategories.Option option, AbstractWidget control) {
            this.option = option;
            this.control = control;
            this.reset = new Flat.Reset(RESET_W, CONTROL_H, b -> {
                setDefault(option);
                show(scrolled());
            });
            reset.setTooltip(Tooltip.create(Component.translatable("dynamicwaters.gui.reset")));
            widgets.add(control);
            widgets.add(reset);
        }

        @Override
        Object subject() {
            return option;
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height, int mouseX, int mouseY,
                boolean hovering, float partialTick) {
            final boolean changed = changed(option.value());
            back(graphics, top, left, width, height, hovering, changed ? Flat.YELLOW : 0);
            final int cy = top + (height - CONTROL_H) / 2;
            final int cx = left + width - RESET_W - 6 - controlW;
            control.setX(cx);
            control.setY(cy);
            control.render(graphics, mouseX, mouseY, partialTick);
            reset.visible = changed;
            reset.setX(left + width - RESET_W - 1);
            reset.setY(cy);
            reset.render(graphics, mouseX, mouseY, partialTick);
            if (openCard && pointedNow == null) pointedNow = this;
            point(hovering, mouseX, cx - 4);
            final boolean live = option.live().getAsBoolean() && (searching() || category().enabled().getAsBoolean());
            final Component chip = option.when() == DWConfigCategories.When.NOW ? null
                    : Component.translatable("dynamicwaters.gui.when." + option.when().name());
            words(graphics, left + 6, cx - 6, (searching() ? option.label() : option.name()).getString(), live ? Flat.WHITE : Flat.DIM, option.brief().getString(), chip,
                    option.when() == DWConfigCategories.When.WORLD ? Flat.YELLOW : Flat.GREEN);
        }
    }

    private final class HeadingRow extends Row {
        private final Component text;

        HeadingRow(Component text) {
            this.text = text.copy().withStyle(ChatFormatting.BOLD);
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height, int mouseX, int mouseY,
                boolean hovering, float partialTick) {
            final Font font = DWConfigScreen.this.font;
            final int y = top + height - 10;
            graphics.drawString(font, text, left + 2, y, Flat.ACCENT);
            graphics.fill(left + 2 + font.width(text) + 6, y + 4, left + width, y + 5, Flat.LINE);
        }
    }

    private final class AdvancedRow extends Row {
        private static final int BAR = 21;
        private final AbstractWidget open;

        AdvancedRow(DWConfigCategories.Category of) {
            final boolean unfolded = UNFOLDED.contains(of.id());
            this.open = new Flat.Widget(10, BAR, Component.translatable("dynamicwaters.gui.advanced"), b -> {
                if (!UNFOLDED.remove(of.id())) UNFOLDED.add(of.id());
                fillList(scrolled());
            }) {
                @Override
                void draw(GuiGraphics graphics, Font font, boolean lit) {
                    final int bx0 = getX(), by0 = getY(), bx1 = bx0 + getWidth(), by1 = by0 + getHeight(), y = by0 + (getHeight() - 8) / 2;
                    Flat.box(graphics, bx0, by0, bx1, by1, lit ? Flat.ROW_HOVER : Flat.ROW);
                    Flat.frame(graphics, bx0, by0, bx1, by1, lit ? Flat.BOX_LINE_HOVER : Flat.LINE);
                    Flat.arrow(graphics, bx0 + 8, y + 3, unfolded, Flat.SOLID | Flat.ACCENT);
                    graphics.drawString(font, getMessage(), bx0 + 20, y, Flat.ACCENT);
                    final int changes = changes(of.advanced());
                    final Component note = changes > 0 ? Component.translatable("dynamicwaters.gui.changes", changes)
                            : Component.literal(String.valueOf(of.advanced().size()));
                    graphics.drawString(font, note, bx1 - 8 - font.width(note), y, changes > 0 ? Flat.YELLOW : Flat.DIM);
                }
            };
            widgets.add(open);
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height, int mouseX, int mouseY,
                boolean hovering, float partialTick) {
            open.setX(left - 2);
            open.setY(top + height + 1 - BAR);
            open.setWidth(width + 4);
            open.render(graphics, mouseX, mouseY, partialTick);
        }
    }

    private final class PresetRow extends Row {
        private static final int BUTTON_W = 74;
        private final TerrainPreset preset;
        private final boolean recommended, applied;
        private final Flat.Push use;

        PresetRow(TerrainPreset preset) {
            this.preset = preset;
            this.recommended = preset == TerrainPreset.recommended();
            this.applied = preset.applied();
            this.use = new Flat.Push(BUTTON_W, CONTROL_H,
                    Component.translatable(applied ? "dynamicwaters.gui.presets.inUse" : "dynamicwaters.gui.presets.use"), recommended, b -> {
                        ConfigWriter.apply(preset);

                        cardOf = null;
                        show(scrolled());
                    });
            use.active = !applied;
            widgets.add(use);
        }

        @Override
        Object subject() {
            return preset;
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height, int mouseX, int mouseY,
                boolean hovering, float partialTick) {
            back(graphics, top, left, width, height, hovering, applied ? Flat.GREEN : 0);
            final int cx = left + width - BUTTON_W - 6;
            use.setX(cx);
            use.setY(top + (height - CONTROL_H) / 2);
            use.render(graphics, mouseX, mouseY, partialTick);
            point(hovering, mouseX, cx - 4);
            words(graphics, left + 6, cx - 6, DWConfigCategories.presetName(preset).getString(), applied ? Flat.GREEN : Flat.WHITE,
                    Component.translatable("dynamicwaters.gui.presets." + preset.name() + ".short").getString(),
                    recommended ? Component.translatable("dynamicwaters.gui.presets.installed") : null, Flat.GOLD);
        }
    }

    private final class EditorRow extends Row {
        private final String prefix;
        private final Flat.Push open;

        EditorRow(String prefix, Supplier<Screen> editor) {
            this.prefix = prefix;
            this.open = new Flat.Push(controlW, CONTROL_H, Component.translatable(prefix + ".button"), false, b -> {
                keepScroll = scrolled();
                DWConfigScreen.this.minecraft.setScreen(editor.get());
            });
            widgets.add(open);
        }

        @Override
        Object subject() {
            return prefix;
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height, int mouseX, int mouseY,
                boolean hovering, float partialTick) {
            back(graphics, top, left, width, height, hovering, 0);
            final int cx = left + width - RESET_W - 6 - controlW;
            open.setX(cx);
            open.setY(top + (height - CONTROL_H) / 2);
            open.render(graphics, mouseX, mouseY, partialTick);
            point(hovering, mouseX, cx - 4);
            words(graphics, left + 6, cx - 6, Component.translatable(prefix + ".label").getString(), Flat.ACCENT,
                    Component.translatable(prefix + ".short").getString(), null, 0);
        }
    }
}
