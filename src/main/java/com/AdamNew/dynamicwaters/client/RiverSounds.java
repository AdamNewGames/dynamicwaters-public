package com.AdamNew.dynamicwaters.client;

import com.AdamNew.dynamicwaters.Config;
import com.AdamNew.dynamicwaters.HydrologyManager;
import com.AdamNew.dynamicwaters.registry.ModSounds;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

public final class RiverSounds {
    private static final int REACH = 48;

    private static final int PICKS = 40;

    private static final int CELL = 2;

    private static final double HALF_LIFE = 80.0D;

    private static final int UPDATE_EVERY = 5;

    private static final double GATHER = 8.0D;

    private static final double SEPARATION = 0.5D;

    private static final int STREAM_WIDTH = 8;

    private static final double STICK = 1.3D;

    private static final double ONE_WATER = 32.0D;

    private static final int WIDE = 7;

    private static final double RUNNING = 0.01D;
    private static final double RAPIDS = 2.4D;

    private static final int TALLEST = 24;
    private static final int DRY_FALL = 3;
    private static final int ROARING_FALL = 6;

    private static final int MOST_FALLS = 256;
    private static final int CHECK_EVERY = 20;

    private static final int FALL_ACROSS = 4;
    private static final int FALL_UP = 6;

    private static final double GLIDE = 0.1D;
    private static final float FADE = 0.025F;

    private static final double QUIETEST = 0.02D;

    private static final int RETRY = 100;

    private static final int DARK = 8;
    private static final int UNDER = 6;

    private enum Kind {
        WATERFALL(ModSounds.WATERFALLS, 48, 1, 1.0F, 1.0D, 0.95F, 0.1F),
        SMALL_FALL(ModSounds.SMALL_FALLS, 24, 1, 0.7F, 30.0D, 0.9F, 0.2F),
        STREAM(ModSounds.STREAMS, 20, 1, 0.6F, 15.0D, 0.92F, 0.16F),
        RIVER(ModSounds.RIVERS, 32, 1, 0.55F, 60.0D, 0.94F, 0.1F),

        NARROW_RIVER(ModSounds.NARROW_RIVERS, 32, 1, 0.55F, 15.0D, 0.94F, 0.1F);

        final List<Supplier<SoundEvent>> sounds;

        final int range;

        final int most;
        final float loudest;

        final double full;
        final float lowPitch;
        final float pitchSpan;

        Kind(List<Supplier<SoundEvent>> sounds, int range, int most, float loudest, double full, float lowPitch,
                float pitchSpan) {
            this.sounds = sounds;
            this.range = range;
            this.most = most;
            this.loudest = loudest;
            this.full = full;
            this.lowPitch = lowPitch;
            this.pitchSpan = pitchSpan;
        }
    }

    private static final class Cell {
        double w, sx, sy, sz;
        long t;
        double score;
        boolean used;
    }

    private static final class Fall {
        int fall;
        long nextCheck;
    }

    private record Place(double x, double y, double z, double strength, double heard) {
    }

    private static final EnumMap<Kind, Long2ObjectOpenHashMap<Cell>> CELLS = new EnumMap<>(Kind.class);
    private static final Long2ObjectOpenHashMap<Fall> FALLS = new Long2ObjectOpenHashMap<>();
    private static final EnumMap<Kind, List<WaterSound>> PLAYING = new EnumMap<>(Kind.class);
    private static final EnumMap<Kind, Long> RETRY_AT = new EnumMap<>(Kind.class);
    private static WeakReference<Level> soundsLevel = new WeakReference<>(null);
    private static long ticks;

    static {
        for (Kind kind : Kind.values()) {
            CELLS.put(kind, new Long2ObjectOpenHashMap<>());
            PLAYING.put(kind, new ArrayList<>());
            RETRY_AT.put(kind, 0L);
        }
    }

    private RiverSounds() {
    }

