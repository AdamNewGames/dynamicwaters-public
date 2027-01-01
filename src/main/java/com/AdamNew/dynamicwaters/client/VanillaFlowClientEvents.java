package com.AdamNew.dynamicwaters.client;

import com.AdamNew.dynamicwaters.DynamicWaters;
import com.AdamNew.dynamicwaters.HydrologyManager;
import com.AdamNew.dynamicwaters.RiverHeadLakes;
import com.AdamNew.dynamicwaters.VanillaRiverFlow;
import com.AdamNew.dynamicwaters.network.SyncHeadLakePacket;
import com.AdamNew.dynamicwaters.network.SyncVanillaFlowPacket;
import net.minecraft.client.Minecraft;

public final class VanillaFlowClientEvents {
    private VanillaFlowClientEvents() {
    }

    public static void receive(SyncVanillaFlowPacket packet) {
        VanillaRiverFlow.putClientChunk(packet.chunkX(), packet.chunkZ(), packet.angles());
        final Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.levelRenderer == null) return;
        final int sea = HydrologyManager.getSeaLevel();
        for (int sy = (sea - 8) >> 4; sy <= (sea + 2) >> 4; sy++) {
            mc.levelRenderer.setSectionDirty(packet.chunkX(), sy, packet.chunkZ());
        }
    }

    public static void receive(SyncHeadLakePacket packet, boolean ownServer) {
        if (!ownServer) RiverHeadLakes.received(packet.headX(), packet.headZ(), packet.lake());
        final Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.levelRenderer == null) return;
        final int x = (int) Math.floor(packet.lake().middleX()), z = (int) Math.floor(packet.lake().middleZ());
        final int reach = (int) Math.ceil(packet.lake().reach());
        for (int sx = (x - reach) >> 4; sx <= (x + reach) >> 4; sx++) {
            for (int sz = (z - reach) >> 4; sz <= (z + reach) >> 4; sz++) {
                for (int sy = (packet.water() - 8) >> 4; sy <= (packet.water() + 2) >> 4; sy++) {
                    mc.levelRenderer.setSectionDirty(sx, sy, sz);
                }
            }
        }
    }

    public static void onLoggingIn() {
        if (Minecraft.getInstance().getSingleplayerServer() == null) com.AdamNew.dynamicwaters.HydrologyManager.forgetWorld();
    }

    public static boolean ownServer(boolean memory) {
        return memory && Minecraft.getInstance().getSingleplayerServer() != null;
    }

    public static void onLoggingOut() {
        RiverHeadLakes.clearReceived();
        VanillaRiverFlow.clearClient();

        com.AdamNew.dynamicwaters.LivingCurrent.clearClient();
    }
}
