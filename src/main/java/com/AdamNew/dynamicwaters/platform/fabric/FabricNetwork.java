package com.AdamNew.dynamicwaters.platform.fabric;

//? if fabric && >=1.20.5 {
/*import com.AdamNew.dynamicwaters.network.Payload;
import com.AdamNew.dynamicwaters.network.SyncFlowZonesPacket;
import com.AdamNew.dynamicwaters.network.SyncHeadLakePacket;
import com.AdamNew.dynamicwaters.network.SyncLivingCurrentPacket;
import com.AdamNew.dynamicwaters.network.SyncMainRiversPacket;
import com.AdamNew.dynamicwaters.network.SyncSeedPacket;
import com.AdamNew.dynamicwaters.network.SyncVanillaFlowPacket;
import com.AdamNew.dynamicwaters.network.SyncWatershedsPacket;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

public final class FabricNetwork {
	private FabricNetwork() {
	}

	public static void register() {
		PayloadTypeRegistry.playS2C().register(SyncSeedPacket.TYPE, SyncSeedPacket.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(SyncWatershedsPacket.TYPE, SyncWatershedsPacket.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(SyncVanillaFlowPacket.TYPE, SyncVanillaFlowPacket.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(SyncMainRiversPacket.TYPE, SyncMainRiversPacket.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(SyncHeadLakePacket.TYPE, SyncHeadLakePacket.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(SyncFlowZonesPacket.TYPE, SyncFlowZonesPacket.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(SyncLivingCurrentPacket.TYPE, SyncLivingCurrentPacket.STREAM_CODEC);
	}

	public static void send(ServerPlayer player, Payload payload) {
		ServerPlayNetworking.send(player, payload);
	}
}
*///?} else if fabric {
/*import com.AdamNew.dynamicwaters.network.Payload;
import com.AdamNew.dynamicwaters.network.SyncFlowZonesPacket;
import com.AdamNew.dynamicwaters.network.SyncHeadLakePacket;
import com.AdamNew.dynamicwaters.network.SyncLivingCurrentPacket;
import com.AdamNew.dynamicwaters.network.SyncMainRiversPacket;
import com.AdamNew.dynamicwaters.network.SyncSeedPacket;
import com.AdamNew.dynamicwaters.network.SyncVanillaFlowPacket;
import com.AdamNew.dynamicwaters.network.SyncWatershedsPacket;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

public final class FabricNetwork {
	static final ResourceLocation SEED = id("sync_seed");
	static final ResourceLocation WATERSHEDS = id("sync_watersheds");
	static final ResourceLocation MAIN_RIVERS = id("sync_main_rivers");
	static final ResourceLocation VANILLA_FLOW = id("sync_vanilla_flow");
	static final ResourceLocation HEAD_LAKE = id("sync_head_lake");
	static final ResourceLocation FLOW_ZONES = id("sync_flow_zones");
	static final ResourceLocation LIVING_CURRENT = id("sync_living_current");

	private FabricNetwork() {
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("dynamicwaters", path);
	}

	private static ResourceLocation channel(Payload payload) {
		if (payload instanceof SyncSeedPacket) return SEED;
		if (payload instanceof SyncWatershedsPacket) return WATERSHEDS;
		if (payload instanceof SyncMainRiversPacket) return MAIN_RIVERS;
		if (payload instanceof SyncVanillaFlowPacket) return VANILLA_FLOW;
		if (payload instanceof SyncHeadLakePacket) return HEAD_LAKE;
		if (payload instanceof SyncFlowZonesPacket) return FLOW_ZONES;
		if (payload instanceof SyncLivingCurrentPacket) return LIVING_CURRENT;
		throw new IllegalArgumentException("No channel for " + payload.getClass().getName());
	}

	public static void register() {
	}

	public static void send(ServerPlayer player, Payload payload) {
		final FriendlyByteBuf buffer = PacketByteBufs.create();
		payload.write(buffer);
		ServerPlayNetworking.send(player, channel(payload), buffer);
	}
}
*///?}
