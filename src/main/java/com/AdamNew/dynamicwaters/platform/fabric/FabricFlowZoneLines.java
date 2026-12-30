package com.AdamNew.dynamicwaters.platform.fabric;

//? if fabric && >=26 {
/*import com.AdamNew.dynamicwaters.client.FlowZoneClient;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

final class FabricFlowZoneLines {
	private FabricFlowZoneLines() {
	}

	static void register() {
		LevelRenderEvents.COLLECT_SUBMITS.register(context -> FlowZoneClient.render(context.submitNodeCollector(),
				context.poseStack(), context.levelState().cameraRenderState.pos));
	}
}
*///?} else if fabric && >=1.21.11 {
/*import com.AdamNew.dynamicwaters.client.FlowZoneClient;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;

final class FabricFlowZoneLines {
	private FabricFlowZoneLines() {
	}

	static void register() {
		WorldRenderEvents.END_MAIN.register(context -> FlowZoneClient.render(new com.mojang.blaze3d.vertex.PoseStack().last(),
				context.worldState().cameraRenderState.pos));
	}
}
*///?} else if fabric {
/*import com.AdamNew.dynamicwaters.client.FlowZoneClient;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

final class FabricFlowZoneLines {
	private FabricFlowZoneLines() {
	}

	static void register() {
		WorldRenderEvents.LAST.register(context -> FlowZoneClient.render(new PoseStack().last(), context.camera().getPosition()));
	}
}
*///?}
