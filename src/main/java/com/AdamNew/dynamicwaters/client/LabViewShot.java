package com.AdamNew.dynamicwaters.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;

public final class LabViewShot {
    private static final String SPEC = System.getProperty("dynamicwaters.labViewShot");
    private static final int WAIT = Integer.getInteger("dynamicwaters.labViewWait", 600);
    private static final int SETTLE = 100;
    private static int ticks, shot;
    private static boolean placed;

    private LabViewShot() {
    }

    public static void tick(Entity player) {
        final Minecraft mc = Minecraft.getInstance();
        if (player == mc.player) com.AdamNew.dynamicwaters.client.gui.ConfigLab.open(null);
        final MinecraftServer server = mc.getSingleplayerServer();
        if (SPEC == null || server == null || player != mc.player) return;
        final String[] parts = SPEC.split(";");
        if (shot >= parts.length - 1) {
            mc.stop();
            return;
        }
        final String[] at = parts[shot + 1].split(",");
        ticks++;
        if (!placed) {
            if (ticks < SETTLE) return;
            //? if >=26.2 {
            /*if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle();
            *///?} else {
            mc.options.hideGui = true;
            //?}
            run(server, "gamemode spectator @a", "time set 6000", "weather clear", "gamerule doDaylightCycle false",
                    "gamerule doWeatherCycle false", "tp @a " + at[1] + " " + at[2] + " " + at[3] + " " + at[4] + " " + at[5]);
            placed = true;
            ticks = 0;
            return;
        }

        final boolean gui = at[0].startsWith("gui_spray");
        final java.nio.file.Path file = java.nio.file.Path.of(parts[0], at[0] + ".png");
        if (gui && ticks == WAIT / 2) {
            mc.setScreen(com.AdamNew.dynamicwaters.client.gui.shore.RiverbankRulesScreen.spray(null));
            final Thread clock = new Thread(() -> {
                try {
                    Thread.sleep(4000L);
                } catch (InterruptedException e) {
                    return;
                }
                mc.execute(() -> {
                    shoot(file, "view shot " + at[0]);
                    mc.setScreen(null);
                });
            }, "DynamicWaters-LabShot");
            clock.setDaemon(true);
            clock.start();
        }
        if (ticks < WAIT) return;
        if (!gui) shoot(file, "view shot " + at[0]);
        shot++;
        placed = false;
        ticks = SETTLE;
    }

    public static void shoot(java.nio.file.Path file, String what) {
        final Minecraft mc = Minecraft.getInstance();
        //? if >=1.21.11 {
        /*//? if >=26.2 {
        final var frame = mc.gameRenderer.mainRenderTarget();
        //?} else {
        final var frame = mc.getMainRenderTarget();
        //?}
        Screenshot.takeScreenshot(frame, img -> {
            try (img) {
                img.writeToFile(file);
                com.mojang.logging.LogUtils.getLogger().info("[lab] {} taken", what);
            } catch (Exception e) {
                com.mojang.logging.LogUtils.getLogger().warn("Dynamic Waters lab: {} failed", what, e);
            }
        });
        *///?} else {
        try (com.mojang.blaze3d.platform.NativeImage img = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            img.writeToFile(file);
            com.mojang.logging.LogUtils.getLogger().info("[lab] {} taken", what);
        } catch (Exception e) {
            com.mojang.logging.LogUtils.getLogger().warn("Dynamic Waters lab: {} failed", what, e);
        }
        //?}
    }

    private static void run(MinecraftServer server, String... commands) {
        server.execute(() -> {
            for (String command : commands) {
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
            }
        });
    }
}
