package com.example.mawalife.init;

import com.example.mawalife.MawAlifeAddon;
import net.minecraftforge.common.ForgeSpawnEggItem;
import com.example.mawalife.item.GrayKatanaItem;
import com.example.mawalife.item.DaggerItem;
import com.example.mawalife.item.SampleSwordItem;
import com.example.mawalife.item.SampleKatanaItem;
import com.example.mawalife.item.SampleRapierItem;
import com.example.mawalife.item.SampleTyokutoItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * アドオンのアイテム登録
 *
 * 新しいアイテムを追加する際は:
 *   1. item/ パッケージにアイテムクラスを作成する
 *   2. このクラスに RegistryObject を追加する
 *   3. models/item/ にモデルJSONを追加する
 *   4. lang/ に翻訳を追加する
 */
public class AddonItems {

    public static final DeferredRegister<Item> REGISTRY =
        DeferredRegister.create(ForgeRegistries.ITEMS, MawAlifeAddon.MODID);

public static final RegistryObject<Item> TANTO = REGISTRY.register("tanto",
    () -> new com.example.mawalife.item.SwordsmanBladeItem(1, -1.6f));
public static final RegistryObject<Item> KATANA = REGISTRY.register("katana",
    () -> new com.example.mawalife.item.SwordsmanBladeItem(3, -2.4f));
public static final RegistryObject<Item> ODACHI = REGISTRY.register("odachi",
    () -> new com.example.mawalife.item.SwordsmanBladeItem(6, -3.0f));

    // サンプル剣
    public static final RegistryObject<Item> SAMPLE_SWORD =
        REGISTRY.register("sample_sword", SampleSwordItem::new);

    // ダガー — 背後攻撃特化の短剣
    public static final RegistryObject<Item> DAGGER =
        REGISTRY.register("dagger", DaggerItem::new);

    // 刃・鍔・柄・頭を差し替えられる組み立て式の刀
    public static final RegistryObject<Item> SAMPLE_KATANA =
        REGISTRY.register("sample_katana", SampleKatanaItem::new);

    public static final RegistryObject<Item> SAMPLE_RAPIER =
        REGISTRY.register("sample_rapier", SampleRapierItem::new);

    public static final RegistryObject<Item> SAMPLE_TYOKUTO =
        REGISTRY.register("sample_tyokuto", SampleTyokutoItem::new);

    public static final RegistryObject<Item> GRAY_KATANA =
        REGISTRY.register("gray_katana", GrayKatanaItem::new);

    // 放浪剣士のスポーンエッグ
    public static final RegistryObject<Item> WANDERING_SWORDSMAN_SPAWN_EGG =
        REGISTRY.register("wandering_swordsman_spawn_egg",
            () -> new ForgeSpawnEggItem(AddonEntities.WANDERING_SWORDSMAN, 0xB7C4CF, 0x3E4A52,
                new Item.Properties()));

    // 夜だけ苔が光る石材
    public static final RegistryObject<Item> NIGHT_MOSS_STONE_BRICKS =
        REGISTRY.register("night_moss_stone_bricks", () -> new BlockItem(AddonBlocks.NIGHT_MOSS_STONE_BRICKS.get(), new Item.Properties()));
    public static final RegistryObject<Item> NIGHT_MOSS_COBBLESTONE =
        REGISTRY.register("night_moss_cobblestone", () -> new BlockItem(AddonBlocks.NIGHT_MOSS_COBBLESTONE.get(), new Item.Properties()));

    // ここに新しいアイテムを追加してください
    // public static final RegistryObject<Item> MY_ITEM =
    //     REGISTRY.register("my_item", () -> new MyItem());
}
