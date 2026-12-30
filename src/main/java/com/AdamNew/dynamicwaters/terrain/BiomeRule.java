package com.AdamNew.dynamicwaters.terrain;

import java.util.List;

public interface BiomeRule {
    List<String> biomes();

    String text();

    static List<String> biomesOf(String text) {
        final int arrow = text.indexOf("->");
        if (arrow < 0) return List.of();
        return java.util.Arrays.stream(text.substring(0, arrow).trim().split("\\s+")).filter(b -> !b.isEmpty()).toList();
    }
}
