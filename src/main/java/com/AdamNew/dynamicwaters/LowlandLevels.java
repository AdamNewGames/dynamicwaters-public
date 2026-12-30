package com.AdamNew.dynamicwaters;

import com.AdamNew.dynamicwaters.river.RiverGraphEdge;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;

public final class LowlandLevels {
    private static final int SIDE = 64;
    private static final short UNKNOWN = Short.MIN_VALUE;
    private static final AtomicReferenceArray<Levels> CHUNKS = new AtomicReferenceArray<>(SIDE * SIDE);

    private static final class Levels {
        final int chunkX, chunkZ, seaLevel;
        final List<RiverGraphEdge> rivers;

        final List<RiverGraphEdge> near;

        final short[] levels;

        volatile int seen;

        Levels(int chunkX, int chunkZ, int seaLevel, List<RiverGraphEdge> rivers, int seen) {
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
            this.seaLevel = seaLevel;
            this.rivers = rivers;
            this.seen = seen;
            this.near = HydrologyManager.levelRiversIn(rivers, chunkX, chunkZ);
            boolean raised = false;
            for (RiverGraphEdge river : this.near) raised |= river.raised();
            this.levels = raised ? new short[256] : null;
            if (raised) Arrays.fill(this.levels, UNKNOWN);
        }

        boolean of(int cx, int cz, int sea) {
            return this.chunkX == cx && this.chunkZ == cz && this.seaLevel == sea;
        }
    }

    private LowlandLevels() {
    }

    public static int at(int x, int z, int seaLevel) {
        if (!Config.dynamicNormalRivers()) return seaLevel - 1;
        final int cx = x >> 4, cz = z >> 4, slot = (cx & SIDE - 1) * SIDE + (cz & SIDE - 1);

        final int changes = MainRivers.changes();
        Levels chunk = CHUNKS.get(slot);
        if (chunk == null || !chunk.of(cx, cz, seaLevel) || chunk.seen != changes) {
            final List<RiverGraphEdge> rivers = MainRivers.riversAt(x, z);
            if (chunk != null && chunk.of(cx, cz, seaLevel) && chunk.rivers == rivers) {
                chunk.seen = changes;
            } else {
                chunk = new Levels(cx, cz, seaLevel, rivers, changes);
                CHUNKS.set(slot, chunk);
            }
        }
        if (chunk.levels == null) return seaLevel - 1;
        final int column = (x & 15) << 4 | z & 15;
        short level = chunk.levels[column];
        if (level == UNKNOWN) {
            level = (short) HydrologyManager.lowlandWaterY(chunk.near, x, z, seaLevel);
            chunk.levels[column] = level;
        }
        return level;
    }

    static void forget() {
        for (int slot = 0; slot < SIDE * SIDE; slot++) CHUNKS.set(slot, null);
    }
}