    public static void tick(ClientLevel level, int px, int py, int pz) {
        if (soundsLevel.get() != level) {
            reset();
            soundsLevel = new WeakReference<>(level);
        }
        ticks++;
        if (!Config.ENABLE_RIVER_SOUND.get() || Config.RIVER_SOUND_VOLUME.get() <= 0) {
            for (Long2ObjectOpenHashMap<Cell> cells : CELLS.values()) cells.clear();
            FALLS.clear();
            for (List<WaterSound> playing : PLAYING.values()) {
                for (WaterSound sound : playing) sound.aim(sound.getX(), sound.getY(), sound.getZ(), 0.0F);
                playing.removeIf(sound -> sound.isStopped()
                        || !Minecraft.getInstance().getSoundManager().isActive(sound));
            }
            return;
        }
        pick(level, px, py, pz);
        if (ticks % UPDATE_EVERY == 0) {
            update(level, px + 0.5D, py + 0.5D, pz + 0.5D);
        }

        if (SoundPhysicsCompat.present()) {
            physics();
        } else {
            muffle();
        }
        if (LAB && ticks % 20 == 0) {
            labLog(px, py, pz);
        }
    }

    private static final float UNDER_WATER_GAIN = 0.7F;
    private static final float UNDER_WATER_HIGHS = 0.06F;

    private static final float MUFFLE_STEP = 0.15F;

    private static float muffled;

    private static int filter = -1;

    private static void muffle() {
        final net.minecraft.client.player.LocalPlayer player = Minecraft.getInstance().player;
        final boolean under = player != null && player.isEyeInFluid(FluidTags.WATER);
        final float was = muffled;
        muffled = Mth.clamp(muffled + (under ? MUFFLE_STEP : -MUFFLE_STEP), 0.0F, 1.0F);
        if (muffled == was && (muffled == 0.0F || ticks % UPDATE_EVERY != 0)) {
            return;
        }
        final java.util.Map<SoundInstance, net.minecraft.client.sounds.ChannelAccess.ChannelHandle> channels = channels();
        final float m = muffled;
        for (List<WaterSound> playing : PLAYING.values()) {
            for (WaterSound sound : playing) {
                final net.minecraft.client.sounds.ChannelAccess.ChannelHandle handle = channels.get(sound);
                if (handle != null) {
                    handle.execute(channel -> muffle(channel, m));
                }
            }
        }
    }

    private static java.util.Map<SoundInstance, net.minecraft.client.sounds.ChannelAccess.ChannelHandle> channels() {
        return ((com.AdamNew.dynamicwaters.mixin.client.SoundEngineAccessor) ((com.AdamNew.dynamicwaters.mixin.client.SoundManagerAccessor)
                Minecraft.getInstance().getSoundManager()).dynamicwaters$soundEngine()).dynamicwaters$instanceToChannel();
    }

    private static final int PHYSICS_EVERY = 10;

    private static void physics() {
        java.util.Map<SoundInstance, net.minecraft.client.sounds.ChannelAccess.ChannelHandle> channels = null;
        for (List<WaterSound> playing : PLAYING.values()) {
            for (WaterSound sound : playing) {
                if ((ticks + sound.phase) % PHYSICS_EVERY != 0) {
                    continue;
                }
                if (channels == null) {
                    channels = channels();
                }
                final net.minecraft.client.sounds.ChannelAccess.ChannelHandle handle = channels.get(sound);
                if (handle == null) {
                    continue;
                }
                final double x = sound.getX(), y = sound.getY(), z = sound.getZ();
                final net.minecraft.resources.ResourceLocation name = sound.getLocation();
                handle.execute(channel -> SoundPhysicsCompat.reevaluate(
                        ((com.AdamNew.dynamicwaters.mixin.client.ChannelAccessor) channel).dynamicwaters$source(), x, y, z,
                        SoundSource.AMBIENT, name));
            }
        }
    }

    private static void muffle(com.mojang.blaze3d.audio.Channel channel, float m) {
        if (filter == 0) {
            return;
        }
        try {
            org.lwjgl.openal.AL10.alGetError();
            final int source = ((com.AdamNew.dynamicwaters.mixin.client.ChannelAccessor) channel).dynamicwaters$source();
            if (m <= 0.0F) {
                org.lwjgl.openal.AL10.alSourcei(source, org.lwjgl.openal.EXTEfx.AL_DIRECT_FILTER,
                        org.lwjgl.openal.EXTEfx.AL_FILTER_NULL);
                return;
            }
            if (filter == -1) {
                filter = org.lwjgl.openal.EXTEfx.alGenFilters();
                org.lwjgl.openal.EXTEfx.alFilteri(filter, org.lwjgl.openal.EXTEfx.AL_FILTER_TYPE,
                        org.lwjgl.openal.EXTEfx.AL_FILTER_LOWPASS);
            }
            org.lwjgl.openal.EXTEfx.alFilterf(filter, org.lwjgl.openal.EXTEfx.AL_LOWPASS_GAIN,
                    1.0F - (1.0F - UNDER_WATER_GAIN) * m);
            org.lwjgl.openal.EXTEfx.alFilterf(filter, org.lwjgl.openal.EXTEfx.AL_LOWPASS_GAINHF,
                    1.0F - (1.0F - UNDER_WATER_HIGHS) * m);
            org.lwjgl.openal.AL10.alSourcei(source, org.lwjgl.openal.EXTEfx.AL_DIRECT_FILTER, filter);

            if (org.lwjgl.openal.AL10.alGetError() != org.lwjgl.openal.AL10.AL_NO_ERROR) {
                filter = -1;
            }
        } catch (Throwable t) {
            filter = 0;
        }
    }

