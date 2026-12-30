package com.AdamNew.dynamicwaters.client.gui;

import com.AdamNew.dynamicwaters.Config;
import com.AdamNew.dynamicwaters.TerrainPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

public final class ConfigLab {
    static final String FOLDER = System.getProperty("dynamicwaters.labConfigShot");

    private static final int EVERY = 16;

    private static boolean opened;
    private static long since;
    private static int ticks, shots, failed;
    private static List<Runnable> steps;

    private static boolean paging = true;
    private static DWConfigScreen screen;

    private ConfigLab() {
    }

    public static void open(Screen from) {
        if (FOLDER == null || opened || RiverQuestionScreen.toAsk() || TerrainPreset.toAsk(TerrainPreset.recommended())) return;
        final boolean ready = SafeItemIcon.ready(net.minecraft.world.item.Items.MAP);
        if (since == 0L) {
            since = System.currentTimeMillis();
            say("config ui: items ready at the title screen: " + ready);
        }
        if (System.currentTimeMillis() - since < 4000L) return;
        say("config ui: items ready as the config opens: " + ready);
        opened = true;
        Minecraft.getInstance().execute(() -> Minecraft.getInstance().setScreen(new DWConfigScreen(from)));
    }

    static void shot(String name) {
        com.AdamNew.dynamicwaters.client.LabViewShot.shoot(java.nio.file.Path.of(FOLDER, name + ".png"), "config shot " + name);
    }

    static void tick(DWScreen on) {
        final Minecraft mc = Minecraft.getInstance();
        if (FOLDER == null || !on.ownScale() || mc.getOverlay() != null || ++ticks % EVERY != 0) return;
        if (on instanceof DWConfigScreen s) screen = s;
        if (screen == null) return;
        if (steps == null) plan();
        shot(String.format("config_%02d", shots++));
        if (on == screen && paging) {
            if (screen.welcome() && screen.news.page()) return;
            final double was = screen.scrolled();
            screen.list.setScrollAmount(was + 180.0);
            if (screen.scrolled() != was) return;
        }
        if (steps.isEmpty()) {
            say("config ui: done, " + (failed == 0 ? "all ok" : failed + " FAILED"));
            mc.stop();
            return;
        }
        try {
            steps.remove(0).run();
        } catch (Throwable t) {
            failed++;
            com.mojang.logging.LogUtils.getLogger().error("[lab] config ui: FAILED", t);
        }
    }

    private static void say(String what) {
        com.mojang.logging.LogUtils.getLogger().info("[lab] {}", what);
    }

    private static void check(String what, boolean ok) {
        if (!ok) failed++;
        say("config ui: " + what + (ok ? " ok" : " FAILED"));
    }

    private static int category(String id) {
        for (int i = 0; i < screen.categories.size(); i++) if (screen.categories.get(i).id().equals(id)) return i;
        throw new IllegalStateException(id);
    }

    private static AbstractWidget widget(int row, int n) {
        return screen.list.children().get(row).widgets.get(n);
    }

    private static void click(double x, double y) {
        screen.mouseClicked(x, y, 0);
        screen.setDragging(false);
    }

    private static void click(AbstractWidget w) {
        click(w.getX() + w.getWidth() - 6, w.getY() + w.getHeight() / 2.0);
    }

