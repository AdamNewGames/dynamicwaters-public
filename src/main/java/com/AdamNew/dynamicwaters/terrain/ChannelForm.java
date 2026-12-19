package com.AdamNew.dynamicwaters.terrain;

import net.minecraft.util.Mth;

public final class ChannelForm {
    static final double BEND_SKEW = 0.18;

    static final double BEND_SCOUR = 1.0;

    static final double BAR_SKEW = 0.08;
    static final double BAR_FROM = 0.3;

    static final double SLOPE_WIDTH = 0.15;
    static final double STEEP_SLOPE = 0.12;

    static final double PINCH_WIDTH = 0.09;

    static final double GORGE_NARROW_FROM = 8.0;
    static final double GORGE_NARROW_TO = 40.0;
    static final double GORGE_NARROW_MIN = 0.6;

    static final double WIDTH_SMOOTH = 2.0;
    static final double WIDTH_SMOOTH_LEAST = 6.0;

    private ChannelForm() {
    }

    public static double bendSkew(double curvature, double halfWidth) {
        final double b = Math.abs(curvature) * halfWidth;
        if (b <= 0.0 || b >= 1.0) return 0.0;
        return -Math.signum(curvature) * BEND_SKEW * Math.sin(Math.PI * b);
    }

    public static double bedDepth(double side, double skew) {
        final double s = Mth.clamp(side, -1.0, 1.0);
        final double u = (s - skew) / (1.0 - skew * s);
        return (1.0 + BEND_SCOUR * Math.abs(skew)) * (1.0 - u * u);
    }

    public static boolean onBar(double side, double skew) {
        return Math.abs(skew) >= BAR_SKEW && side * Math.signum(skew) < -BAR_FROM;
    }

    public static double slopeWidth(double slope) {
        return Mth.lerp(Mth.clamp(slope / STEEP_SLOPE, 0.0, 1.0), 1.0 + SLOPE_WIDTH, 1.0 - SLOPE_WIDTH);
    }

    public static double pinchWidth(double pinch) {
        return 1.0 + PINCH_WIDTH * pinch;
    }

    public static double gorgeWidth(double gorge) {
        if (gorge <= GORGE_NARROW_FROM) return 1.0;
        return 1.0 - (1.0 - GORGE_NARROW_MIN)
                * Math.min(1.0, (gorge - GORGE_NARROW_FROM) / (GORGE_NARROW_TO - GORGE_NARROW_FROM));
    }

    public static double[] widthForm(double[] xs, double[] zs, int[] ys, int[] terrainYs, double[] widths, int n) {
        final double[] form = new double[Math.max(0, n)];
        if (n <= 0) return form;
        final double[] s = new double[n];
        for (int i = 1; i < n; i++) s[i] = s[i - 1] + Math.sqrt((xs[i] - xs[i - 1]) * (xs[i] - xs[i - 1])
                + (zs[i] - zs[i - 1]) * (zs[i] - zs[i - 1]));
        final double[] gorge = new double[n];
        for (int i = 0; i < n; i++) gorge[i] = gorgeWidth(terrainYs[i] - ys[i]);
        for (int j = 0; j < n; j++) {
            final double sigma = Math.max(WIDTH_SMOOTH_LEAST, WIDTH_SMOOTH * widths[j]);
            final double reach = 2.5 * sigma, inv = 0.5 / (sigma * sigma);
            int lo = j, hi = j;
            while (lo > 0 && s[j] - s[lo - 1] <= reach) lo--;
            while (hi < n - 1 && s[hi + 1] - s[j] <= reach) hi++;
            double g = 0.0, gw = 0.0, rise = 0.0, run = 0.0;
            for (int k = lo; k <= hi; k++) {
                final double d = s[k] - s[j];
                final double w = Math.exp(-d * d * inv);
                g += w * gorge[k];
                gw += w;
                if (k < hi) {
                    final double m = 0.5 * (s[k] + s[k + 1]) - s[j];
                    final double ws = Math.exp(-m * m * inv);
                    rise += ws * Math.max(0, ys[k + 1] - ys[k]);
                    run += ws * (s[k + 1] - s[k]);
                }
            }
            form[j] = g / gw * slopeWidth(run > 1.0E-6 ? rise / run : 0.0);
        }
        return form;
    }

    public static double bankRise(double d, double h, double reach, double talus) {
        if (d <= 0.0) return 0.0;
        final double t = Math.min(1.0, d / reach);
        final double rest = Math.max(0.0, h - reach * talus);
        return d * talus + (talus == 1.0 ? rest * t * t * t : rest * Math.pow(t, 2.0 + Math.sqrt(talus)));
    }

    public static double leveeFall(double d, double depth, double reach, double talus) {
        if (d <= 0.0) return 0.0;
        final double t = Math.min(1.0, d / reach);
        return d * talus + Math.max(0.0, depth - reach * talus) * t * t;
    }
}
