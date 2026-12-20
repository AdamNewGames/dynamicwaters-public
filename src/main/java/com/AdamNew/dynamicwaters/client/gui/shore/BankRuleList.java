package com.AdamNew.dynamicwaters.client.gui.shore;

import com.AdamNew.dynamicwaters.Config;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;
import java.util.function.Supplier;

enum BankRuleList {
    PLANTS("plants", "minecraft:tall_grass"),
    LEAVES("leaves", null),
    WATER_EDGE("waterEdge", "minecraft:small_dripleaf"),
    SPRAY_GROUND("sprayGround", "minecraft:moss_block"),
    SPRAY_PLANTS("sprayPlants", "minecraft:fern"),
    SPRAY_WALLS("sprayWalls", "minecraft:vine");

    private static final BankRuleList[] BANKS = {PLANTS, WATER_EDGE, LEAVES}, SPRAY = {SPRAY_GROUND, SPRAY_PLANTS, SPRAY_WALLS};

    private final String key;

    final String first;

    BankRuleList(String key, String first) {
        this.key = key;
        this.first = first;
    }

    boolean weighted() {
        return this != LEAVES;
    }

    boolean spray() {
        return ordinal() >= SPRAY_GROUND.ordinal();
    }

    boolean keeps() {
        return spray() || this == WATER_EDGE;
    }

    BankRuleList[] together() {
        return spray() ? SPRAY : BANKS;
    }

    ModConfigSpec.ConfigValue<List<? extends String>> value() {
        return switch (this) {
            case PLANTS -> Config.RIVERBANK_PLANT_MIXES;
            case LEAVES -> Config.RIVERBANK_BUSH_LEAVES;
            case WATER_EDGE -> Config.RIVERBANK_WATER_EDGE_PLANTS;
            case SPRAY_GROUND -> Config.WATERFALL_SPRAY_GROUND;
            case SPRAY_PLANTS -> Config.WATERFALL_SPRAY_PLANTS;
            case SPRAY_WALLS -> Config.WATERFALL_SPRAY_WALLS;
        };
    }

    String tab() {
        return "dynamicwaters.gui.bankRules.tab." + key;
    }

    String empty() {
        return "dynamicwaters.gui.bankRules.empty." + key;
    }

    String title() {
        return spray() ? "dynamicwaters.gui.sprayRules.title" : "dynamicwaters.gui.bankRules.title";
    }

    Supplier<List<Block>> blocks() {
        return this == SPRAY_GROUND ? BlockSwatch::dressable : this == SPRAY_WALLS ? BlockSwatch::hanging : BlockSwatch::plantable;
    }
}
