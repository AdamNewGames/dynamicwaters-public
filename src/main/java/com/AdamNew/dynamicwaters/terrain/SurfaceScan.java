package com.AdamNew.dynamicwaters.terrain;

import net.minecraft.util.CubicSpline;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseRouter;

import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class SurfaceScan {
    private static final int PLACE = 1, HEIGHT = 2;

    private static final int CORNERS = 8;

    private static final double UNKNOWN = Double.NaN;

    private static final ThreadLocal<SurfaceScan> OWN = new ThreadLocal<>();

    private final NoiseRouter router;
    private final int minY, maxY, cellWidth, cellHeight;

    private final int base, levels;

    private final DensityFunction askedDensity, askedPreliminary;

    private final Node density, preliminary;
    private final boolean useNodes;

    private final Map<DensityFunction, Integer> dependence = new IdentityHashMap<>();
    private final Map<DensityFunction, Integer> uses = new IdentityHashMap<>();
    private final Map<DensityFunction, Node> nodes = new IdentityHashMap<>();
    private final Map<Node, Node> wrapped = new IdentityHashMap<>();

    private int flats, rows;

    private final Column[] corners = new Column[CORNERS * CORNERS];

    private final Column here, hereQuart;
    private Column quart;

    private final Point point = new Point();

    static SurfaceScan of(NoiseRouter router, int minY, int maxY, int cellWidth, int cellHeight) {
        SurfaceScan s = OWN.get();
        if (s == null || s.router != router || s.minY != minY || s.maxY != maxY || s.cellWidth != cellWidth
                || s.cellHeight != cellHeight) {
            s = new SurfaceScan(router, minY, maxY, cellWidth, cellHeight);
            OWN.set(s);
        }
        return s;
    }

    private SurfaceScan(NoiseRouter router, int minY, int maxY, int cellWidth, int cellHeight) {
        this.router = router;
        this.minY = minY;
        this.maxY = maxY;
        this.cellWidth = cellWidth;
        this.cellHeight = cellHeight;
        base = Math.floorDiv(minY, cellHeight) * cellHeight;
        levels = Math.floorDiv(maxY - base, cellHeight) + 2;

        final Map<DensityFunction, DensityFunction> one = new HashMap<>();
        final int[] rebuilt = new int[3];
        askedDensity = rebuild(router.finalDensity(), true, cellWidth, cellHeight, one, rebuilt);
        askedPreliminary = rebuild(router.initialDensityWithoutJaggedness(), false, 0, 0, one, new int[3]);
        logOnce(router, rebuilt);

        count(askedDensity);
        count(askedPreliminary);
        density = part(askedDensity, PLACE | HEIGHT);
        preliminary = part(askedPreliminary, PLACE | HEIGHT);
        dependence.clear();
        uses.clear();
        nodes.clear();
        wrapped.clear();
        here = new Column(flats, 0);
        hereQuart = new Column(flats, 0);
        useNodes = same(this);
    }

    int surfaceAt(int x, int z) {
        return useNodes ? scan(x, z) : asked(x, z);
    }

    private int scan(int x, int z) {
        final Column c = column(x, z);

        //? if >=1.21.11 {
        /*        final int bracket = Math.max(minY, Mth.floor(preliminary.at(c, 0)));
        *///?} else {
        int bracket = minY;
        for (int y = maxY - 1; y >= minY; y -= 8) {
            if (preliminary.at(c, y) > 0.390625) {
                bracket = y;
                break;
            }
        }
        //?}

        final int top = maxY - 1;
        int y = Math.floorDiv(Math.min(top, bracket + 24), cellHeight) * cellHeight;
        while (y + cellHeight <= top && solid(c, y)) y += cellHeight;
        for (; y >= minY; y -= cellHeight) {
            if (!solid(c, y)) continue;
            for (int yy = Math.min(top, y + cellHeight - 1); yy > y; yy--) {
                if (solid(c, yy)) return yy + 1;
            }
            return y + 1;
        }
        return minY;
    }

    private boolean solid(Column c, int y) {
        return !(density.skips && density.most(c, y) <= 0.0) && density.at(c, y) > 0.0;
    }

    private int asked(int x, int z) {
        //? if >=1.21.11 {
        /*final int bracket = Math.max(minY, Mth.floor(ask(askedPreliminary, x, 0, z)));
        *///?} else {
        int bracket = minY;
        for (int y = maxY - 1; y >= minY; y -= 8) {
            if (ask(askedPreliminary, x, y, z) > 0.390625) {
                bracket = y;
                break;
            }
        }
        //?}

        final int top = maxY - 1;
        int y = Math.floorDiv(Math.min(top, bracket + 24), cellHeight) * cellHeight;
        while (y + cellHeight <= top && ask(askedDensity, x, y, z) > 0.0) y += cellHeight;
        for (; y >= minY; y -= cellHeight) {
            if (!(ask(askedDensity, x, y, z) > 0.0)) continue;
            for (int yy = Math.min(top, y + cellHeight - 1); yy > y; yy--) {
                if (ask(askedDensity, x, yy, z) > 0.0) return yy + 1;
            }
            return y + 1;
        }
        return minY;
    }

    private double ask(DensityFunction f, int x, int y, int z) {
        point.x = x;
        point.y = y;
        point.z = z;
        return f.compute(point);
    }

    private record Checked(NoiseRouter router, boolean same) {
    }

    private static Checked checked;

    private static synchronized boolean same(SurfaceScan scan) {
        if (checked == null || checked.router() != scan.router) {
            checked = new Checked(scan.router, scan.sameAsAsked());
        }
        return checked.same();
    }

    private boolean sameAsAsked() {
        try {
            for (int i = 0; i < 32; i++) {
                final int step = i < 16 ? 397 : 4093, x = (i % 4 - 2) * step * 3 + i, z = (i / 4 % 4 - 2) * step * 2 - 3 * i;
                final int on = i % 2 == 0 ? cellWidth : 1;
                final int bx = Math.floorDiv(x, on) * on, bz = Math.floorDiv(z, on) * on;
                if (scan(bx, bz) != asked(bx, bz)) return differs("at " + bx + ", " + bz);
            }
            return true;
        } catch (RuntimeException e) {
            return differs(e.toString());
        }
    }

    private static boolean differs(String how) {
        com.mojang.logging.LogUtils.getLogger().warn("[Dynamic Waters] Height sampler: the terrain does not read the same "
                + "taken apart ({}); asking the terrain's own functions, which is slower.", how);
        return false;
    }

    private static final class Column {
        private int x, z;
        private boolean set;
        private final double[] flat;

        private final double[] kept;
        private int low = Integer.MAX_VALUE, high = -1;
        private Column c00, c10, c01, c11;
        private double fx, fz;

        private Column(int flats, int kept) {
            flat = new double[flats];
            this.kept = kept == 0 ? null : new double[kept];
            Arrays.fill(flat, UNKNOWN);
            if (kept != 0) Arrays.fill(this.kept, UNKNOWN);
        }

        private Column start(int x, int z, int levels) {
            this.x = x;
            this.z = z;
            set = true;
            Arrays.fill(flat, UNKNOWN);
            if (high >= low) {
                for (int row = 0; row < kept.length; row += levels) Arrays.fill(kept, row + low, row + high + 1, UNKNOWN);
                low = Integer.MAX_VALUE;
                high = -1;
            }
            return this;
        }

        private void keep(int row, int level, double v) {
            kept[row + level] = v;
            if (level < low) low = level;
            if (level > high) high = level;
        }
    }

    private Column column(int x, int z) {
        final Column c = column(x, z, here);
        if (c == here) quart = column(x & ~3, z & ~3, hereQuart);
        return c;
    }

    private Column column(int x, int z, Column between) {
        final int x0 = Math.floorDiv(x, cellWidth) * cellWidth, z0 = Math.floorDiv(z, cellWidth) * cellWidth;
        if (x == x0 && z == z0) return corner(x, z);
        between.c00 = corner(x0, z0);
        between.c10 = corner(x0 + cellWidth, z0);
        between.c01 = corner(x0, z0 + cellWidth);
        between.c11 = corner(x0 + cellWidth, z0 + cellWidth);
        between.fx = (x - x0) / (double) cellWidth;
        between.fz = (z - z0) / (double) cellWidth;
        return between.start(x, z, levels);
    }

    private Column corner(int x, int z) {
        final int i = Math.floorMod(x / cellWidth, CORNERS) + CORNERS * Math.floorMod(z / cellWidth, CORNERS);
        Column c = corners[i];
        if (c == null) corners[i] = c = new Column(flats, Math.max(1, rows * levels));
        return c.set && c.x == x && c.z == z ? c : c.start(x, z, levels);
    }

    private abstract static class Node {
        boolean costly;

        boolean skips;

        abstract double at(Column c, int y);

        double most(Column c, int y) {
            return at(c, y);
        }
    }

    private static final class Always extends Node {
        private final double value;

        private Always(double value) {
            this.value = value;
        }

        @Override
        double at(Column c, int y) {
            return value;
        }
    }

    private final class Asked extends Node {
        private final DensityFunction f;

        private Asked(DensityFunction f, boolean costly) {
            this.f = f;
            this.costly = costly;
        }

        @Override
        double at(Column c, int y) {
            return ask(f, c.x, y, c.z);
        }
    }

    private static final class Noise extends Node {
        private final DensityFunction.NoiseHolder noise;
        private final double xz, high;

        private Noise(DensityFunctions.Noise f) {
            noise = f.noise();
            xz = f.xzScale();
            high = f.yScale();
            costly = high != 0.0;
        }

        @Override
        double at(Column c, int y) {
            return noise.getValue((double) c.x * xz, (double) y * high, (double) c.z * xz);
        }
    }

    private static final class ShiftedNoise extends Node {
        private final DensityFunction.NoiseHolder noise;
        private final Node shiftX, shiftY, shiftZ;
        private final double xz, high;

        private ShiftedNoise(DensityFunctions.ShiftedNoise f, Node shiftX, Node shiftY, Node shiftZ, boolean costly) {
            noise = f.noise();
            xz = f.xzScale();
            high = f.yScale();
            this.shiftX = shiftX;
            this.shiftY = shiftY;
            this.shiftZ = shiftZ;
            this.costly = costly;
        }

        @Override
        double at(Column c, int y) {
            return noise.getValue((double) c.x * xz + shiftX.at(c, y), (double) y * high + shiftY.at(c, y),
                    (double) c.z * xz + shiftZ.at(c, y));
        }
    }

    private static final class Gradient extends Node {
        private final int fromY, toY;
        private final double from, to;

        private Gradient(DensityFunctions.YClampedGradient f) {
            fromY = f.fromY();
            toY = f.toY();
            from = f.fromValue();
            to = f.toValue();
        }

        @Override
        double at(Column c, int y) {
            return Mth.clampedMap((double) y, (double) fromY, (double) toY, from, to);
        }
    }

    private static final class Sum extends Node {
        private final Node a, b;

        private Sum(Node a, Node b) {
            this.a = a;
            this.b = b;
            costly = a.costly || b.costly;
            skips = a.skips || b.skips;
        }

        @Override
        double at(Column c, int y) {
            return a.at(c, y) + b.at(c, y);
        }

        @Override
        double most(Column c, int y) {
            return a.most(c, y) + b.most(c, y);
        }
    }

    private static final class Shifted extends Node {
        private final Node a;
        private final double by;

        private Shifted(Node a, double by) {
            this.a = a;
            this.by = by;
            costly = a.costly;
            skips = a.skips;
        }

        @Override
        double at(Column c, int y) {
            return a.at(c, y) + by;
        }

        @Override
        double most(Column c, int y) {
            return a.most(c, y) + by;
        }
    }

    private static final class Scaled extends Node {
        private final Node a;
        private final double by;

        private Scaled(Node a, double by) {
            this.a = a;
            this.by = by;
            costly = a.costly;
            skips = a.skips && by > 0.0;
        }

        @Override
        double at(Column c, int y) {
            return a.at(c, y) * by;
        }

        @Override
        double most(Column c, int y) {
            return skips ? a.most(c, y) * by : at(c, y);
        }
    }

    private static final class Product extends Node {
        private final Node a, b;

        private Product(Node a, Node b) {
            this.a = a;
            this.b = b;
            costly = a.costly || b.costly;
            skips = a.skips && !b.costly || b.skips && !a.costly;
        }

        @Override
        double at(Column c, int y) {
            if (a.costly && !b.costly) {
                final double w = b.at(c, y);
                return w == 0.0 ? 0.0 : a.at(c, y) * w;
            }
            final double v = a.at(c, y);
            return v == 0.0 ? 0.0 : v * b.at(c, y);
        }

        @Override
        double most(Column c, int y) {
            if (!skips) return at(c, y);
            final Node cheap = a.costly ? b : a, other = a.costly ? a : b;
            final double w = cheap.at(c, y);

            return w == 0.0 ? 0.0 : w > 0.0 ? other.most(c, y) * w : other.at(c, y) * w;
        }
    }

    private static final class Least extends Node {
        private final Node a, b;

        private final double under;

        private Least(Node a, Node b, double under) {
            this.a = a;
            this.b = b;
            this.under = under;
            costly = a.costly || b.costly;
            skips = a.skips || b.costly;
        }

        @Override
        double at(Column c, int y) {
            final double v = a.at(c, y);
            return v < under ? v : Math.min(v, b.at(c, y));
        }

        @Override
        double most(Column c, int y) {
            final double v = a.most(c, y);
            return b.costly ? v : Math.min(v, Math.max(b.at(c, y), under));
        }
    }

    private static final class Greatest extends Node {
        private final Node a, b;
        private final double over;

        private Greatest(Node a, Node b, double over) {
            this.a = a;
            this.b = b;
            this.over = over;
            costly = a.costly || b.costly;
            skips = a.skips || b.skips;
        }

        @Override
        double at(Column c, int y) {
            final double v = a.at(c, y);
            return v > over ? v : Math.max(v, b.at(c, y));
        }

        @Override
        double most(Column c, int y) {
            return skips ? Math.max(a.most(c, y), b.most(c, y)) : at(c, y);
        }
    }

    private static final class Clamped extends Node {
        private final Node a;
        private final double min, max;

        private Clamped(Node a, double min, double max) {
            this.a = a;
            this.min = min;
            this.max = max;
            costly = a.costly;
            skips = a.skips;
        }

        @Override
        double at(Column c, int y) {
            return Mth.clamp(a.at(c, y), min, max);
        }

        @Override
        double most(Column c, int y) {
            return Mth.clamp(a.most(c, y), min, max);
        }
    }

    private enum Shape {
        ABS, SQUARE, CUBE, HALF_NEGATIVE, QUARTER_NEGATIVE, INVERT, SQUEEZE;

        private static Shape of(String name) {
            for (Shape s : values()) if (s.name().equals(name)) return s;
            return null;
        }

        private boolean rises() {
            return this == CUBE || this == HALF_NEGATIVE || this == QUARTER_NEGATIVE || this == SQUEEZE;
        }

        private double of(double v) {
            return switch (this) {
                case ABS -> Math.abs(v);
                case SQUARE -> v * v;
                case CUBE -> v * v * v;
                case HALF_NEGATIVE -> v > 0.0 ? v : v * 0.5;
                case QUARTER_NEGATIVE -> v > 0.0 ? v : v * 0.25;
                case INVERT -> 1.0 / v;
                case SQUEEZE -> {
                    final double w = Mth.clamp(v, -1.0, 1.0);
                    yield w / 2.0 - w * w * w / 24.0;
                }
            };
        }
    }

    private static final class Shaped extends Node {
        private final Shape shape;
        private final Node a;

        private Shaped(Shape shape, Node a) {
            this.shape = shape;
            this.a = a;
            costly = a.costly;
            skips = a.skips && shape.rises();
        }

        @Override
        double at(Column c, int y) {
            return shape.of(a.at(c, y));
        }

        @Override
        double most(Column c, int y) {
            return skips ? shape.of(a.most(c, y)) : at(c, y);
        }
    }

    private static final class Choice extends Node {
        private final Node input, in, out;
        private final double min, max;

        private Choice(Node input, double min, double max, Node in, Node out) {
            this.input = input;
            this.min = min;
            this.max = max;
            this.in = in;
            this.out = out;
            costly = input.costly || in.costly || out.costly;
            skips = in.skips || out.skips;
        }

        @Override
        double at(Column c, int y) {
            final double v = input.at(c, y);
            return v >= min && v < max ? in.at(c, y) : out.at(c, y);
        }

        @Override
        double most(Column c, int y) {
            final double v = input.at(c, y);
            return v >= min && v < max ? in.most(c, y) : out.most(c, y);
        }
    }

    private static final class Curve extends Node {
        private final Node along;
        private final float[] locations, derivatives;
        private final Curve[] values;
        private final float number;

        private Curve(float number) {
            this(null, null, null, null, number);
        }

        private Curve(Node along, float[] locations, Curve[] values, float[] derivatives, float number) {
            this.along = along;
            this.locations = locations;
            this.values = values;
            this.derivatives = derivatives;
            this.number = number;
            if (along != null) {
                costly = along.costly;
                for (Curve v : values) costly |= v.costly;
            }
        }

        @Override
        double at(Column c, int y) {
            return (double) value(c, y);
        }

        private float value(Column c, int y) {
            if (along == null) return number;
            final float f = (float) along.at(c, y);
            int from = 0;
            for (int n = locations.length; n > 0; ) {
                final int half = n / 2, k = from + half;
                if (f < locations[k]) {
                    n = half;
                } else {
                    from = k + 1;
                    n -= half + 1;
                }
            }
            final int i = from - 1, last = locations.length - 1;
            if (i < 0) return beyond(f, values[0].value(c, y), 0);
            if (i == last) return beyond(f, values[last].value(c, y), last);
            final float x0 = locations[i], x1 = locations[i + 1], t = (f - x0) / (x1 - x0);
            final float d0 = derivatives[i], d1 = derivatives[i + 1];
            final float v0 = values[i].value(c, y), v1 = values[i + 1].value(c, y);
            final float p = d0 * (x1 - x0) - (v1 - v0), q = -d1 * (x1 - x0) + (v1 - v0);
            return Mth.lerp(t, v0, v1) + t * (1.0F - t) * Mth.lerp(t, p, q);
        }

        private float beyond(float f, float value, int i) {
            final float d = derivatives[i];
            return d == 0.0F ? value : value + d * (f - locations[i]);
        }
    }

    private final class Flat extends Node {
        private final Node of;
        private final int slot = flats++;

        private Flat(Node of) {
            this.of = of;
        }

        @Override
        double at(Column c, int y) {
            double v = c.flat[slot];
            if (v != v) c.flat[slot] = v = of.at(c == here ? quart : c, 0);
            return v;
        }
    }

    private final class Once extends Node {
        private final Node of;
        private final int slot = flats++;

        private Once(Node of) {
            this.of = of;
        }

        @Override
        double at(Column c, int y) {
            double v = c.flat[slot];
            if (v != v) c.flat[slot] = v = of.at(c, y);
            return v;
        }
    }

    private final class Table extends Node {
        private final Node of;
        private final double[] values = new double[levels * cellHeight];

        private Table(Node of) {
            this.of = of;
            Arrays.fill(values, UNKNOWN);
        }

        @Override
        double at(Column c, int y) {
            final int i = y - base;
            if (i < 0 || i >= values.length) return of.at(c, y);
            double v = values[i];
            if (v != v) values[i] = v = of.at(c, y);
            return v;
        }
    }

    private final class Kept extends Node {
        private final Node of;
        private final int row = levels * rows++;
        private boolean known;
        private int x, y, z;
        private double value;

        private Kept(Node of) {
            this.of = of;
            costly = of.costly;
            skips = of.skips;
        }

        @Override
        double at(Column c, int y) {
            if (c.kept != null) {
                final int level = Math.floorDiv(y - base, cellHeight);
                if (level >= 0 && level < levels && base + level * cellHeight == y) {
                    double v = c.kept[row + level];
                    if (v != v) c.keep(row, level, v = of.at(c, y));
                    return v;
                }
            }
            if (!known || x != c.x || this.y != y || z != c.z) {
                value = of.at(c, y);
                x = c.x;
                this.y = y;
                z = c.z;
                known = true;
            }
            return value;
        }

        @Override
        double most(Column c, int y) {
            return skips ? of.most(c, y) : at(c, y);
        }
    }

    private final class Cell extends Node {
        private final Node of;
        private final int row = levels * rows++;

        private Cell(Node of) {
            this.of = of;
            costly = of.costly;
            skips = of.skips;
        }

        private double corner(Column c, int level) {
            if (level < 0 || level >= levels) return of.at(c, base + level * cellHeight);
            double v = c.kept[row + level];
            if (v != v) c.keep(row, level, v = of.at(c, base + level * cellHeight));
            return v;
        }

        @Override
        double at(Column c, int y) {
            final int level = Math.floorDiv(y - base, cellHeight), over = y - base - level * cellHeight;
            if (c.kept != null) {
                final double v = corner(c, level);
                return over == 0 ? v : Mth.lerp(over / (double) cellHeight, v, corner(c, level + 1));
            }
            if (over == 0) {
                return Mth.lerp(c.fz, Mth.lerp(c.fx, corner(c.c00, level), corner(c.c10, level)),
                        Mth.lerp(c.fx, corner(c.c01, level), corner(c.c11, level)));
            }
            return Mth.lerp3(c.fx, over / (double) cellHeight, c.fz,
                    corner(c.c00, level), corner(c.c10, level), corner(c.c00, level + 1), corner(c.c10, level + 1),
                    corner(c.c01, level), corner(c.c11, level), corner(c.c01, level + 1), corner(c.c11, level + 1));
        }

        private double mostAt(Column c, int level) {
            if (level < 0 || level >= levels) return of.most(c, base + level * cellHeight);
            final double v = c.kept[row + level];
            return v != v ? of.most(c, base + level * cellHeight) : v;
        }

        @Override
        double most(Column c, int y) {
            if (!skips) return at(c, y);
            final int level = Math.floorDiv(y - base, cellHeight);

            if (base + level * cellHeight != y) return at(c, y);
            if (c.kept != null) return mostAt(c, level);
            final double m = Math.max(Math.max(mostAt(c.c00, level), mostAt(c.c10, level)),
                    Math.max(mostAt(c.c01, level), mostAt(c.c11, level)));

            return m > 0.0 ? m + 1.0E-9 : Math.min(0.0, m + 1.0E-9);
        }
    }

    private DensityFunction plain(DensityFunction f) {
        while (true) {
            if (f instanceof PointMemo.Remembered r) {
                f = r.wrapped();
            } else if (f instanceof DensityFunctions.HolderHolder h) {
                f = h.function().value();
            } else if (f instanceof DensityFunctions.MarkerOrMarked m) {
                f = m.wrapped();
            } else if (f instanceof DensityFunctions.MulOrAdd m && m.argument() == (multiplies(m) ? 1.0 : 0.0)) {
                f = m.input();
            } else if (f instanceof DensityFunctions.RangeChoice c && dependence(c.input()) == 0) {
                final double v = ask(c.input(), 0, 0, 0);
                f = v >= c.minInclusive() && v < c.maxExclusive() ? c.whenInRange() : c.whenOutOfRange();
            //? if <1.21.11 {
            } else if (f instanceof DensityFunctions.BlendDensity b) {
                f = b.input();
            //?}
            } else {
                return f;
            }
        }
    }

    private static boolean multiplies(DensityFunctions.MulOrAdd f) {
        final Enum<?> type = f.specificType();
        return type.name().equals("MUL");
    }

    private int dependence(DensityFunction g) {
        final DensityFunction f = plain(g);
        final Integer known = dependence.get(f);
        if (known != null) return known;
        int d;
        if (f instanceof DensityFunctions.Constant || f == DensityFunctions.blendAlpha() || f == DensityFunctions.blendOffset()) {
            d = 0;
        } else if (f instanceof FlatCached || f instanceof ColumnCached || f instanceof DensityFunctions.ShiftA
                || f instanceof DensityFunctions.ShiftB || f instanceof DensityFunctions.EndIslandDensityFunction) {
            d = PLACE;
        } else if (f instanceof DensityFunctions.YClampedGradient) {
            d = HEIGHT;
        } else if (f instanceof DensityFunctions.Noise n) {
            d = n.yScale() == 0.0 ? PLACE : PLACE | HEIGHT;
        //? if >=1.21.11 {
        /*} else if (f instanceof DensityFunctions.FindTopSurface) {
            d = PLACE;
        *///?}
        } else if (nothing(f)) {
            d = 0;
        } else {
            final DensityFunction[] parts = parts(f);
            if (parts == null) {
                d = PLACE | HEIGHT;
            } else {
                d = 0;
                if (f instanceof DensityFunctions.ShiftedNoise n) d = n.yScale() == 0.0 ? PLACE : PLACE | HEIGHT;
                for (DensityFunction part : parts) d |= dependence(part);
            }
        }
        dependence.put(f, d);
        return d;
    }

    private boolean nothing(DensityFunction f) {
        if (f instanceof DensityFunctions.MulOrAdd m) return multiplies(m) && m.argument() == 0.0;
        if (!(f instanceof DensityFunctions.Ap2 a) || !type(a).equals("MUL")) return false;
        return dependence(a.argument1()) == 0 && ask(a.argument1(), 0, 0, 0) == 0.0
                || dependence(a.argument2()) == 0 && ask(a.argument2(), 0, 0, 0) == 0.0;
    }

    private static String type(DensityFunctions.Ap2 f) {
        final Enum<?> type = f.type();
        return type.name();
    }

    private static Shape shape(DensityFunctions.Mapped f) {
        final Enum<?> type = f.type();
        return Shape.of(type.name());
    }

    private static DensityFunction[] parts(DensityFunction f) {
        if (f instanceof FlatCached c) return new DensityFunction[] {c.wrapped};
        if (f instanceof ColumnCached c) return new DensityFunction[] {c.wrapped};
        if (f instanceof CellInterpolated c) return new DensityFunction[] {c.wrapped};
        if (f instanceof DensityFunctions.MulOrAdd m) return new DensityFunction[] {m.input()};
        if (f instanceof DensityFunctions.Ap2 a) return new DensityFunction[] {a.argument1(), a.argument2()};
        if (f instanceof DensityFunctions.Mapped m && shape(m) != null) return new DensityFunction[] {m.input()};
        if (f instanceof DensityFunctions.Clamp c) return new DensityFunction[] {c.input()};
        if (f instanceof DensityFunctions.RangeChoice c) {
            return new DensityFunction[] {c.input(), c.whenInRange(), c.whenOutOfRange()};
        }
        if (f instanceof DensityFunctions.ShiftedNoise s) return new DensityFunction[] {s.shiftX(), s.shiftY(), s.shiftZ()};
        //? if >=1.21.11 {
        /*if (f instanceof DensityFunctions.FindTopSurface t) return new DensityFunction[] {t.density(), t.upperBound()};
        *///?}
        if (f instanceof DensityFunctions.Spline s) {
            final java.util.ArrayList<DensityFunction> along = new java.util.ArrayList<>();
            return coordinates(s.spline(), along) ? along.toArray(new DensityFunction[0]) : null;
        }
        return null;
    }

    @SuppressWarnings("rawtypes")
    private static boolean coordinates(CubicSpline spline, List<DensityFunction> along) {
        if (spline instanceof CubicSpline.Constant) return true;
        if (!(spline instanceof CubicSpline.Multipoint m)) return false;
        along.add(coordinate(m));
        for (Object v : m.values()) if (!coordinates((CubicSpline) v, along)) return false;
        return true;
    }

    @SuppressWarnings("rawtypes")
    private static DensityFunction coordinate(CubicSpline.Multipoint m) {
        final Object along = m.coordinate();
        //? if >=26.2 {
        /*return ((DensityFunctions.Spline.Coordinate) along).function();
        *///?} else {
        return ((DensityFunctions.Spline.Coordinate) along).function().value();
        //?}
    }

    private void count(DensityFunction g) {
        final DensityFunction f = plain(g);
        if (uses.merge(f, 1, Integer::sum) > 1 || dependence(f) == 0) return;
        final DensityFunction[] parts = parts(f);
        if (parts != null) for (DensityFunction part : parts) count(part);
    }

    private Node part(DensityFunction g, int within) {
        final DensityFunction f = plain(g);
        final Node n = node(f);
        final int d = dependence(f);
        final boolean shared = uses.getOrDefault(f, 1) > 1;
        if (n instanceof Always || n instanceof Flat || n instanceof Once || n instanceof Cell) return n;
        if (d == PLACE) return shared || within != PLACE ? wrapped.computeIfAbsent(n, Once::new) : n;
        if (d == HEIGHT) return shared || within != HEIGHT ? wrapped.computeIfAbsent(n, Table::new) : n;
        return shared ? kept(n) : n;
    }

    private Node kept(Node n) {
        return n.costly && !(n instanceof Kept) && !(n instanceof Cell) ? wrapped.computeIfAbsent(n, Kept::new) : n;
    }

    private Node node(DensityFunction f) {
        final Node known = nodes.get(f);
        if (known != null) return known;
        final Node n = make(f, dependence(f));
        nodes.put(f, n);
        return n;
    }

    private Node make(DensityFunction f, int d) {
        if (d == 0) return new Always(ask(f, 0, 0, 0));
        if (f instanceof FlatCached c) return new Flat(part(c.wrapped, PLACE));
        if (f instanceof ColumnCached c) return new Once(part(c.wrapped, PLACE));
        if (f instanceof CellInterpolated c) return new Cell(part(c.wrapped, d));
        if (f instanceof DensityFunctions.YClampedGradient g) return new Gradient(g);
        if (f instanceof DensityFunctions.Noise n) return new Noise(n);
        if (f instanceof DensityFunctions.ShiftedNoise s) {
            return new ShiftedNoise(s, part(s.shiftX(), d), part(s.shiftY(), d), part(s.shiftZ(), d), d == (PLACE | HEIGHT));
        }
        if (f instanceof DensityFunctions.MulOrAdd m) {
            final Node a = part(m.input(), d);
            return multiplies(m) ? new Scaled(a, m.argument()) : new Shifted(a, m.argument());
        }
        if (f instanceof DensityFunctions.Ap2 a) return two(a, part(a.argument1(), d), part(a.argument2(), d));
        if (f instanceof DensityFunctions.Mapped m && shape(m) != null) return new Shaped(shape(m), part(m.input(), d));
        if (f instanceof DensityFunctions.Clamp c) return new Clamped(part(c.input(), d), c.minValue(), c.maxValue());
        if (f instanceof DensityFunctions.RangeChoice c) {
            Node input = part(c.input(), d);
            final Node in = part(c.whenInRange(), d), out = part(c.whenOutOfRange(), d);
            if (in.skips || out.skips) input = kept(input);
            return new Choice(input, c.minInclusive(), c.maxExclusive(), in, out);
        }
        //? if >=1.21.11 {
        /*if (f instanceof DensityFunctions.FindTopSurface t) {
            return new Top(part(t.density(), PLACE | HEIGHT), part(t.upperBound(), PLACE), t.lowerBound(), t.cellHeight());
        }
        *///?}
        if (f instanceof DensityFunctions.Spline s && parts(f) != null) return curve(s.spline(), d);
        return new Asked(f, d == (PLACE | HEIGHT));
    }

    private Node two(DensityFunctions.Ap2 f, Node a, Node b) {
        final boolean twice = a.skips || b.skips;
        switch (type(f)) {
            case "ADD":
                if (a instanceof Always k) return new Shifted(b, k.value);
                if (b instanceof Always k) return new Shifted(a, k.value);
                return twice ? new Sum(a.skips ? a : kept(a), b.skips ? b : kept(b)) : new Sum(a, b);
            case "MUL":
                if (a instanceof Always k) return new Scaled(b, k.value);
                if (b instanceof Always k) return new Scaled(a, k.value);
                return new Product(a, b);
            case "MIN":
                return new Least(b.costly && !a.skips ? kept(a) : a, b, f.argument2().minValue());
            case "MAX":
                return twice ? new Greatest(a.skips ? a : kept(a), b.skips ? b : kept(b), f.argument2().maxValue())
                        : new Greatest(a, b, f.argument2().maxValue());
            default:
                return new Asked(f, true);
        }
    }

    @SuppressWarnings("rawtypes")
    private Curve curve(CubicSpline spline, int d) {
        if (spline instanceof CubicSpline.Constant k) return new Curve(k.value());
        final CubicSpline.Multipoint m = (CubicSpline.Multipoint) spline;
        final Curve[] values = new Curve[m.values().size()];
        for (int i = 0; i < values.length; i++) values[i] = curve((CubicSpline) m.values().get(i), d);
        return new Curve(part(coordinate(m), d), m.locations(), values, m.derivatives(), 0.0F);
    }

    //? if >=1.21.11 {
    /*    private static final class Top extends Node {
        private final Node density, upper;
        private final int lower, step;

        private Top(Node density, Node upper, int lower, int step) {
            this.density = density;
            this.upper = upper;
            this.lower = lower;
            this.step = step;
        }

        @Override
        double at(Column c, int y) {
            final int top = Mth.floor(upper.at(c, y) / (double) step) * step;
            if (top <= lower) return lower;
            for (int at = top; at >= lower; at -= step) if (density.at(c, at) > 0.0) return at;
            return lower;
        }
    }
    *///?}

    private static final class Point implements DensityFunction.FunctionContext {
        private int x, y, z;

        @Override
        public int blockX() {
            return x;
        }

        @Override
        public int blockY() {
            return y;
        }

        @Override
        public int blockZ() {
            return z;
        }
    }

    private static DensityFunction rebuild(DensityFunction df, boolean interpolate, int cellWidth, int cellHeight,
            Map<DensityFunction, DensityFunction> one, int[] rebuilt) {
        try {
            return df.mapAll(f -> {
                if (!interpolate && f instanceof DensityFunctions.MarkerOrMarked marker && name(marker).equals("Interpolated")) {
                    return marker.wrapped();
                }
                return one.computeIfAbsent(f, g -> {
                    if (g instanceof DensityFunctions.HolderHolder holder) return holder.function().value();
                    if (!(g instanceof DensityFunctions.MarkerOrMarked marker)) return g;
                    switch (name(marker)) {
                        case "Interpolated":
                            rebuilt[0]++;
                            return new CellInterpolated(marker.wrapped(), cellWidth, cellHeight);
                        case "FlatCache":
                            rebuilt[1]++;
                            return new FlatCached(marker.wrapped());
                        case "Cache2D":
                            rebuilt[2]++;
                            return new ColumnCached(marker.wrapped());
                        default:
                            return new PointMemo.Remembered(marker.wrapped());
                    }
                });
            });
        } catch (RuntimeException unmappable) {
            return df;
        }
    }

    private static String name(DensityFunctions.MarkerOrMarked marker) {
        final Enum<?> type = marker.type();
        return type.name();
    }

    private static final java.util.concurrent.atomic.AtomicReference<NoiseRouter> LOGGED = new java.util.concurrent.atomic.AtomicReference<>();

    private static void logOnce(NoiseRouter router, int[] rebuilt) {
        final NoiseRouter prev = LOGGED.get();
        if (prev == router || !LOGGED.compareAndSet(prev, router)) return;
        if (rebuilt[0] + rebuilt[1] > 0) {
            com.mojang.logging.LogUtils.getLogger().info(
                    "[Dynamic Waters] Height sampler: terrain rebuilt as the chunk generator builds it ({} interpolated, {} flat_cache, {} cache_2d).",
                    rebuilt[0], rebuilt[1], rebuilt[2]);
        } else {
            com.mojang.logging.LogUtils.getLogger().warn(
                    "[Dynamic Waters] Height sampler: no interpolated/flat_cache markers in the terrain ({}) - mountain river heights may be off.",
                    router.finalDensity().getClass().getName());
        }
    }

    private abstract static class Marked implements DensityFunction {
        final DensityFunction wrapped;

        private Marked(DensityFunction wrapped) {
            this.wrapped = wrapped;
        }

        abstract Marked around(DensityFunction other);

        @Override
        public void fillArray(double[] out, ContextProvider provider) {
            provider.fillAllDirectly(out, this);
        }

        //? if >=26.2 {
        /*@Override
        public DensityFunction mapChildren(Visitor visitor) {
            return around(visitor.apply(wrapped));
        }
        *///?} else {
        @Override
        public DensityFunction mapAll(Visitor visitor) {
            return visitor.apply(around(wrapped.mapAll(visitor)));
        }
        //?}

        @Override
        public double minValue() {
            return wrapped.minValue();
        }

        @Override
        public double maxValue() {
            return wrapped.maxValue();
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {
            return KeyDispatchDataCodec.of(com.mojang.serialization.MapCodec.unit(this));
        }
    }

    private static final class ColumnCached extends Marked {
        private int lastX = Integer.MIN_VALUE, lastZ;
        private double lastValue;

        private ColumnCached(DensityFunction wrapped) {
            super(wrapped);
        }

        @Override
        Marked around(DensityFunction other) {
            return new ColumnCached(other);
        }

        @Override
        public double compute(FunctionContext ctx) {
            final int x = ctx.blockX(), z = ctx.blockZ();
            if (x != lastX || z != lastZ) {
                lastValue = wrapped.compute(ctx);
                lastX = x;
                lastZ = z;
            }
            return lastValue;
        }
    }

    private static final class FlatCached extends Marked {
        private int lastX = Integer.MIN_VALUE, lastZ;
        private double lastValue;

        private FlatCached(DensityFunction wrapped) {
            super(wrapped);
        }

        @Override
        Marked around(DensityFunction other) {
            return new FlatCached(other);
        }

        @Override
        public double compute(FunctionContext ctx) {
            final int x = ctx.blockX() & ~3, z = ctx.blockZ() & ~3;
            if (x != lastX || z != lastZ) {
                lastValue = wrapped.compute(new DensityFunction.SinglePointContext(x, 0, z));
                lastX = x;
                lastZ = z;
            }
            return lastValue;
        }
    }

    private static final int CORNER_SLOTS = 1 << 12;

    private static final class CellInterpolated extends Marked {
        private final int cellWidth, cellHeight;
        private long[] cornerKey;
        private double[] cornerValue;

        private CellInterpolated(DensityFunction wrapped, int cellWidth, int cellHeight) {
            super(wrapped);
            this.cellWidth = cellWidth;
            this.cellHeight = cellHeight;
        }

        @Override
        Marked around(DensityFunction other) {
            return new CellInterpolated(other, cellWidth, cellHeight);
        }

        private double at(int x, int y, int z) {
            if (cornerKey == null) {
                cornerKey = new long[CORNER_SLOTS];
                cornerValue = new double[CORNER_SLOTS];

                Arrays.fill(cornerKey, Long.MIN_VALUE);
            }
            final long key = ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
            final int slot = (int) (it.unimi.dsi.fastutil.HashCommon.mix(key) & (CORNER_SLOTS - 1));
            if (cornerKey[slot] == key) return cornerValue[slot];
            final double v = wrapped.compute(new DensityFunction.SinglePointContext(x, y, z));
            cornerKey[slot] = key;
            cornerValue[slot] = v;
            return v;
        }

        @Override
        public double compute(FunctionContext ctx) {
            final int x = ctx.blockX(), y = ctx.blockY(), z = ctx.blockZ();
            final int x0 = Math.floorDiv(x, cellWidth) * cellWidth;
            final int y0 = Math.floorDiv(y, cellHeight) * cellHeight;
            final int z0 = Math.floorDiv(z, cellWidth) * cellWidth;
            final double fy = (y - y0) / (double) cellHeight;

            if (x == x0 && z == z0) return Mth.lerp(fy, at(x0, y0, z0), at(x0, y0 + cellHeight, z0));
            final double fx = (x - x0) / (double) cellWidth, fz = (z - z0) / (double) cellWidth;
            final int x1 = x0 + cellWidth, y1 = y0 + cellHeight, z1 = z0 + cellWidth;
            return Mth.lerp3(fx, fy, fz,
                    at(x0, y0, z0), at(x1, y0, z0), at(x0, y1, z0), at(x1, y1, z0),
                    at(x0, y0, z1), at(x1, y0, z1), at(x0, y1, z1), at(x1, y1, z1));
        }
    }
}
