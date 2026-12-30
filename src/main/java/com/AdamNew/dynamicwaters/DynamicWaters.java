package com.AdamNew.dynamicwaters;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.level.levelgen.DensityFunction;
import com.AdamNew.dynamicwaters.platform.Platform;
import com.AdamNew.dynamicwaters.platform.Registrar;
import java.util.function.Supplier;
import com.mojang.serialization.MapCodec;

public class DynamicWaters {
    public static final String MODID = "dynamicwaters";

    //? if >=1.20.5 {
    public static final Registrar<MapCodec<? extends DensityFunction>> DENSITY_FUNCTIONS = Registrar.create(Registries.DENSITY_FUNCTION_TYPE);

    public static final Supplier<MapCodec<FractalRiverFunction>> FRACTAL_RIVER = DENSITY_FUNCTIONS
            .register("fractal_river", () -> FractalRiverFunction.CODEC);
    public static final Supplier<MapCodec<RiverBandFunction>> RIVER_BAND = DENSITY_FUNCTIONS
            .register("river_band", () -> RiverBandFunction.CODEC);
    //?} else {
    /*public static final Registrar<com.mojang.serialization.Codec<? extends DensityFunction>> DENSITY_FUNCTIONS = Registrar.create(Registries.DENSITY_FUNCTION_TYPE);

    public static final Supplier<com.mojang.serialization.Codec<FractalRiverFunction>> FRACTAL_RIVER = DENSITY_FUNCTIONS
            .register("fractal_river", () -> FractalRiverFunction.DISPATCH.codec());
    public static final Supplier<com.mojang.serialization.Codec<RiverBandFunction>> RIVER_BAND = DENSITY_FUNCTIONS
            .register("river_band", () -> RiverBandFunction.DISPATCH.codec());
    *///?}

    public static void init() {
        if (Platform.isModLoaded("mr_lithosphere")) {
            com.mojang.logging.LogUtils.getLogger().warn("[Dynamic Waters] Compatibility with mod Lithosphere is still beta.");
            com.mojang.logging.LogUtils.getLogger().warn("[Dynamic Waters] Warning: The world may take a very long time to load.");
        }
        if (Platform.isModLoaded("larion")) {
            com.mojang.logging.LogUtils.getLogger().warn("[Dynamic Waters] Compatibility with mod Larion is still beta.");
            com.mojang.logging.LogUtils.getLogger().warn("[Dynamic Waters] Warning: The world may take a very long time to load.");
        }
        if (Platform.isModLoaded("sable")) {
            com.mojang.logging.LogUtils.getLogger().warn("[Dynamic Waters] Warning: Sable mod detected. The game/server may crash upon first joining the world, but should work fine afterwards.");
        }
    }

    public static void onConfigLoaded() {
        if (Config.DISABLE_TECTONIC_UNDERGROUND_RIVERS.get()) {
            disableTectonicUndergroundRivers();
        }
    }

    public static void onServerAboutToStart() {
        HydrologyManager.resetForServer();
        if (!Platform.isClient()) TerrainPreset.logRecommended();
    }

    public static void onServerStartPrepared(net.minecraft.server.MinecraftServer server) {
        RiverBiomeRules.prepare(server);
    }

