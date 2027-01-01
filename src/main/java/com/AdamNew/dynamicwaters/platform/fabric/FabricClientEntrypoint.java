package com.AdamNew.dynamicwaters.platform.fabric;

//? fabric {
/*import com.AdamNew.dynamicwaters.client.ClientSetup;
import com.AdamNew.dynamicwaters.client.FlowZoneClient;
import com.AdamNew.dynamicwaters.client.IceFloeRenderer;
import com.AdamNew.dynamicwaters.client.MainMenuButtonHandler;
import com.AdamNew.dynamicwaters.client.VanillaFlowClientEvents;
import com.AdamNew.dynamicwaters.client.particle.RiverBubbleParticle;
import com.AdamNew.dynamicwaters.registry.ModEntities;
import com.AdamNew.dynamicwaters.registry.ModParticles;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.particle.v1.ParticleFactoryRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;

public class FabricClientEntrypoint implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientSetup.clientSetup();
		EntityRendererRegistry.register(ModEntities.ICE_FLOE.get(), IceFloeRenderer::new);
		ParticleFactoryRegistry.getInstance().register(ModParticles.RIVER_BUBBLE.get(), RiverBubbleParticle.Provider::new);
		ParticleFactoryRegistry.getInstance().register(ModParticles.RIVER_FOAM.get(), com.AdamNew.dynamicwaters.client.particle.RiverFoamParticle.Provider::new);
		ParticleFactoryRegistry.getInstance().register(ModParticles.RIVER_MIST.get(), com.AdamNew.dynamicwaters.client.particle.RiverMistParticle.Provider::new);
		FabricClientNetwork.register();

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> VanillaFlowClientEvents.onLoggingIn());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			VanillaFlowClientEvents.onLoggingOut();
			FlowZoneClient.onLoggingOut();
			com.AdamNew.dynamicwaters.network.ModNetwork.onClientLoggingOut();
		});
		FabricFlowZoneLines.register();
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) ->
				MainMenuButtonHandler.onScreenInit(screen, Screens.getButtons(screen), Screens.getButtons(screen)::add));
	}
}
*///?}