    private static final boolean LAB = Boolean.getBoolean("dynamicwaters.labSounds");

    private static void labLog(int px, int py, int pz) {
        final SoundManager manager = Minecraft.getInstance().getSoundManager();
        final StringBuilder sb = new StringBuilder("[labSounds] at ").append(px).append(' ').append(py).append(' ').append(pz)
                .append(" falls ").append(FALLS.size()).append(" muffled ").append(muffled).append(" filter ").append(filter);
        for (Kind kind : Kind.values()) {
            double w = 0.0D;
            for (Cell cell : CELLS.get(kind).values()) w += cell.w;
            sb.append(" | ").append(kind).append(" cells ").append(CELLS.get(kind).size()).append(" w ")
                    .append(Math.round(w));
            for (WaterSound sound : PLAYING.get(kind)) {
                sb.append(String.format(" [%s %.0f %.0f %.0f d%.0f vol %.2f->%.2f %s]",
                        sound.recording.getLocation().getPath(), sound.getX(), sound.getY(), sound.getZ(),
                        Math.sqrt(sq(sound.getX() - px, sound.getY() - py, sound.getZ() - pz)), sound.loudness(),
                        sound.aimVolume, manager.isActive(sound) ? "on" : "OFF"));
            }
        }
        com.mojang.logging.LogUtils.getLogger().info(sb.toString());
    }

    public static void noticeWater(Level level, BlockPos pos, FluidState water) {
        if (level != soundsLevel.get() || !water.is(FluidTags.WATER) || !Config.ENABLE_RIVER_SOUND.get()) {
            return;
        }
        if (RiverFoam.falling(water)) {
            final BlockPos below = pos.below();
            final FluidState under = level.getFluidState(below);
            if (under.is(FluidTags.WATER) && !RiverFoam.falling(under)) {
                keepFall(below);
            } else if (under.isEmpty() && !level.getBlockState(below).isAir()) {
                keepFall(pos);
            }
        }
    }

    private static void reset() {
        final SoundManager manager = Minecraft.getInstance().getSoundManager();
        for (List<WaterSound> playing : PLAYING.values()) {
            for (WaterSound sound : playing) manager.stop(sound);
            playing.clear();
        }
        for (Long2ObjectOpenHashMap<Cell> cells : CELLS.values()) cells.clear();
        FALLS.clear();
    }

    private static void keepFall(BlockPos foot) {
        if (FALLS.size() < MOST_FALLS) {
            FALLS.computeIfAbsent(foot.asLong(), k -> new Fall());
        }
    }

