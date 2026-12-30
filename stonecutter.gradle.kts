plugins {
	alias(libs.plugins.mod.publish.plugin)
	alias(libs.plugins.loom.back.compat).apply(false)
	alias(libs.plugins.neoforged.moddev).apply(false)
	alias(libs.plugins.jsonlang.postprocess).apply(false)
	alias(libs.plugins.kotlin.jvm).apply(false)
	alias(libs.plugins.devtools.ksp).apply(false)
	alias(libs.plugins.fletching.table).apply(false)
	alias(libs.plugins.legacyforge.moddev).apply(false)
	id("mod-root")
}

stonecutter active file(".sc_active_version")

stonecutter parameters {
	constants.match(current.project.substringAfterLast('-'), "fabric", "neoforge", "forge")
	swaps["mod_version"] = "\"${properties.getAs<String>("mod.version")}\";"
	swaps["mod_id"] = "\"${properties.getAs<String>("mod.id")}\";"
	swaps["mod_name"] = "\"${properties.getAs<String>("mod.name")}\";"
	swaps["mod_group"] = "\"${properties.getAs<String>("mod.group")}\";"
	swaps["minecraft"] = "\"${current.version}\";"
	constants["release"] = properties.getAs<String>("mod.id") != "modtemplate"

	replacements.string(current.parsed >= "1.21.2") {
		replace(".registryOrThrow(", ".lookupOrThrow(")
		replace(".getHolderOrThrow(", ".getOrThrow(")
		replace("noCollission()", "noCollision()")
		replace("Direction.getNearest(", "Direction.getApproximateNearest(")

		replace("BuiltInRegistries.REGISTRY.get(", "BuiltInRegistries.REGISTRY.getValue(")
	}

	replacements.regex(current.parsed >= "1.21.2") {
		replace("(?<!generator)\\.getMinBuildHeight\\(\\)", ".getMinY()", "(?<!generator)\\.getMinY\\(\\)", ".getMinBuildHeight()")
		replace("\\b([\\w.]+)\\.getMaxBuildHeight\\(\\)", "(\$1.getMaxY() + 1)",
			"\\(([\\w.]+)\\.getMaxY\\(\\) \\+ 1\\)", "\$1.getMaxBuildHeight()")
	}

	replacements.string(current.parsed >= "1.21.5") {
		replace("WeightedRandomList", "WeightedList")
		replace("new ClickEvent(ClickEvent.Action.RUN_COMMAND, ", "new ClickEvent.RunCommand(")
		replace("new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, ", "new ClickEvent.SuggestCommand(")
		replace("new HoverEvent(HoverEvent.Action.SHOW_TEXT, ", "new HoverEvent.ShowText(")
	}
	replacements.string(current.parsed >= "1.21.11") {
		replace("::location", "::identifier")
		replace("import net.minecraft.Util;", "import net.minecraft.util.Util;")
		replace("net.minecraft.Util.", "net.minecraft.util.Util.")
		replace("net.minecraft.world.entity.animal.WaterAnimal", "net.minecraft.world.entity.animal.fish.WaterAnimal")
		replace("net.minecraft.world.entity.vehicle.Boat", "net.minecraft.world.entity.vehicle.boat.AbstractBoat")
		replace(".holders()", ".listElements()")
		replace(".getHolder(Biomes.", ".get(Biomes.")
		replace(".getMinSection()", ".getMinSectionY()")
		replace("floe.moveTo(", "floe.snapTo(")
		replace("setUnsaved(true)", "markUnsaved()")
		replace("isControlledByLocalInstance()", "isLocalInstanceAuthoritative()")
		replace("FMLEnvironment.dist.", "FMLEnvironment.getDist().")
		replace("level.getSharedSpawnPos()", "level.getRespawnData().pos()")
		replace("ICE_FLOE.get().create(level)", "ICE_FLOE.get().create(level, net.minecraft.world.entity.EntitySpawnReason.NATURAL)")
		replace("mc.tell(", "mc.schedule(")
		replace(".getScrollAmount()", ".scrollAmount()")
		replace("protected int getScrollbarPosition()", "protected int scrollBarX()")
		replace("net.minecraft.client.ParticleStatus", "net.minecraft.server.level.ParticleStatus")
		replace("camera.getPosition()", "camera.position()")
		replace("camera.getEntity()", "camera.entity()")
		replace("camera.getBlockPosition()", "camera.blockPosition()")
		replace("sound.getLocation()", "sound.getIdentifier()")
		replace("getInstance().getTimer()", "getInstance().getDeltaTracker()")
		replace("q.getSprite()", "q.sprite()")
		replace("q.getTintIndex()", "q.tintIndex()")
		replace("g.renderComponentTooltip(", "g.setComponentTooltipForNextFrame(")

		replace("initialDensityWithoutJaggedness()", "preliminarySurfaceLevel()")

		replace("getMaxSection() - 1", "getMaxSectionY()")

		replace(".addCooldown(this, ", ".addCooldown(stack, ")
	}
	replacements.string(current.parsed >= "26") {
		replace("GuiGraphics", "GuiGraphicsExtractor")
		replace("ChunkPos.asLong(", "ChunkPos.pack(")
		replace("WaterlilyBlock", "LilyPadBlock")
		replace(".toLong()", ".pack()")
		replace("new ChunkPos(BlockPos.", "ChunkPos.containing(BlockPos.")
		replace("IntProvider.CODEC", "net.minecraft.util.valueproviders.IntProviders.CODEC")
		replace("BlockTags.SMALL_DRIPLEAF_PLACEABLE", "BlockTags.SUPPORTS_SMALL_DRIPLEAF")

		replace(" renderContents(", " extractContents(")
		replace(" renderContent(", " extractContent(")
		replace("void renderListBackground(", "void extractListBackground(")
		replace("void renderListSeparators(", "void extractListSeparators(")
		replace("void renderScrollbar(", "void extractScrollbar(")
		replace("renderer.state.CameraRenderState", "renderer.state.level.CameraRenderState")
		replace("renderer.state.QuadParticleRenderState", "renderer.state.level.QuadParticleRenderState")
		replace("out.drawString(", "out.text(")
		replace("out.drawCenteredString(", "out.centeredText(")
	}
	replacements.string(current.parsed >= "26.2") {
		replace("markPosForPostprocessing(", "markPosForPostProcessing(")
		replace("DripstoneThickness", "SpeleothemThickness")
		replace("DensityFunction.HOLDER_HELPER_CODEC", "DensityFunction.CODEC")
		replace("BlockTags.SAPLINGS", "BlockItemTags.SAPLINGS.block()")

		replace("Blocks.WHITE_TERRACOTTA", "Blocks.DYED_TERRACOTTA.white()")
		replace("Blocks.ORANGE_TERRACOTTA", "Blocks.DYED_TERRACOTTA.orange()")
		replace("Blocks.YELLOW_TERRACOTTA", "Blocks.DYED_TERRACOTTA.yellow()")
		replace("Blocks.LIGHT_GRAY_TERRACOTTA", "Blocks.DYED_TERRACOTTA.lightGray()")
		replace("Blocks.BROWN_TERRACOTTA", "Blocks.DYED_TERRACOTTA.brown()")
		replace("Blocks.RED_TERRACOTTA", "Blocks.DYED_TERRACOTTA.red()")

		replace(".setScreen(", ".gui.setScreen(")
		replace(".getOverlay()", ".gui.overlay()")
		replace("getMainCamera().getPosition()", "mainCamera().position()")

		replace("levelRenderer.setSectionDirty(", "levelExtractor.setSectionDirty(")
		replace("levelRenderer.allChanged()", "levelExtractor.allChanged()")
	}
	replacements.regex(current.parsed >= "26.2") {
		replace("\\bmc\\.screen\\b(?![(\\w])", "mc.gui.screen()", "\\bmc\\.gui\\.screen\\(\\)", "mc.screen")
	}
	replacements.string(current.parsed >= "1.21.11" && current.parsed < "26.2") {
		replace("getMainCamera().getPosition()", "getMainCamera().position()")
	}
	replacements.string(current.parsed >= "26" && current.parsed < "26.2") {
		replace("gameRenderer.gameRenderState()", "gameRenderer.getGameRenderState()")
		replace("gameRenderer.panorama().extractRenderState(graphics, width, height)",
			"gameRenderer.getPanorama().extractRenderState(graphics, width, height, true)")
	}
	replacements.regex(current.parsed >= "1.21.11") {
		replace("\\b(g|graphics|guiGraphics)\\.drawString\\(", "com.AdamNew.dynamicwaters.client.gui.Gfx.text(\$1, ",
			"com\\.AdamNew\\.dynamicwaters\\.client\\.gui\\.Gfx\\.text\\((g|graphics|guiGraphics), ", "\$1.drawString(")
		replace("\\b(g|graphics|guiGraphics)\\.drawCenteredString\\(", "com.AdamNew.dynamicwaters.client.gui.Gfx.centeredText(\$1, ",
			"com\\.AdamNew\\.dynamicwaters\\.client\\.gui\\.Gfx\\.centeredText\\((g|graphics|guiGraphics), ", "\$1.drawCenteredString(")
	}

	replacements.string(current.parsed >= "26") {
		replace("g.renderItem(", "g.item(")
		replace("g.renderOutline(", "g.outline(")
	}
	replacements.regex(current.parsed >= "26") {
		replace("\\b(control|reset|use|open)\\.render\\(", "\$1.extractRenderState(",
			"\\b(control|reset|use|open)\\.extractRenderState\\(", "\$1.render(")
	}

	replacements.regex(current.parsed >= "26") {
		replace("displayClientMessage\\(([^;]*), true\\);", "sendOverlayMessage(\$1);",
			"sendOverlayMessage\\(([^;]*)\\);", "displayClientMessage(\$1, true);")
	}

	replacements.string(current.parsed >= "1.21.11" && current.parsed < "26") {
		replace("player.sendSystemMessage(", "((net.minecraft.server.level.ServerPlayer) player).sendSystemMessage(")
	}

	replacements.regex(current.parsed >= "26") {
		replace("(getPos\\(\\)|getChunkPos\\(\\)|chunkPosition\\(\\)|\\bcp|\\bcenter|\\bpos)\\.([xz])\\b(?![(\\w])", "\$1.\$2()",
			"(getPos\\(\\)|getChunkPos\\(\\)|chunkPosition\\(\\)|\\bcp|\\bcenter|\\bpos)\\.([xz])\\(\\)", "\$1.\$2")
	}

	replacements.regex(current.parsed >= "1.21.5") {
		replace("setBlockState\\(([^;]*), false\\);", "setBlockState(\$1, 0b11);",
			"setBlockState\\(([^;]*), 0b11\\);", "setBlockState(\$1, false);")
	}
}
