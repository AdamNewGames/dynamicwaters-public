package com.AdamNew.dynamicwaters.platform.fabric;

//? if fabric && >=1.20.5 {
/*import com.AdamNew.dynamicwaters.client.FlowZoneClient;
import com.AdamNew.dynamicwaters.client.LivingCurrentClient;
import com.AdamNew.dynamicwaters.client.VanillaFlowClientEvents;
import com.AdamNew.dynamicwaters.network.ModNetwork;
import com.AdamNew.dynamicwaters.network.SyncFlowZonesPacket;
import com.AdamNew.dynamicwaters.network.SyncHeadLakePacket;
import com.AdamNew.dynamicwaters.network.SyncLivingCurrentPacket;
import com.AdamNew.dynamicwaters.network.SyncMainRiversPacket;
import com.AdamNew.dynamicwaters.network.SyncSeedPacket;
import com.AdamNew.dynamicwaters.network.SyncVanillaFlowPacket;
import com.AdamNew.dynamicwaters.network.SyncWatershedsPacket;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public final class FabricClientNetwork {
	private FabricClientNetwork() {
	}

	private static boolean ownServer(ClientPlayNetworking.Context context) {
		return VanillaFlowClientEvents.ownServer(context.player().connection.getConnection().isMemoryConnection());
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(SyncSeedPacket.TYPE, (payload, context) -> ModNetwork.receive(payload, ownServer(context)));
		ClientPlayNetworking.registerGlobalReceiver(SyncWatershedsPacket.TYPE, (payload, context) -> ModNetwork.receive(payload, ownServer(context)));
		ClientPlayNetworking.registerGlobalReceiver(SyncMainRiversPacket.TYPE, (payload, context) -> ModNetwork.receive(payload, ownServer(context)));
		ClientPlayNetworking.registerGlobalReceiver(SyncVanillaFlowPacket.TYPE, (payload, context) -> VanillaFlowClientEvents.receive(payload));
		ClientPlayNetworking.registerGlobalReceiver(SyncHeadLakePacket.TYPE, (payload, context) -> VanillaFlowClientEvents.receive(payload, ownServer(context)));
		ClientPlayNetworking.registerGlobalReceiver(SyncFlowZonesPacket.TYPE, (payload, context) -> FlowZoneClient.receive(payload));
		ClientPlayNetworking.registerGlobalReceiver(SyncLivingCurrentPacket.TYPE, (payload, context) -> LivingCurrentClient.receive(payload));
	}
}
*///?} else if fabric {
/*import com.AdamNew.dynamicwaters.client.FlowZoneClient;
import com.AdamNew.dynamicwaters.client.LivingCurrentClient;
import com.AdamNew.dynamicwaters.client.VanillaFlowClientEvents;
import com.AdamNew.dynamicwaters.network.ModNetwork;
import com.AdamNew.dynamicwaters.network.SyncFlowZonesPacket;
import com.AdamNew.dynamicwaters.network.SyncHeadLakePacket;
import com.AdamNew.dynamicwaters.network.SyncLivingCurrentPacket;
import com.AdamNew.dynamicwaters.network.SyncMainRiversPacket;
import com.AdamNew.dynamicwaters.network.SyncSeedPacket;
import com.AdamNew.dynamicwaters.network.SyncVanillaFlowPacket;
import com.AdamNew.dynamicwaters.network.SyncWatershedsPacket;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public final class FabricClientNetwork {
	private FabricClientNetwork() {
	}

	private static <T> void receive(ResourceLocation channel, Function<FriendlyByteBuf, T> read, BiConsumer<T, Boolean> handle) {
		ClientPlayNetworking.registerGlobalReceiver(channel, (client, handler, buffer, sender) -> {
			final T payload = read.apply(buffer);
			final boolean memory = handler.getConnection().isMemoryConnection();
			client.execute(() -> handle.accept(payload, VanillaFlowClientEvents.ownServer(memory)));
		});
	}

	public static void register() {
		FabricClientNetwork.<SyncSeedPacket>receive(FabricNetwork.SEED, SyncSeedPacket::new, ModNetwork::receive);
		FabricClientNetwork.<SyncWatershedsPacket>receive(FabricNetwork.WATERSHEDS, SyncWatershedsPacket::new, ModNetwork::receive);
		FabricClientNetwork.<SyncMainRiversPacket>receive(FabricNetwork.MAIN_RIVERS, SyncMainRiversPacket::new, ModNetwork::receive);
		FabricClientNetwork.<SyncVanillaFlowPacket>receive(FabricNetwork.VANILLA_FLOW, SyncVanillaFlowPacket::new,
				(payload, ownServer) -> VanillaFlowClientEvents.receive(payload));
		FabricClientNetwork.<SyncHeadLakePacket>receive(FabricNetwork.HEAD_LAKE, SyncHeadLakePacket::new, VanillaFlowClientEvents::receive);
		FabricClientNetwork.<SyncFlowZonesPacket>receive(FabricNetwork.FLOW_ZONES, SyncFlowZonesPacket::new,
				(payload, ownServer) -> FlowZoneClient.receive(payload));
		FabricClientNetwork.<SyncLivingCurrentPacket>receive(FabricNetwork.LIVING_CURRENT, SyncLivingCurrentPacket::new,
				(payload, ownServer) -> LivingCurrentClient.receive(payload));
	}
}
*///?}