    public static void onLevelLoad(net.minecraft.server.level.ServerLevel level) {
        if (level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
            HydrologyManager.setTerrainRivers(HydrologyManager.routesOn(level.getChunkSource().getGenerator()));

            HydrologyManager.setRiverScale(WorldShape.scale(level));

            final Config.LowlandRiverStyle style = WorldShape.style(level);
            final com.AdamNew.dynamicwaters.terrain.LowlandCut.Settings cut = WorldShape.cut(level);
            HydrologyManager.setLowlandCut(style == Config.LowlandRiverStyle.REALISTIC
                    ? com.AdamNew.dynamicwaters.terrain.LowlandCut.Settings.VALLEY : cut);
            HydrologyManager.setLowlandLength(WorldShape.length(level));
            HydrologyManager.setLowlandStyle(style);
            HydrologyManager.setLowlandClimb(WorldShape.climb(level));
            HydrologyManager.setLongRivers(WorldShape.longRivers(level));
            HydrologyManager.setLongShapes(WorldShape.longShapes(level));
            HydrologyManager.setBraids(WorldShape.braids(level));
            HydrologyManager.setLowlandLevels(WorldShape.levels(level), WorldShape.gorges(level), WorldShape.rapids(level));
            HydrologyManager.setHeadLakes(WorldShape.headLakes(level));
            HydrologyManager.setGlobalGenerator(level.getChunkSource().getGenerator(), level.getChunkSource().randomState());
            HydrologyManager.setSeed(level.getSeed());
            HydrologyManager.setSeaLevel(level.getSeaLevel());

            if (Boolean.getBoolean("dynamicwaters.labBushLeaves")) {
                level.registryAccess().registryOrThrow(Registries.BIOME).holders()
                        .forEach(h -> com.mojang.logging.LogUtils.getLogger().info("[DW lab] bush leaves {} = {}",
                                h.key().location(), com.AdamNew.dynamicwaters.shore.BiomeTrees.leavesOf(h)));
            }

            if (Boolean.getBoolean("dynamicwaters.labOwnPlants")) {
                level.registryAccess().registryOrThrow(Registries.BIOME).holders().forEach(h -> {
                    final com.AdamNew.dynamicwaters.shore.BiomePlants.Own own = com.AdamNew.dynamicwaters.shore.BiomePlants.of(h);
                    if (own == null) return;
                    final StringBuilder sb = new StringBuilder();
                    double last = 0.0;
                    for (int k = 0; k < own.states().length; k++) {
                        sb.append(' ').append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(own.states()[k].getBlock()))
                                .append(' ').append(Math.round((own.upTo()[k] - last) / own.upTo()[own.upTo().length - 1] * 100.0));
                        last = own.upTo()[k];
                    }
                    com.mojang.logging.LogUtils.getLogger().info("[DW lab] own plants {} share {}:{}", h.key().location(),
                            Math.round(own.share() * 100.0), sb);
                });
            }
        }
        LivingCurrent.onLevelLoad(level);
    }

    public static void onServerStarting() {
        if (Config.DISABLE_TECTONIC_UNDERGROUND_RIVERS.get()) {
            disableTectonicUndergroundRivers();
        }
        com.AdamNew.dynamicwaters.async.MountainRiverScheduler.start();

        com.AdamNew.dynamicwaters.shore.RiverbankPalettes.reload();
        com.AdamNew.dynamicwaters.shore.WaterPlantSets.reload();

        VanillaRiverFlow.clearServer();
    }

    public static void onServerStarted(net.minecraft.server.MinecraftServer server) {
        HydrologyManager.worldLoaded();
        com.AdamNew.dynamicwaters.async.MountainRiverScheduler.startPreWarm(server, server.overworld());
        final String labTiles = System.getProperty("dynamicwaters.labTiles");
        if (labTiles != null) HydrologyManager.labBuildTiles(labTiles, server.overworld());
        final String labHeadLakes = System.getProperty("dynamicwaters.labHeadLakesAt");
        if (labHeadLakes != null) RiverHeadLakes.labPlan(labHeadLakes, server.overworld());
        final String labVanillaFlow = System.getProperty("dynamicwaters.labVanillaFlow");
        if (labVanillaFlow != null) VanillaRiverFlow.labDump(labVanillaFlow, server.overworld());
        final String labTerrainGrid = System.getProperty("dynamicwaters.labTerrainGrid");
        if (labTerrainGrid != null) labTerrainGrid(labTerrainGrid, server.overworld());
        final String labLowlandEdges = System.getProperty("dynamicwaters.labLowlandEdges");
        if (labLowlandEdges != null) labLowlandEdges(labLowlandEdges, server.overworld());

        if (Boolean.getBoolean("dynamicwaters.labCarveNow")) HydrologyManager.labCarveColumns(server.overworld());
    }

    private static void labLowlandEdges(String spec, net.minecraft.server.level.ServerLevel level) {
        final String[] p = spec.split(",");
        final String file = p[p.length - 1].trim();
        final Thread t = new Thread(() -> {
            final net.minecraft.world.level.chunk.ChunkGenerator gen = level.getChunkSource().getGenerator();
            final net.minecraft.world.level.levelgen.RandomState rs = level.getChunkSource().randomState();
            final java.util.List<com.AdamNew.dynamicwaters.river.RiverGraphEdge> all = new java.util.ArrayList<>();
            final java.util.Map<com.AdamNew.dynamicwaters.river.RiverGraphEdge, Integer> index = new java.util.IdentityHashMap<>();

            MainRivers.clearCaches();
            final long t0 = System.nanoTime();
            for (int r = 0; r + 4 < p.length; r += 4) {
                final int x0 = Integer.parseInt(p[r].trim()), z0 = Integer.parseInt(p[r + 1].trim());
                final int x1 = Integer.parseInt(p[r + 2].trim()), z1 = Integer.parseInt(p[r + 3].trim());
                for (int rx = Math.floorDiv(x0, MainRivers.REGION_SIZE); rx <= Math.floorDiv(x1, MainRivers.REGION_SIZE); rx++) {
                    for (int rz = Math.floorDiv(z0, MainRivers.REGION_SIZE); rz <= Math.floorDiv(z1, MainRivers.REGION_SIZE); rz++) {
                        for (com.AdamNew.dynamicwaters.river.RiverGraphEdge e : MainRivers.getRegion(rx, rz, gen, HydrologyManager.getDummyAccessor(), rs)) {
                            if (index.putIfAbsent(e, all.size()) == null) all.add(e);
                        }
                    }
                }
            }
            final long built = (System.nanoTime() - t0) / 1_000_000L;
            final StringBuilder sb = new StringBuilder(), raw = new StringBuilder(), radii = new StringBuilder();
            for (int i = 0; i < all.size(); i++) {
                final com.AdamNew.dynamicwaters.river.RiverGraphEdge e = all.get(i);
                raw.append(String.format(java.util.Locale.ROOT, "%d %.1f %.1f %.1f %.1f%n", i, e.source().x(), e.source().y(), e.drain().x(), e.drain().y()));
                radii.append(i);
                final double[] seg = e.fractal().segments;
                for (int k = 0; k + 1 < seg.length; k += 2) {
                    radii.append(' ').append(String.format(java.util.Locale.ROOT, "%.1f", HydrologyManager.waterRadiusAt(e, seg[k], seg[k + 1])));
                }
                radii.append('\n');
                final Integer d = e.drainEdge() == null ? null : index.get(e.drainEdge());
                sb.append(i).append(' ').append(e.width).append(' ').append(d == null ? -1 : d).append(' ').append(e.delta() ? 1 : 0)
                        .append(' ').append(String.format(java.util.Locale.ROOT, "%.1f %.1f",
                                HydrologyManager.waterRadiusAt(e, e.source().x(), e.source().y()),
                                HydrologyManager.waterRadiusAt(e, e.drain().x(), e.drain().y())));
                for (double v : e.fractal().segments) sb.append(' ').append(String.format(java.util.Locale.ROOT, "%.1f", v));
                sb.append('\n');
            }
            try {
                java.nio.file.Files.writeString(java.nio.file.Path.of(file), sb);
                java.nio.file.Files.writeString(java.nio.file.Path.of(file + ".raw"), raw);
                java.nio.file.Files.writeString(java.nio.file.Path.of(file + ".r"), radii);
            } catch (java.io.IOException e) {
                com.mojang.logging.LogUtils.getLogger().error("[labLowlandEdges] write failed", e);
            }
            com.mojang.logging.LogUtils.getLogger().info("[labLowlandEdges] done: {} edges, regions built in {} ms", all.size(), built);
        }, "DynamicWaters-LabLowlandEdges");
        t.setDaemon(true);
        t.start();
    }

    private static void labTerrainGrid(String spec, net.minecraft.server.level.ServerLevel level) {
        final String[] p = spec.split(",");
        final int x0 = Integer.parseInt(p[0].trim()), z0 = Integer.parseInt(p[1].trim());
        final int x1 = Integer.parseInt(p[2].trim()), z1 = Integer.parseInt(p[3].trim()), step = Integer.parseInt(p[4].trim());
        final String file = p[5].trim();
        final Thread t = new Thread(() -> {
            final net.minecraft.world.level.chunk.ChunkGenerator gen = level.getChunkSource().getGenerator();
            final net.minecraft.world.level.levelgen.RandomState rs = level.getChunkSource().randomState();
            final long t0 = System.nanoTime();
            final String rows = java.util.stream.IntStream.rangeClosed(0, (z1 - z0) / step).parallel().mapToObj(row -> {
                final int z = z0 + row * step;
                final StringBuilder sb = new StringBuilder();
                for (int x = x0; x <= x1; x += step) {
                    final int h = com.AdamNew.dynamicwaters.terrain.CoarseHeightField.surfaceAt(x, z, gen, rs);
                    final net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> b = gen.getBiomeSource().getNoiseBiome(
                            x >> 2, Math.max(level.getSeaLevel(), h) >> 2, z >> 2, rs.sampler());
                    sb.append(x).append(' ').append(z).append(' ').append(h).append(' ')
                            .append(b.unwrapKey().map(k -> k.location().toString()).orElse("?")).append('\n');
                }
                return sb.toString();
            }).collect(java.util.stream.Collectors.joining());
            try {
                java.nio.file.Files.writeString(java.nio.file.Path.of(file), rows);
            } catch (java.io.IOException e) {
                com.mojang.logging.LogUtils.getLogger().error("[labTerrainGrid] write failed", e);
            }
            com.mojang.logging.LogUtils.getLogger().info("[labTerrainGrid] done in {} s", (System.nanoTime() - t0) / 1_000_000_000L);
        }, "DynamicWaters-LabTerrainGrid");
        t.setDaemon(true);
        t.start();
    }

    public static void onChunkSent(net.minecraft.server.level.ServerPlayer player, net.minecraft.server.level.ServerLevel level,
            net.minecraft.world.level.chunk.LevelChunk chunk) {
        VanillaRiverFlow.sendWithChunk(player, level, chunk);
        LivingCurrent.sendWithChunk(player, level, chunk);
    }

    public static void onServerStopped() {
        HydrologyManager.worldLoaded();
        com.AdamNew.dynamicwaters.async.MountainRiverScheduler.stop();
        LivingCurrent.forget();
    }

    private static void disableTectonicUndergroundRivers() {
        try {
            java.nio.file.Path configPath = Platform.configDir()
                    .resolve("tectonic.json");
            if (java.nio.file.Files.exists(configPath)) {
                String jsonContent = new String(java.nio.file.Files.readAllBytes(configPath),
                        java.nio.charset.StandardCharsets.UTF_8);
                com.google.gson.JsonObject jsonObject = com.google.gson.JsonParser.parseString(jsonContent)
                        .getAsJsonObject();

                if (jsonObject.has("continents")) {
                    com.google.gson.JsonObject continents = jsonObject.getAsJsonObject("continents");
                    if (continents.has("underground_rivers") && continents.get("underground_rivers").getAsBoolean()) {
                        continents.addProperty("underground_rivers", false);

                        com.google.gson.Gson gson = new com.google.gson.GsonBuilder().setPrettyPrinting().create();
                        java.nio.file.Files.write(configPath,
                                gson.toJson(jsonObject).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        System.out.println(
                                "[Dynamic Waters] Successfully disabled Tectonic underground rivers for performance.");
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("[Dynamic Waters] Failed to modify tectonic config: " + e.getMessage());
        }
    }

    public static class ModEvents {
        private static final java.util.Map<java.util.UUID, java.util.Set<Long>> SENT_REGIONS = new java.util.concurrent.ConcurrentHashMap<>();

        private static final java.util.Map<java.util.UUID, java.util.Set<Long>> SENT_LOWLAND_REGIONS = new java.util.concurrent.ConcurrentHashMap<>();

        public static void onPlayerLogin(net.minecraft.world.entity.player.Player player) {
            syncPlayerRegions(player);
            onPlayerJoin(player);
        }

        public static void onPlayerRespawn(net.minecraft.world.entity.player.Player player) {
            syncPlayerRegions(player);
        }

        public static void onPlayerChangeDimension(net.minecraft.world.entity.player.Player player) {
            syncPlayerRegions(player);
        }

        private static void syncPlayerRegions(net.minecraft.world.entity.player.Player playerEntity) {
            SENT_REGIONS.put(playerEntity.getUUID(), java.util.concurrent.ConcurrentHashMap.newKeySet());
            SENT_LOWLAND_REGIONS.put(playerEntity.getUUID(), java.util.concurrent.ConcurrentHashMap.newKeySet());
            RiverHeadLakes.forget(playerEntity.getUUID());
            if (playerEntity instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
                if (!HydrologyManager.riversIn(com.AdamNew.dynamicwaters.platform.Compat.level(serverPlayer))) {
                    return;
                }

                if (Platform.isOwnPlayer(serverPlayer)) {
                    return;
                }
                long seed = com.AdamNew.dynamicwaters.platform.Compat.level(serverPlayer).getSeed();
                com.AdamNew.dynamicwaters.HydrologyManager.setSeed(seed);

                int seaLevel = com.AdamNew.dynamicwaters.platform.Compat.level(serverPlayer).getSeaLevel();
                final WorldShape.Scale scale = HydrologyManager.riverScale();
                Platform.sendToPlayer(
                        serverPlayer,
                        new com.AdamNew.dynamicwaters.network.SyncSeedPacket(seed, seaLevel, scale.lowlandWidth(),
                                scale.lowlandDepth(), scale.mountainWidth(), scale.mountainDepth()));

                int chunkX = serverPlayer.chunkPosition().x;
                int chunkZ = serverPlayer.chunkPosition().z;
                int rx = (int) Math.floor((chunkX * 16.0) / com.AdamNew.dynamicwaters.HydrologyManager.WATERSHED_REGION_SIZE);
                int rz = (int) Math.floor((chunkZ * 16.0) / com.AdamNew.dynamicwaters.HydrologyManager.WATERSHED_REGION_SIZE);
                java.util.Set<Long> sent = SENT_REGIONS.computeIfAbsent(serverPlayer.getUUID(),
                        k -> java.util.concurrent.ConcurrentHashMap.newKeySet());
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        int nrx = rx + dx;
                        int nrz = rz + dz;
                        long key = ((long) nrx << 32) | (nrz & 0xFFFFFFFFL);
                        if (sent.add(key)) {
                            com.AdamNew.dynamicwaters.HydrologyManager.WatershedRegionData regionData = com.AdamNew.dynamicwaters.HydrologyManager.WATERSHED_REGION_CACHE
                                    .get(com.AdamNew.dynamicwaters.HydrologyManager.regionCacheKey(nrx, nrz));
                            if (regionData != null) {
                                Platform.sendToPlayer(
                                        serverPlayer,
                                        new com.AdamNew.dynamicwaters.network.SyncWatershedsPacket(nrx, nrz, regionData.allPaths, regionData.lakes));
                            }
                        }
                    }
                }

                final int mrx = Math.floorDiv(serverPlayer.blockPosition().getX(), com.AdamNew.dynamicwaters.MainRivers.REGION_SIZE);
                final int mrz = Math.floorDiv(serverPlayer.blockPosition().getZ(), com.AdamNew.dynamicwaters.MainRivers.REGION_SIZE);
                final java.util.Set<Long> sentLowland = SENT_LOWLAND_REGIONS.computeIfAbsent(serverPlayer.getUUID(),
                        k -> java.util.concurrent.ConcurrentHashMap.newKeySet());
                final int lowlandReach = com.AdamNew.dynamicwaters.MainRivers.sendRadius();
                for (int dx = -lowlandReach; dx <= lowlandReach; dx++) {
                    for (int dz = -lowlandReach; dz <= lowlandReach; dz++) {
                        final long key = ((long) (mrx + dx) << 32) | ((mrz + dz) & 0xFFFFFFFFL);
                        if (!sentLowland.add(key)) continue;
                        java.util.List<com.AdamNew.dynamicwaters.river.RiverGraphEdge> mainRivers = com.AdamNew.dynamicwaters.MainRivers.getRegion(
                            mrx + dx, mrz + dz, com.AdamNew.dynamicwaters.platform.Compat.level(serverPlayer).getChunkSource().getGenerator(), com.AdamNew.dynamicwaters.platform.Compat.level(serverPlayer),
                            com.AdamNew.dynamicwaters.platform.Compat.level(serverPlayer).getChunkSource().randomState());
                        Platform.sendToPlayer(
                            serverPlayer,
                            new com.AdamNew.dynamicwaters.network.SyncMainRiversPacket(mrx + dx, mrz + dz, mainRivers));
                    }
                }
            }
        }

        public static void onPlayerLogout(net.minecraft.world.entity.player.Player player) {
            SENT_REGIONS.remove(player.getUUID());
            SENT_LOWLAND_REGIONS.remove(player.getUUID());
            RiverHeadLakes.forget(player.getUUID());
            com.AdamNew.dynamicwaters.async.MountainRiverScheduler.forget(player.getUUID());
        }

        public static void onChunkWatch(net.minecraft.server.level.ServerPlayer player, net.minecraft.server.level.ServerLevel level,
                int chunkX, int chunkZ) {
            com.AdamNew.dynamicwaters.HydrologyManager.setSeed(level.getSeed());
            com.AdamNew.dynamicwaters.async.MountainRiverScheduler.onChunkWatched(player, level, chunkX, chunkZ);
            syncLowlandAround(player, level, chunkX, chunkZ);
            RiverHeadLakes.watched(player, level, chunkX, chunkZ);
        }

        private static void syncLowlandAround(net.minecraft.server.level.ServerPlayer player,
                net.minecraft.server.level.ServerLevel level, int chunkX, int chunkZ) {
            if (!HydrologyManager.riversIn(level) || Platform.isOwnPlayer(player)) return;
            final java.util.Set<Long> sent = SENT_LOWLAND_REGIONS.computeIfAbsent(player.getUUID(),
                    k -> java.util.concurrent.ConcurrentHashMap.newKeySet());
            final int mrx = Math.floorDiv(chunkX << 4, com.AdamNew.dynamicwaters.MainRivers.REGION_SIZE);
            final int mrz = Math.floorDiv(chunkZ << 4, com.AdamNew.dynamicwaters.MainRivers.REGION_SIZE);
            final int lowlandReach = com.AdamNew.dynamicwaters.MainRivers.sendRadius();
            for (int dx = -lowlandReach; dx <= lowlandReach; dx++) {
                for (int dz = -lowlandReach; dz <= lowlandReach; dz++) {
                    final long key = ((long) (mrx + dx) << 32) | ((mrz + dz) & 0xFFFFFFFFL);
                    if (sent.contains(key)) continue;

                    final java.util.List<com.AdamNew.dynamicwaters.river.RiverGraphEdge> edges =
                            com.AdamNew.dynamicwaters.MainRivers.builtRegion(mrx + dx, mrz + dz);
                    if (edges == null || !sent.add(key)) continue;
                    Platform.sendToPlayer(player,
                            new com.AdamNew.dynamicwaters.network.SyncMainRiversPacket(mrx + dx, mrz + dz, edges));
                }
            }
        }
    }

    public record BuiltInPack(String folder, String title) {
    }

    private static int release(String version) {
        final java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,5})\\.(\\d{1,3})(?!\\d).*").matcher(version);
        return m.matches() ? Integer.parseInt(m.group(1)) * 1000 + Integer.parseInt(m.group(2)) : -1;
    }

    static String tectonicPack(String version) {
        final int release = release(version);
        if (release >= 3000) return version.contains("beta") || version.contains("alpha") ? null : "dynamicwaters_tectonic";
        return release >= 2001 ? "dynamicwaters_tectonic2" : null;
    }

    static String larionPack(String version) {
        return release(version) >= 3007 ? "dynamicwaters_larion" : null;
    }

    private static void addFor(java.util.List<BuiltInPack> packs, String mod, String name,
                               java.util.function.UnaryOperator<String> packOf) {
        if (!Platform.isModLoaded(mod)) return;
        final String version = Platform.modVersion(mod), folder = packOf.apply(version);
        if (folder != null) {
            packs.add(new BuiltInPack(folder, "Dynamic Waters " + name + " Compat"));
        } else {
            com.mojang.logging.LogUtils.getLogger().warn("Dynamic Waters: no compat pack for {} {} - its own river valleys"
                    + " stay in the land. A newer version of {} is supported.", name, version, name);
        }
    }

    public static java.util.List<BuiltInPack> builtInPacks() {
        if (Config.vanillaNormalRivers()) {
            com.mojang.logging.LogUtils.getLogger().info(
                    "Dynamic Waters: normalRiverMode=VANILLA - leaving river terrain and the river biome to the world generator.");
            return java.util.List.of();
        }
        final java.util.List<BuiltInPack> packs = new java.util.ArrayList<>();

        if (!Platform.isModLoaded("mr_lithosphere")) packs.add(new BuiltInPack("dynamicwaters_rivers", "Dynamic Waters Rivers Override"));
        addFor(packs, "tectonic", "Tectonic", DynamicWaters::tectonicPack);

        if (Platform.isModLoaded("mr_lithosphere")) packs.add(new BuiltInPack("dynamicwaters_lithosphere", "Dynamic Waters Lithosphere Compat"));

        if (Platform.isModLoaded("abridged")) packs.add(new BuiltInPack("dynamicwaters_abridged", "Dynamic Waters Abridged Compat"));
        addFor(packs, "larion", "Larion", DynamicWaters::larionPack);
        return packs;
    }

    public static void onRegisterCommands(com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> dispatcher) {
        com.AdamNew.dynamicwaters.command.LocateRiverTerrainCommand.register(dispatcher);
        com.AdamNew.dynamicwaters.command.RiverLocateCommand.register(dispatcher);
        com.AdamNew.dynamicwaters.command.ReloadCommand.register(dispatcher);
        dispatcher.register(net.minecraft.commands.Commands.literal("dynamicwaters")
                .then(net.minecraft.commands.Commands.literal("disableWelcome")
                        .executes(context -> {
                            Config.SHOW_WELCOME_MESSAGE.set(false);
                            Config.SHOW_WELCOME_MESSAGE.save();
                            context.getSource()
                                    .sendSuccess(() -> net.minecraft.network.chat.Component.literal(
                                            "§aDynamic Waters welcome message has been disabled for future worlds."),
                                            false);
                            return 1;
                        }))
                .then(net.minecraft.commands.Commands.literal("stats")
                        .requires(src -> com.AdamNew.dynamicwaters.platform.Compat.hasPermission(src, 2))
                        .executes(context -> {
                            final String summary = com.AdamNew.dynamicwaters.terrain.WatershedStats.summary();
                            context.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(summary), false);

                            com.mojang.logging.LogUtils.getLogger().info("[DW stats]\n{}", summary);
                            HydrologyManager.labDumpFlow(context.getSource().getLevel());
                            return 1;
                        })
                        .then(net.minecraft.commands.Commands.literal("reset")
                                .executes(context -> {
                                    com.AdamNew.dynamicwaters.terrain.WatershedStats.reset();
                                    context.getSource().sendSuccess(() -> net.minecraft.network.chat.Component
                                            .literal("Dynamic Waters stats reset."), false);
                                    return 1;
                                })))
                .then(net.minecraft.commands.Commands.literal("trace")
                        .requires(src -> com.AdamNew.dynamicwaters.platform.Compat.hasPermission(src, 2))
                        .executes(context -> {
                            final String report = traceNearestRiver(context.getSource().getLevel(),
                                    context.getSource().getPosition().x, context.getSource().getPosition().z);
                            com.mojang.logging.LogUtils.getLogger().info(report);
                            context.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(report), false);
                            return 1;
                        }))
                .then(net.minecraft.commands.Commands.literal("bench")
                        .requires(src -> com.AdamNew.dynamicwaters.platform.Compat.hasPermission(src, 2))
                        .then(net.minecraft.commands.Commands
                                .argument("chunks", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 8192))
                                .executes(context -> {
                                    runBench(context.getSource(),
                                            com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "chunks"));
                                    return 1;
                                })))
                .then(com.AdamNew.dynamicwaters.command.FlowZonesCommand.build()));
    }

    private static String traceNearestRiver(net.minecraft.server.level.ServerLevel level, double px, double pz) {
        if (!HydrologyManager.riversIn(level)) return "Dynamic Waters' rivers only run in the Overworld.";
        HydrologyManager.WatershedContext ctx = HydrologyManager.evaluateWatershedContext(px, pz, null, null, null, true);
        if (ctx.bestPath == null) return "No mountain river within reach of this position.";
        final int seaLevel = level.getSeaLevel();
        final StringBuilder sb = new StringBuilder();
        final java.util.Set<WatershedPath> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        WatershedPath p = ctx.bestPath;
        for (int hop = 0; hop < 64 && p != null; hop++) {
            seen.add(p);
            final int n = p.nodeCount;
            final double mx = p.segmentsX[0], mz = p.segmentsZ[0];
            final int my = p.segmentsY[0];
            sb.append(String.format("#%d %d nodes, w=%.1f, from (%d,%d) to mouth (%d,%d,%d)%n",
                    hop, n, p.segmentWidths[0], (int) p.segmentsX[n - 1], (int) p.segmentsZ[n - 1], (int) mx, my, (int) mz));
            if (p.hitMainRiver) {
                sb.append("  ends: MAIN RIVER");
                break;
            }
            com.AdamNew.dynamicwaters.terrain.WatershedLake lake = HydrologyManager.findLake(mx, mz, null, null, null, true);
            if (lake != null) {
                sb.append("  ends: LAKE at y=").append(lake.waterY);
                break;
            }
            int terrainY = Integer.MIN_VALUE;
            if (level.hasChunk(((int) mx) >> 4, ((int) mz) >> 4)) {
                terrainY = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, (int) mx, (int) mz);
                if (terrainY < seaLevel) {
                    sb.append("  ends: SEA (terrain y=").append(terrainY).append(")");
                    break;
                }
            }

            WatershedPath next = null;
            double best = 12.0 * 12.0;
            final int rx = Math.floorDiv((int) mx, HydrologyManager.WATERSHED_REGION_SIZE);
            final int rz = Math.floorDiv((int) mz, HydrologyManager.WATERSHED_REGION_SIZE);
            int cachedRegions = 0, pathsNearby = 0;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    HydrologyManager.WatershedRegionData data = HydrologyManager.WATERSHED_REGION_CACHE
                            .get(HydrologyManager.regionCacheKey(rx + dx, rz + dz));
                    if (data == null) continue;
                    cachedRegions++;
                    for (WatershedPath q : data.allPaths) {
                        pathsNearby++;
                        if (seen.contains(q)) continue;
                        final int qn = q.nodeCount;
                        final double ddx = q.segmentsX[qn - 1] - mx, ddz = q.segmentsZ[qn - 1] - mz;
                        final double d2 = ddx * ddx + ddz * ddz;
                        if (d2 < best) {
                            best = d2;
                            next = q;
                        }
                    }
                }
            }
            if (next == null) {
                sb.append(String.format("  ends: BREAK - nothing continues from this mouth. regions cached %d/9, paths nearby %d, terrain y=%s, sea %d, region (%d,%d)",
                        cachedRegions, pathsNearby, terrainY == Integer.MIN_VALUE ? "?" : String.valueOf(terrainY), seaLevel, rx, rz));
                break;
            }
            p = next;
        }
        return sb.toString();
    }

    private static void runBench(net.minecraft.commands.CommandSourceStack source, int chunks) {
        final net.minecraft.server.level.ServerLevel level = source.getLevel();

        if (!HydrologyManager.riversIn(level)) {
            source.sendFailure(net.minecraft.network.chat.Component.literal(
                    "Dynamic Waters' rivers only run in the Overworld - run the bench there."));
            return;
        }
        final net.minecraft.server.MinecraftServer server = source.getServer();
        final net.minecraft.world.level.chunk.ChunkGenerator generator = level.getChunkSource().getGenerator();
        final net.minecraft.world.level.levelgen.RandomState randomState = level.getChunkSource().randomState();
        final int seaLevel = level.getSeaLevel();
        final int originChunkX = ((int) source.getPosition().x >> 4) + 4096;
        final int originChunkZ = ((int) source.getPosition().z >> 4) + 4096;

        HydrologyManager.setSeed(level.getSeed());
        HydrologyManager.setSeaLevel(seaLevel);
        if (HydrologyManager.getGlobalGenerator() == null) {
            HydrologyManager.setGlobalGenerator(generator, randomState);
        }
        HydrologyManager.clearCaches();
        MainRivers.clearCaches();
        com.AdamNew.dynamicwaters.terrain.WatershedStats.reset();
        source.sendSuccess(() -> net.minecraft.network.chat.Component.literal(
                "Dynamic Waters bench: " + chunks + " chunks at chunk " + originChunkX + "," + originChunkZ + " (caches cleared)..."), false);

        Thread t = new Thread(() -> {
            final net.minecraft.world.level.LevelHeightAccessor accessor = HydrologyManager.getDummyAccessor();
            final long t0 = System.nanoTime();
            int x = 0, z = 0, dx = 0, dz = -1;
            for (int i = 0; i < chunks; i++) {
                final int cx = originChunkX + x, cz = originChunkZ + z;
                final int startX = cx << 4, startZ = cz << 4;
                HydrologyManager.prefetchWatershedsAround(startX + 8, startZ + 8, generator, accessor, randomState);
                MainRivers.prefetchAround(startX + 8, startZ + 8, generator, accessor, randomState);
                for (int lx = 0; lx < 16; lx++) {
                    for (int lz = 0; lz < 16; lz++) {
                        final int worldX = startX + lx, worldZ = startZ + lz;
                        final int originalY = com.AdamNew.dynamicwaters.terrain.CoarseHeightField.sample(
                                worldX >> com.AdamNew.dynamicwaters.terrain.CoarseHeightField.CELL_SHIFT,
                                worldZ >> com.AdamNew.dynamicwaters.terrain.CoarseHeightField.CELL_SHIFT,
                                generator, randomState);
                        HydrologyManager.calculateRiverCarving(worldX, worldZ, originalY, seaLevel, generator, accessor, randomState);
                    }
                }
                if (x == z || (x < 0 && x == -z) || (x > 0 && x == 1 - z)) {
                    int tmp = dx;
                    dx = -dz;
                    dz = tmp;
                }
                x += dx;
                z += dz;
            }
            final long ms = (System.nanoTime() - t0) / 1_000_000L;
            final String msg = String.format("Dynamic Waters bench: %d chunks in %d ms (%.2f ms/chunk)\n%s",
                    chunks, ms, (double) ms / chunks, com.AdamNew.dynamicwaters.terrain.WatershedStats.summary());
            com.mojang.logging.LogUtils.getLogger().info(msg);
            server.execute(() -> source.sendSuccess(() -> net.minecraft.network.chat.Component.literal(msg), false));
        }, "DynamicWaters-Bench");
        t.setDaemon(true);
        t.start();
    }

    private static void onPlayerJoin(net.minecraft.world.entity.player.Player entity) {
        if (Config.SHOW_WELCOME_MESSAGE.get()
                && entity instanceof net.minecraft.server.level.ServerPlayer player) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§3===================================="));
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§b§lWelcome to Dynamic Waters!"));
            player.sendSystemMessage(net.minecraft.network.chat.Component.empty());
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§7Thank you for installing the mod. I hope you enjoy the new, sprawling river networks as they carve their way through your world!"));
            player.sendSystemMessage(net.minecraft.network.chat.Component.empty());
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§bDynamic Waters is highly configurable! §7You can turn 2D and 3D rivers off or change them - their density, waterfalls, lakes, banks and much more - in the mod's config (Mods → Dynamic Waters → Config)."));
            player.sendSystemMessage(net.minecraft.network.chat.Component.empty());
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§bRiver tunnels are off by default. §7You can turn them on in the config, under Tunnels: for 3D rivers and for 2D rivers separately, and there you can also set where they appear and how big they are."));
            player.sendSystemMessage(net.minecraft.network.chat.Component.empty());
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§fIf you encounter any bugs, crashes, or have suggestions, please join our Discord server:"));
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§9§nhttps://discord.gg/s6XMKJtEN5")
                    .withStyle(style -> style
                            //? if >=1.21.11 {
                            /*.withClickEvent(new ClickEvent.OpenUrl(java.net.URI.create("https://discord.gg/s6XMKJtEN5")))
                            *///?} else {
                            .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, "https://discord.gg/s6XMKJtEN5"))
                            //?}
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, net.minecraft.network.chat.Component.literal("§9Click to join Discord")))));
            player.sendSystemMessage(net.minecraft.network.chat.Component.empty());
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§e§oNote: Dynamic Waters is under active development. Some bugs may still occur."));
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§6After updating to a new version, creating a new world is highly recommended."));
            player.sendSystemMessage(net.minecraft.network.chat.Component.empty());
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§aEnjoy your adventure!"));
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§3===================================="));
            player.sendSystemMessage(net.minecraft.network.chat.Component.empty());
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§c[Click here to disable this message]")
                    .withStyle(style -> style
                            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/dynamicwaters disableWelcome"))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, net.minecraft.network.chat.Component.literal("§cDisable welcome message")))));
        }
    }
}
