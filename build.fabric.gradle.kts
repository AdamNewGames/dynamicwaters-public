plugins {
	id("mod-platform")
	id("dev.kikugie.loom-back-compat")
}

stonecutter {
	replacements.string(current.parsed < "1.21") {
		replace("ResourceLocation.fromNamespaceAndPath(", "new ResourceLocation(")
		replace("ResourceLocation.parse(", "new ResourceLocation(")
		replace("ResourceLocation.withDefaultNamespace(", "new ResourceLocation(")
		replace("net.neoforged.neoforge.common.ModConfigSpec", "net.minecraftforge.common.ForgeConfigSpec")
		replace("ModConfigSpec", "ForgeConfigSpec")
		replace("Properties.ofFullCopy(", "Properties.copy(")
		replace(".openPath(RiverbankPalettes.userFolder())", ".openFile(RiverbankPalettes.userFolder().toFile())")
		replace(".openPath(WaterPlantSets.userFolder())", ".openFile(WaterPlantSets.userFolder().toFile())")
	}
	replacements.string(current.parsed >= "1.21.11") {
		replace("ResourceLocation.fromNamespaceAndPath(", "Identifier.fromNamespaceAndPath(")
		replace("ResourceLocation.parse(", "Identifier.parse(")
		replace("ResourceLocation.withDefaultNamespace(", "Identifier.withDefaultNamespace(")
		replace("ResourceLocation", "Identifier")
		replace("location()", "identifier()")
	}
	replacements.string(current.parsed >= "26.1.2") {
		replace("FabricDataOutput", "FabricPackOutput")
	}

	replacements.string(current.parsed >= "26") {
		replace("ServerEntityWorldChangeEvents", "ServerEntityLevelChangeEvents")
		replace("AFTER_PLAYER_CHANGE_WORLD", "AFTER_PLAYER_CHANGE_LEVEL")
		replace("ServerWorldEvents", "ServerLevelEvents")
		replace("END_WORLD_TICK", "END_LEVEL_TICK")
		replace("ParticleFactoryRegistry", "ParticleProviderRegistry")
		replace("PayloadTypeRegistry.playS2C()", "PayloadTypeRegistry.clientboundPlay()")
		replace("Screens.getButtons(", "Screens.getWidgets(")

		replace("ServerChunkEvents.CHUNK_LOAD.register(SpawningEvents::onChunkLoad);",
			"ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> SpawningEvents.onChunkLoad(level, chunk));")
	}
	replacements.string(current.parsed >= "26.2") {
		replace("net.minecraft.world.entity.EntityType.SALMON", "net.minecraft.world.entity.EntityTypes.SALMON")
		replace("net.minecraft.world.entity.EntityType.COD", "net.minecraft.world.entity.EntityTypes.COD")
		replace("net.minecraft.world.entity.EntityType.SQUID", "net.minecraft.world.entity.EntityTypes.SQUID")
		replace("net.minecraft.world.entity.EntityType.GLOW_SQUID", "net.minecraft.world.entity.EntityTypes.GLOW_SQUID")
		replace("net.minecraft.world.entity.EntityType.DROWNED", "net.minecraft.world.entity.EntityTypes.DROWNED")
	}
}

platform {
	loader = "fabric"
	dependencies {
		required("minecraft") {
			fabricLikeVersionRange = prop("deps.minecraft")
		}
		required("fabric-api") {
			slug("fabric-api")
			fabricLikeVersionRange = ">=${prop("deps.fabric-api")}"
		}
		required("fabricloader") {
			fabricLikeVersionRange = ">=${prop("deps.fabric-loader")}"
		}
		required("forgeconfigapiport") {
			slug("forge-config-api-port")
		}
		optional("modmenu") {}
	}
}

loom {
	accessWidenerPath = rootProject.file("src/main/resources/aw/${sc.current.version}.accesswidener")
	mixin {
		defaultRefmapName = "dynamicwaters.refmap.json"
	}
	val devJvmArgs = propsList("mod", "dev_jvm_args") +
		propsList("mod", "dev_jvm_args_mixin_debug")
	runs.named("client") {
		client()
		generateRunConfig.set(true)

		runDirectory.set(layout.projectDirectory.dir(providers.gradleProperty("clientDir").getOrElse("run")))
		programArguments.add("--username=Dev")

		providers.gradleProperty("quickPlay").orNull?.let {
			programArguments.add("--quickPlaySingleplayer")
			programArguments.add(it)
		}
		jvmArguments.addAll(devJvmArgs)
		displayName.set("Fabric Client")
	}
	runs.named("server") {
		server()
		generateRunConfig.set(true)

		runDirectory.set(layout.projectDirectory.dir(providers.gradleProperty("runDir").getOrElse("run")))
		jvmArguments.addAll(devJvmArgs)
		displayName.set("Fabric Server")
	}
}

fabricApi {
	configureDataGeneration {
		outputDirectory = file("${rootDir}/versions/datagen/${sc.current.version}/src/main/generated")
		client = true
	}
}

repositories {
	mavenCentral()
	strictMaven("https://maven.terraformersmc.com/", "com.terraformersmc") { name = "TerraformersMC" }
	strictMaven("https://api.modrinth.com/maven", "maven.modrinth") { name = "Modrinth" }
	strictMaven("https://raw.githubusercontent.com/Fuzss/modresources/main/maven/", "fuzs.forgeconfigapiport") { name = "Fuzs" }
	strictMaven("https://maven.parchmentmc.org", "org.parchmentmc.data") { name = "ParchmentMC" }
}

configurations.all {
	resolutionStrategy {
		force("net.fabricmc:fabric-loader:${prop("deps.fabric-loader")}")
	}
}

dependencies {
	minecraft("com.mojang:minecraft:${prop("deps.minecraft")}")
	if (sc.current.parsed < "26") {
		mappings(loom.layered {
			officialMojangMappings()
			if (sc.properties.contains("deps.parchment"))
				parchment("org.parchmentmc.data:parchment-${prop("deps.parchment")}@zip")
		})
	}
	modImplementation("net.fabricmc:fabric-loader:${prop("deps.fabric-loader")}")

	modImplementation("net.fabricmc.fabric-api:fabric-api:${prop("deps.fabric-api")}")
	modCompileOnly("com.terraformersmc:modmenu:${prop("deps.modmenu")}")
	modLocalRuntime("com.terraformersmc:modmenu:${prop("deps.modmenu")}")
	modImplementation("fuzs.forgeconfigapiport:forgeconfigapiport-fabric:${prop("deps.forgeconfigapiport")}")
}
