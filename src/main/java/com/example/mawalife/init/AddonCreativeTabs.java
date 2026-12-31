package com.example.mawalife.init;

import com.example.mawalife.MawAlifeAddon;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 生成したアイテムを指定されたクリエイティブタブへ追加します。 */
@Mod.EventBusSubscriber(modid = MawAlifeAddon.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class AddonCreativeTabs {

    private AddonCreativeTabs() {}

    @SubscribeEvent
    public static void buildContents(BuildCreativeModeTabContentsEvent event) {
if (isTab(event, "minecraft:combat")) {
    event.accept(AddonItems.GRAY_KATANA.get());
    event.accept(AddonItems.TANTO.get());
    event.accept(AddonItems.KATANA.get());
    event.accept(AddonItems.ODACHI.get());
}


        if (isTab(event, "minecraft:building_blocks") || isTab(event, "minecraft:natural_blocks")) {
            event.accept(AddonItems.NIGHT_MOSS_STONE_BRICKS.get());
            event.accept(AddonItems.NIGHT_MOSS_COBBLESTONE.get());
        }
        if (isTab(event, "minecraft:spawn_eggs")) event.accept(AddonItems.WANDERING_SWORDSMAN_SPAWN_EGG.get().getDefaultInstance());

        // ここに新しいクリエイティブタブ項目を追加してください
    }

    private static boolean isTab(BuildCreativeModeTabContentsEvent event, String tabId) {
        return event.getTabKey().location().equals(new ResourceLocation(tabId));
    }
}
