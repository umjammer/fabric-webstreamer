package fr.theorozier.webstreamer;

import fr.theorozier.webstreamer.display.DisplayBlock;
import fr.theorozier.webstreamer.display.DisplayBlockEntity;
import fr.theorozier.webstreamer.display.DisplayBlockItem;
import fr.theorozier.webstreamer.display.DisplayNetworking;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class WebStreamerMod implements ModInitializer {

    public static final String MOD_ID = "webstreamer";

    public static final Logger LOGGER = LoggerFactory.getLogger("WebStreamer");

    public static Block DISPLAY_BLOCK;
    public static DisplayBlockItem DISPLAY_ITEM;
    public static BlockEntityType<DisplayBlockEntity> DISPLAY_BLOCK_ENTITY;
    public static CreativeModeTab ITEM_GROUP;

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {

        ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, id("display"));
        ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, id("display"));

        DISPLAY_BLOCK = Registry.register(BuiltInRegistries.BLOCK, blockKey,
                new DisplayBlock(DisplayBlock.settings().setId(blockKey)));

        DISPLAY_ITEM = Registry.register(BuiltInRegistries.ITEM, itemKey,
                new DisplayBlockItem(DISPLAY_BLOCK, new Item.Properties()
                        .useBlockDescriptionPrefix()
                        .setId(itemKey)));

        DISPLAY_BLOCK_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("display"),
                FabricBlockEntityTypeBuilder.create(DisplayBlockEntity::new, DISPLAY_BLOCK).build());

        ITEM_GROUP = Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB,
                ResourceKey.create(Registries.CREATIVE_MODE_TAB, id("group")),
                FabricCreativeModeTab.builder()
                        .title(Component.translatable("itemGroup.webstreamer.group"))
                        .icon(() -> new ItemStack(DISPLAY_ITEM))
                        .displayItems((context, entries) -> entries.accept(DISPLAY_ITEM))
                        .build());

        DisplayNetworking.registerPayload();
        DisplayNetworking.registerDisplayUpdateReceiver();

        LOGGER.info("WebStreamer started.");

    }

}
