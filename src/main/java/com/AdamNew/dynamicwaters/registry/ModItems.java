package com.AdamNew.dynamicwaters.registry;

import com.AdamNew.dynamicwaters.item.FlowWandItem;
import com.AdamNew.dynamicwaters.platform.Registrar;
import java.util.function.Supplier;
import net.minecraft.world.item.Item;
import net.minecraft.core.registries.Registries;

public class ModItems {
    public static final Registrar<Item> ITEMS = Registrar.create(Registries.ITEM);

    public static final Supplier<Item> FLOW_WAND = ITEMS.register("flow_wand",
            () -> new FlowWandItem(named(new Item.Properties().stacksTo(1), "flow_wand")));

    private static Item.Properties named(Item.Properties properties, String name) {
        //? if >=1.21.2 {
        /*return properties.setId(net.minecraft.resources.ResourceKey.create(Registries.ITEM,
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.AdamNew.dynamicwaters.DynamicWaters.MODID, name)));
        *///?} else {
        return properties;
        //?}
    }
}
