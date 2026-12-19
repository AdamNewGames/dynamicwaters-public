package com.AdamNew.dynamicwaters;

public final class RiverBiomeColumns {
    public static final Object NONE = new Object();

    private static final int SIDE = 16, SIZE = SIDE * SIDE;
    private static final ThreadLocal<RiverBiomeColumns> OWN = ThreadLocal.withInitial(RiverBiomeColumns::new);

    private final Object[] sources = new Object[SIZE], samplers = new Object[SIZE], answers = new Object[SIZE];
    private final int[] xs = new int[SIZE], zs = new int[SIZE], clears = new int[SIZE], tops = new int[SIZE];

    private RiverBiomeColumns() {
    }

    public static RiverBiomeColumns get() {
        return OWN.get();
    }

    private static int slot(int qx, int qz) {
        return (qx & (SIDE - 1)) * SIDE + (qz & (SIDE - 1));
    }

    public Object find(Object source, Object sampler, int qx, int qz) {
        final int i = slot(qx, qz);
        return answers[i] != null && sources[i] == source && samplers[i] == sampler && xs[i] == qx && zs[i] == qz
                && clears[i] == MainRivers.clears() ? answers[i] : null;
    }

    public int top(int qx, int qz) {
        return tops[slot(qx, qz)];
    }

    public void keep(Object source, Object sampler, int qx, int qz, int clearsThen, Object answer, int top) {
        final int i = slot(qx, qz);
        sources[i] = source;
        samplers[i] = sampler;
        xs[i] = qx;
        zs[i] = qz;
        clears[i] = clearsThen;
        answers[i] = answer;
        tops[i] = top;
    }
}
