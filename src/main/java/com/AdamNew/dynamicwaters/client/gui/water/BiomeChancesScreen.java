package com.AdamNew.dynamicwaters.client.gui.water;

import com.AdamNew.dynamicwaters.Config;
import com.AdamNew.dynamicwaters.terrain.RiverChance;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class BiomeChancesScreen extends BiomeRulesScreen<RiverChance.Rule> {
    public BiomeChancesScreen(Screen parent) {
        super(parent, "dynamicwaters.gui.biomeChances", Config.BIOME_WATER_CHANCE, RiverChance.Rule::parse);
    }

    @Override
    Screen editor(int index, String biomes, RiverChance.Rule rule) {
        return new BiomeChanceEditScreen(this, index, biomes, rule == null ? new float[] { 1.0f, 1.0f, 1.0f } : rule.chances().clone());
    }

    @Override
    Component says(RiverChance.Rule rule) {
        final float[] chances = rule.chances();
        return Component.translatable("dynamicwaters.gui.biomeChances.says", percent(chances[0]), percent(chances[1]),
                percent(chances[2]));
    }

    static String percent(float chance) {
        return Math.round(chance * 100.0f) + "%";
    }
}