    private static void pick(ClientLevel level, int px, int py, int pz) {
        final RandomSource random = level.getRandom();

        final boolean under = level.getBrightness(LightLayer.SKY, new BlockPos(px, py + 1, pz)) < DARK;
        final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int i = 0; i < PICKS; i++) {
            final double r = REACH * Math.sqrt(random.nextDouble());
            final double turn = random.nextDouble() * Math.PI * 2.0D;
            final int x = px + Mth.floor(Math.cos(turn) * r);
            final int z = pz + Mth.floor(Math.sin(turn) * r);
            if (!under) {
                at.set(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z);
            } else if (!caveSurface(level, at.set(x, py + UNDER, z), py - 14)) {
                continue;
            }
            final FluidState water = level.getFluidState(at);
            if (!water.is(FluidTags.WATER)) {
                continue;
            }
            if (RiverFoam.falling(water)) {
                for (int down = 0; down < TALLEST && RiverFoam.falling(level.getFluidState(at)); down++) {
                    at.move(Direction.DOWN);
                }
                final FluidState below = level.getFluidState(at);
                if (below.is(FluidTags.WATER) && !RiverFoam.falling(below)) {
                    keepFall(at);
                } else if (below.isEmpty() && !level.getBlockState(at).isAir()) {
                    keepFall(at.above());
                }
                continue;
            }
            final Vec3 flow = HydrologyManager.seenRiverFlow(x + 0.5D, at.getY(), z + 0.5D, level);
            final double speedSq = flow.lengthSqr();
            if (speedSq <= RUNNING) {
                continue;
            }
            final double speed = Math.sqrt(speedSq);

            final int lowland = Math.abs(at.getY() - (HydrologyManager.getSeaLevel() - 1)) > 2 ? 0
                    : HydrologyManager.lowlandWaterSound(x + 0.5D, z + 0.5D, STREAM_WIDTH);
            final Kind kind = lowland == 2 ? Kind.NARROW_RIVER : lowland == 1 ? Kind.RIVER
                    : widthAcross(level, at, flow) <= STREAM_WIDTH ? Kind.STREAM : Kind.RIVER;
            count(kind, x, at.getY(), z, 0.4D + speed);
            if (speedSq > RAPIDS) {
                count(Kind.SMALL_FALL, x, at.getY(), z, speed);
            }
        }
    }

    private static boolean caveSurface(ClientLevel level, BlockPos.MutableBlockPos at, int lowest) {
        boolean overWater = false;
        for (; at.getY() >= lowest; at.move(Direction.DOWN)) {
            final boolean water = level.getFluidState(at).is(FluidTags.WATER);
            if (water && !overWater) {
                return true;
            }
            overWater = water;
        }
        return false;
    }

    private static int widthAcross(ClientLevel level, BlockPos at, Vec3 flow) {
        final double len = Math.sqrt(flow.x * flow.x + flow.z * flow.z);
        if (len < 1.0E-6D) {
            return 1;
        }
        final double ax = -flow.z / len;
        final double az = flow.x / len;
        final BlockPos.MutableBlockPos side = new BlockPos.MutableBlockPos();
        int width = 1;
        for (int way = -1; way <= 1; way += 2) {
            for (int s = 1; s <= WIDE; s++) {
                side.set(Mth.floor(at.getX() + 0.5D + ax * s * way), at.getY(), Mth.floor(at.getZ() + 0.5D + az * s * way));
                if (!level.getFluidState(side).is(FluidTags.WATER)) {
                    break;
                }
                width++;
            }
        }
        return width;
    }

    private static long cellKey(int x, int z) {
        return ((long) (x >> CELL) << 32) ^ ((z >> CELL) & 0xFFFFFFFFL);
    }

    private static void fade(Cell cell) {
        if (cell.t != ticks) {
            final double keep = Math.pow(0.5D, (ticks - cell.t) / HALF_LIFE);
            cell.w *= keep;
            cell.sx *= keep;
            cell.sy *= keep;
            cell.sz *= keep;
            cell.t = ticks;
        }
    }

    private static void count(Kind kind, int x, int y, int z, double weight) {
        final Cell cell = CELLS.get(kind).computeIfAbsent(cellKey(x, z), k -> {
            final Cell c = new Cell();
            c.t = ticks;
            return c;
        });
        fade(cell);
        cell.w += weight;
        cell.sx += weight * (x + 0.5D);
        cell.sy += weight * (y + 1.0D);
        cell.sz += weight * (z + 0.5D);
    }

    private static void update(ClientLevel level, double px, double py, double pz) {
        final SoundManager manager = Minecraft.getInstance().getSoundManager();
        for (Kind kind : Kind.values()) {
            final List<WaterSound> playing = PLAYING.get(kind);
            for (int i = playing.size() - 1; i >= 0; i--) {
                final WaterSound sound = playing.get(i);
                if (sound.isStopped() || !manager.isActive(sound)) {
                    playing.remove(i);
                    if (!sound.isStopped()) {
                        RETRY_AT.put(kind, ticks + RETRY);
                    }
                }
            }
        }
        final EnumMap<Kind, List<Place>> places = new EnumMap<>(Kind.class);
        for (Kind kind : Kind.values()) {
            places.put(kind, new ArrayList<>());
        }
        falls(level, px, py, pz, places);
        final double reachSq = (double) (REACH + 16) * (REACH + 16);
        for (Kind kind : Kind.values()) {
            final Long2ObjectOpenHashMap<Cell> cells = CELLS.get(kind);
            if (cells.isEmpty()) {
                continue;
            }
            final ObjectIterator<Long2ObjectMap.Entry<Cell>> it = cells.long2ObjectEntrySet().fastIterator();
            while (it.hasNext()) {
                final Cell cell = it.next().getValue();
                fade(cell);
                final double dx = cell.sx / Math.max(cell.w, 1.0E-9D) - px;
                final double dz = cell.sz / Math.max(cell.w, 1.0E-9D) - pz;
                if (cell.w < 0.05D || dx * dx + dz * dz > reachSq) {
                    it.remove();
                }
            }
            fromCells(kind, cells, px, py, pz, places.get(kind));
        }
        final EnumMap<Kind, List<Place>> heard = new EnumMap<>(Kind.class);
        for (Kind kind : Kind.values()) {
            heard.put(kind, rank(kind, places.get(kind), px, py, pz));
        }
        oneWater(heard);
        final float master = Config.RIVER_SOUND_VOLUME.get() / 100.0F;
        final RandomSource random = level.getRandom();
        for (Kind kind : Kind.values()) {
            play(kind, heard.get(kind), master, manager, random);
        }
    }

    private static final Kind[] WATERS = {Kind.STREAM, Kind.RIVER, Kind.NARROW_RIVER};

    private static void oneWater(EnumMap<Kind, List<Place>> heard) {
        final List<Kind> order = new ArrayList<>(List.of(WATERS));
        order.removeIf(kind -> heard.get(kind).isEmpty());
        order.sort((a, b) -> Double.compare(heard.get(b).get(0).heard(), heard.get(a).get(0).heard()));
        for (int i = 0; i < order.size(); i++) {
            final List<Place> own = heard.get(order.get(i));
            if (own.isEmpty()) {
                continue;
            }
            final Place louder = own.get(0);
            for (int j = i + 1; j < order.size(); j++) {
                heard.get(order.get(j)).removeIf(
                        place -> sq(place.x() - louder.x(), 0.0D, place.z() - louder.z()) < ONE_WATER * ONE_WATER);
            }
        }
    }

    private static double match(Kind kind) {
        return kind == Kind.WATERFALL ? FALL_ACROSS * 1.5D : kind == Kind.SMALL_FALL ? 10.0D : kind.range;
    }

    private static List<Place> rank(Kind kind, List<Place> found, double px, double py, double pz) {
        final List<WaterSound> playing = PLAYING.get(kind);
        final double match = match(kind);
        final List<Place> heard = new ArrayList<>(found.size());
        for (Place place : found) {
            final double d = Math.sqrt(sq(place.x() - px, place.y() - py, place.z() - pz));
            double h = place.strength() * Math.max(0.0D, 1.0D - d / kind.range);
            for (WaterSound sound : playing) {
                if (sound.aimVolume > 0.0F
                        && sq(sound.aimX - place.x(), sound.aimY - place.y(), sound.aimZ - place.z()) < match * match) {
                    h *= STICK;
                    break;
                }
            }
            if (h >= QUIETEST) {
                heard.add(new Place(place.x(), place.y(), place.z(), place.strength(), h));
            }
        }
        heard.sort((a, b) -> Double.compare(b.heard(), a.heard()));
        return heard;
    }

    private static void falls(ClientLevel level, double px, double py, double pz, EnumMap<Kind, List<Place>> places) {
        if (FALLS.isEmpty()) {
            return;
        }
        final double reachSq = (double) REACH * REACH;
        final List<long[]> feet = new ArrayList<>();
        final BlockPos.MutableBlockPos foot = new BlockPos.MutableBlockPos();
        final ObjectIterator<Long2ObjectMap.Entry<Fall>> it = FALLS.long2ObjectEntrySet().fastIterator();
        while (it.hasNext()) {
            final Long2ObjectMap.Entry<Fall> entry = it.next();
            final Fall fall = entry.getValue();
            foot.set(entry.getLongKey());
            final double dx = foot.getX() + 0.5D - px;
            final double dy = foot.getY() + 0.5D - py;
            final double dz = foot.getZ() + 0.5D - pz;
            if (dx * dx + dy * dy + dz * dz > reachSq) {
                it.remove();
                continue;
            }
            if (ticks >= fall.nextCheck) {
                fall.fall = fallOnto(level, foot);
                fall.nextCheck = ticks + CHECK_EVERY;
                if (fall.fall == 0) {
                    it.remove();
                    continue;
                }
            }
            feet.add(new long[] {entry.getLongKey(), fall.fall});
        }
        final boolean[] taken = new boolean[feet.size()];
        for (int i = 0; i < feet.size(); i++) {
            if (taken[i]) {
                continue;
            }
            final BlockPos first = BlockPos.of(feet.get(i)[0]);
            double sx = 0.0D, sy = 0.0D, sz = 0.0D;
            int count = 0, tallest = 0;
            for (int j = i; j < feet.size(); j++) {
                if (taken[j]) {
                    continue;
                }
                final BlockPos other = BlockPos.of(feet.get(j)[0]);
                if (Math.abs(other.getX() - first.getX()) > FALL_ACROSS || Math.abs(other.getZ() - first.getZ()) > FALL_ACROSS
                        || Math.abs(other.getY() - first.getY()) > FALL_UP) {
                    continue;
                }
                taken[j] = true;
                count++;
                sx += other.getX() + 0.5D;
                sy += other.getY();
                sz += other.getZ() + 0.5D;
                tallest = Math.max(tallest, (int) feet.get(j)[1]);
            }
            final boolean roars = tallest >= ROARING_FALL;
            final double strength = roars ? Math.min(1.0D, 0.5D + tallest / 40.0D + Math.min(count, 6) * 0.04D)
                    : Math.min(1.0D, 0.2D + tallest * 0.12D + Math.min(count, 6) * 0.05D);
            final double x = sx / count, z = sz / count;

            final double y = sy / count + 1.0D + Math.min(tallest, 8) * 0.5D;
            places.get(roars ? Kind.WATERFALL : Kind.SMALL_FALL).add(new Place(x, y, z, strength, 0.0D));
        }
    }

    private static int fallOnto(Level level, BlockPos foot) {
        final FluidState here = level.getFluidState(foot);
        final BlockPos.MutableBlockPos up = foot.mutable();
        final boolean dry;
        if (here.is(FluidTags.WATER) && !RiverFoam.falling(here)) {
            dry = false;
            up.move(Direction.UP);
        } else if (RiverFoam.falling(here) && level.getFluidState(foot.below()).isEmpty()
                && !level.getBlockState(foot.below()).isAir()) {
            dry = true;
        } else {
            return 0;
        }
        int fall = 0;
        boolean open = false;
        while (fall < TALLEST && RiverFoam.falling(level.getFluidState(up))) {
            fall++;
            open = open || besideAir(level, up);
            up.move(Direction.UP);
        }
        return !open || dry && fall < DRY_FALL ? 0 : fall;
    }

    private static boolean besideAir(Level level, BlockPos pos) {
        for (Direction way : Direction.Plane.HORIZONTAL) {
            if (level.getBlockState(pos.relative(way)).isAir()) {
                return true;
            }
        }
        return false;
    }

    private static void fromCells(Kind kind, Long2ObjectOpenHashMap<Cell> cells, double px, double py, double pz,
            List<Place> out) {
        final List<Cell> list = new ArrayList<>(cells.values());
        for (Cell cell : list) {
            final double d = Math.sqrt(sq(cell.sx / cell.w - px, cell.sy / cell.w - py, cell.sz / cell.w - pz));
            cell.score = cell.w * Math.max(0.0D, 1.0D - d / kind.range);
            cell.used = false;
        }
        list.sort((a, b) -> Double.compare(b.score, a.score));
        final double apart = kind.range * SEPARATION;
        final int first = out.size();
        for (Cell best : list) {
            if (out.size() - first >= kind.most * 2 || best.score <= 0.0D) {
                break;
            }
            if (best.used) {
                continue;
            }
            final double bx = best.sx / best.w, bz = best.sz / best.w;
            boolean near = false;
            for (int i = first; i < out.size(); i++) {
                if (sq(out.get(i).x() - bx, 0.0D, out.get(i).z() - bz) < apart * apart) {
                    near = true;
                    break;
                }
            }
            if (near) {
                continue;
            }
            double w = 0.0D, sx = 0.0D, sy = 0.0D, sz = 0.0D;
            for (Cell cell : list) {
                if (!cell.used && sq(cell.sx / cell.w - bx, 0.0D, cell.sz / cell.w - bz) <= GATHER * GATHER) {
                    cell.used = true;
                    w += cell.w;
                    sx += cell.sx;
                    sy += cell.sy;
                    sz += cell.sz;
                }
            }
            out.add(new Place(sx / w, sy / w, sz / w, 1.0D - Math.exp(-w / kind.full), 0.0D));
        }
    }

    private static void play(Kind kind, List<Place> heard, float master, SoundManager manager, RandomSource random) {
        final List<WaterSound> playing = PLAYING.get(kind);
        final double match = match(kind);
        final int had = playing.size();
        final boolean[] taken = new boolean[had];
        for (int n = 0; n < Math.min(kind.most, heard.size()); n++) {
            final Place place = heard.get(n);
            final float volume = (float) (kind.loudest * place.strength() * master);
            int nearest = -1;
            double nearestSq = match * match;
            for (int i = 0; i < had; i++) {
                if (taken[i]) {
                    continue;
                }
                final WaterSound sound = playing.get(i);
                final double dSq = sq(sound.aimX - place.x(), sound.aimY - place.y(), sound.aimZ - place.z());
                if (dSq < nearestSq) {
                    nearestSq = dSq;
                    nearest = i;
                }
            }
            if (nearest >= 0) {
                taken[nearest] = true;
                playing.get(nearest).aim(place.x(), place.y(), place.z(), volume);
            } else if (ticks >= RETRY_AT.get(kind)) {
                final SoundEvent recording = unplayed(kind, random);
                if (recording == null) {
                    continue;
                }
                final WaterSound sound = new WaterSound(kind, recording, place.x(), place.y(), place.z(),
                        kind.lowPitch + random.nextFloat() * kind.pitchSpan, random);
                sound.aim(place.x(), place.y(), place.z(), volume);
                manager.play(sound);
                playing.add(sound);
            }
        }
        for (int i = 0; i < had; i++) {
            if (!taken[i]) {
                final WaterSound sound = playing.get(i);
                sound.aim(sound.aimX, sound.aimY, sound.aimZ, 0.0F);
            }
        }
    }

    private static SoundEvent unplayed(Kind kind, RandomSource random) {
        final List<SoundEvent> free = new ArrayList<>(kind.sounds.size());
        for (Supplier<SoundEvent> recording : kind.sounds) {
            final SoundEvent event = recording.get();
            boolean plays = false;
            for (WaterSound sound : PLAYING.get(kind)) {
                if (!sound.isStopped() && sound.recording == event) {
                    plays = true;
                    break;
                }
            }
            if (!plays) {
                free.add(event);
            }
        }
        return free.isEmpty() ? null : free.get(random.nextInt(free.size()));
    }

    private static double sq(double x, double y, double z) {
        return x * x + y * y + z * z;
    }

    private static final class WaterSound extends AbstractTickableSoundInstance {
        final Kind kind;
        final SoundEvent recording;

        final int phase;
        double aimX, aimY, aimZ;
        float aimVolume;

        WaterSound(Kind kind, SoundEvent recording, double x, double y, double z, float pitch, RandomSource random) {
            super(recording, SoundSource.AMBIENT, random);
            this.kind = kind;
            this.recording = recording;
            this.phase = random.nextInt(PHYSICS_EVERY);
            this.x = this.aimX = x;
            this.y = this.aimY = y;
            this.z = this.aimZ = z;
            this.looping = true;
            this.delay = 0;
            this.volume = 0.0F;
            this.pitch = pitch;
            this.relative = false;
            this.attenuation = SoundInstance.Attenuation.LINEAR;
        }

        void aim(double x, double y, double z, float volume) {
            this.aimX = x;
            this.aimY = y;
            this.aimZ = z;
            this.aimVolume = volume;
        }

        float loudness() {
            return this.volume;
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            this.x += (this.aimX - this.x) * GLIDE;
            this.y += (this.aimY - this.y) * GLIDE;
            this.z += (this.aimZ - this.z) * GLIDE;
            this.volume += Mth.clamp(this.aimVolume - this.volume, -FADE, FADE);
            if (this.aimVolume <= 0.0F && this.volume <= 0.0F) {
                this.stop();
            }
        }
    }
}