    private static void plan() {
        steps = new ArrayList<>();
        final Minecraft mc = Minecraft.getInstance();
        for (DWConfigCategories.Category c : screen.categories) DWConfigScreen.UNFOLDED.add(c.id());
        for (int i = 1; i < screen.categories.size(); i++) {
            final int at = i;
            steps.add(() -> screen.select(at));
        }
        steps.add(() -> {
            paging = false;
            screen.select(category("lowlandRivers"));
            screen.openCard = true;
        });
        steps.add(() -> {
            screen.openCard = false;
            click(screen.master);
            check("a list of values opens", screen.popup != null);
        });
        steps.add(() -> screen.search.setValue(Component.translatable("dynamicwaters.gui.category.waterfalls").getString().substring(0, 5)));
        steps.add(() -> {
            screen.select(category("lakes"));
            check("a category ends the search", screen.search.getValue().isEmpty());
        });

        steps.add(() -> {
            final boolean was = Config.ENABLE_MOUNTAIN_LAKES.get();
            click(widget(1, 0));
            check("a switch", Config.ENABLE_MOUNTAIN_LAKES.get() != was);
            click(widget(2, 0));
            check("a list opens in a row", screen.popup != null);
            click(screen.popup.x + 10, screen.popup.y + 4);
            check("a value picked", screen.popup == null && Config.LAKE_DENSITY.get() == Config.DensityLevel.VERY_LOW);
        });
        steps.add(() -> {
            click(widget(1, 1));
            check("a switch set back", Config.ENABLE_MOUNTAIN_LAKES.get());
        });
        steps.add(() -> {
            click(widget(2, 0));
            final boolean open = screen.popup != null;
            check("escape shuts the list first", open && !screen.shouldCloseOnEsc() && screen.popup == null && screen.shouldCloseOnEsc());
            click(screen.resetAll);
            check("setting back asks first", Config.LAKE_DENSITY.get() == Config.DensityLevel.VERY_LOW);
        });
        steps.add(() -> {
            click(screen.resetAll);
            check("the category set back", Config.LAKE_DENSITY.get() == Config.DensityLevel.HIGH);
            final int rows = screen.list.children().size();
            screen.list.setScrollAmount(1e6);
            steps.add(0, () -> {
                click(widget(rows - 3, 0));
                check("advanced folds away", screen.list.children().size() == rows - 2);
                screen.select(category("lowlandRivers"));
            });
        });

        steps.add(() -> screen.list.setScrollAmount(58.0));
        steps.add(() -> {
            final AbstractWidget width = widget(5, 0);
            click(width.getX() + width.getWidth() - 5, width.getY() + 7);
        });
        steps.add(() -> { });
        steps.add(() -> {
            check("a slider to its end: " + Config.LOWLAND_RIVER_WIDTH.get(), Config.LOWLAND_RIVER_WIDTH.get() >= 1.9);
            final AbstractWidget width = widget(5, 0);
            click(width.getX() + 4 + (width.getWidth() - 8) * 2 / 3.0, width.getY() + 7);
        });
        steps.add(() -> { });
        steps.add(() -> {
            final double at = Config.LOWLAND_RIVER_WIDTH.get();
            check("a slider two thirds of the way: " + at, Math.abs(at - 1.5) < 0.051);
            ConfigWriter.set(Config.LOWLAND_RIVER_WIDTH, 1.0);
            final AbstractWidget width = widget(5, 0);
            final double was = screen.scrolled();
            screen.mouseScrolled(width.getX(), width.getY(), 0.0, -1.0);
            check("the wheel scrolls the list", screen.scrolled() > was);
        });
        for (String[] e : new String[][] {{"lowlandRivers", "1"}, {"lowlandRivers", "2"}, {"waterfalls", "11"}, {"shores", "2"}, {"plants", "2"}, {"plants", "6"},
                {"visuals", "3"}}) {
            steps.add(() -> {
                screen.select(category(e[0]));
                screen.list.setScrollAmount(0.0);
            });
            steps.add(() -> {
                final int row = Integer.parseInt(e[1]);

                screen.list.setScrollAmount(Math.max(0, row - 4) * 29.0);
                steps.add(0, () -> {
                    click(widget(row, 0));
                    check("the editor of " + e[0] + " " + e[1], mc.screen != screen);
                    steps.add(0, () -> {
                        mc.screen.onClose();
                        check("back from it at the screen's scale", mc.screen == screen
                                && (int) mc.getWindow().getGuiScale() == DWScreen.screenScale());
                    });
                });
            });
        }

        steps.add(() -> {
            Config.RIVER_BIOMES.set(List.of("minecraft:plains minecraft:meadow -> mymod:plains_river", "#minecraft:is_savanna -> mymod:savanna_river", "bad"));
            Config.BIOME_WATER_CHANCE.set(List.of("minecraft:desert -> lowland 0.2, mountain 0.2, lakes 0"));
            mc.setScreen(new com.AdamNew.dynamicwaters.client.gui.water.RiverBiomesScreen(screen));
        });
        steps.add(() -> shot("river-biomes"));
        steps.add(() -> {
            final DWScreen rules = (DWScreen) mc.screen;
            for (int i = 0; i < 2; i++) rules.mouseClicked(rules.width / 2.0, 45.0, 0);
            check("two clicks edit a rule", !(mc.screen instanceof com.AdamNew.dynamicwaters.client.gui.water.RiverBiomesScreen));
        });
        steps.add(() -> shot("river-biome-edit"));
        steps.add(() -> mc.setScreen(new com.AdamNew.dynamicwaters.client.gui.water.BiomeChancesScreen(screen)));
        steps.add(() -> shot("biome-chances"));
        steps.add(() -> {
            Config.RIVER_BIOMES.set(List.of());
            Config.BIOME_WATER_CHANCE.set(List.of());
            mc.setScreen(screen);
        });

        for (TerrainPreset p : new TerrainPreset[] {TerrainPreset.MANY_RIVERS, TerrainPreset.FEW_RIVERS, TerrainPreset.USUAL_RIVERS}) {
            steps.add(() -> ConfigWriter.apply(p));
            steps.add(() -> { });
            steps.add(() -> check("the preset " + p + " stays", p.applied()));
        }
        final int scale = DWScreen.screenScale();
        for (int s : new int[] {scale + 1, Math.max(1, scale - 1), 0}) {
            steps.add(() -> {
                Config.CONFIG_SCREEN_SCALE.set(s);
                screen.rescale();
            });
        }
        steps.add(() -> {
            final int game = mc.getWindow().calculateScale(mc.options.guiScale().get(), mc.isEnforceUnicode());
            screen.onClose();
            check("the game's scale given back", (int) mc.getWindow().getGuiScale() == game && mc.screen != screen);
            say("config ui: done, " + (failed == 0 ? "all ok" : failed + " FAILED"));
            mc.stop();
        });
    }
}
