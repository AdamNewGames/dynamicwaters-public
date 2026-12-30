package com.AdamNew.dynamicwaters.client.gui.water;

import com.AdamNew.dynamicwaters.Config;
import com.AdamNew.dynamicwaters.RiverBiomeRules;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class RiverBiomesScreen extends BiomeRulesScreen<RiverBiomeRules.Rule> {
    public RiverBiomesScreen(Screen parent) {
        super(parent, "dynamicwaters.gui.riverBiomes", Config.RIVER_BIOMES, RiverBiomeRules.Rule::parse);
    }

    @Override
    Screen editor(int index, String biomes, RiverBiomeRules.Rule rule) {
        return new RiverBiomeEditScreen(this, index, biomes, rule == null ? "" : rule.river());
    }

    @Override
    Component says(RiverBiomeRules.Rule rule) {
        return Component.translatable("dynamicwaters.gui.riverBiomes.says", rule.river());
    }
}
