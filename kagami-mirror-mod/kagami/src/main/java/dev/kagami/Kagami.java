package dev.kagami;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;

public class Kagami implements ModInitializer {
    public static final String ID = "kagami";

    // 反射回数を変えたいときは、ここの数字を書き換える（1〜32）
    private static final String[] NAMES = {"copper_mirror", "iron_mirror", "gold_mirror", "diamond_mirror", "infinity_mirror"};
    private static final int[] REFLECTIONS = {1, 2, 4, 8, 16};

    @Override
    public void onInitialize() {
        Item[] items = new Item[NAMES.length];
        for (int i = 0; i < NAMES.length; i++) {
            items[i] = register(NAMES[i], REFLECTIONS[i]);
        }
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.BUILDING_BLOCKS).register(output -> {
            for (Item item : items) output.accept(item);
        });
    }

    private static Item register(String name, int reflections) {
        Identifier id = Identifier.fromNamespaceAndPath(ID, name);
        ResourceKey<net.minecraft.world.level.block.Block> blockKey = ResourceKey.create(Registries.BLOCK, id);
        MirrorBlock block = new MirrorBlock(
                BlockBehaviour.Properties.of().setId(blockKey).strength(1.0f).sound(SoundType.GLASS), reflections);
        Registry.register(BuiltInRegistries.BLOCK, blockKey, block);

        ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, id);
        BlockItem item = new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix());
        Registry.register(BuiltInRegistries.ITEM, itemKey, item);
        return item;
    }
}
