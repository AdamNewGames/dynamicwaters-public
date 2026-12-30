package com.AdamNew.dynamicwaters.platform.fabric;

//? if fabric && >=1.21.11 {
/*import com.AdamNew.dynamicwaters.Config;
import com.AdamNew.dynamicwaters.DynamicWaters;
import fuzs.forgeconfigapiport.fabric.api.v5.ConfigRegistry;
import fuzs.forgeconfigapiport.fabric.api.v5.ModConfigEvents;
import net.neoforged.fml.config.ModConfig;

public final class FabricConfig {
	private FabricConfig() {
	}

	public static void register() {
		ConfigRegistry.INSTANCE.register(DynamicWaters.MODID, ModConfig.Type.COMMON, Config.SPEC);
		ModConfigEvents.loading(DynamicWaters.MODID).register(config -> {
			if (config.getSpec() == Config.SPEC) DynamicWaters.onConfigLoaded();
		});
	}
}
*///?} else if fabric && >=1.21 {
/*import com.AdamNew.dynamicwaters.Config;
import com.AdamNew.dynamicwaters.DynamicWaters;
import fuzs.forgeconfigapiport.fabric.api.neoforge.v4.NeoForgeConfigRegistry;
import fuzs.forgeconfigapiport.fabric.api.neoforge.v4.NeoForgeModConfigEvents;
import net.neoforged.fml.config.ModConfig;

public final class FabricConfig {
	private FabricConfig() {
	}

	public static void register() {
		NeoForgeConfigRegistry.INSTANCE.register(DynamicWaters.MODID, ModConfig.Type.COMMON, Config.SPEC);
		NeoForgeModConfigEvents.loading(DynamicWaters.MODID).register(config -> {
			if (config.getSpec() == Config.SPEC) DynamicWaters.onConfigLoaded();
		});
	}
}
*///?} else if fabric {
/*import com.AdamNew.dynamicwaters.Config;
import com.AdamNew.dynamicwaters.DynamicWaters;
import fuzs.forgeconfigapiport.api.config.v2.ForgeConfigRegistry;
import fuzs.forgeconfigapiport.api.config.v2.ModConfigEvents;
import net.minecraftforge.fml.config.ModConfig;

public final class FabricConfig {
	private FabricConfig() {
	}

	public static void register() {
		ForgeConfigRegistry.INSTANCE.register(DynamicWaters.MODID, ModConfig.Type.COMMON, Config.SPEC);
		ModConfigEvents.loading(DynamicWaters.MODID).register(config -> {
			if (config.getSpec() == Config.SPEC) DynamicWaters.onConfigLoaded();
		});
	}
}
*///?}
