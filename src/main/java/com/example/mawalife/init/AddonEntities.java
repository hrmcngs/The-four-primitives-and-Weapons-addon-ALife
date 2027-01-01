package com.example.mawalife.init;

import com.example.mawalife.MawAlifeAddon;
import com.example.mawalife.entity.BridgeBladeEntity;
import com.example.mawalife.entity.WanderingSwordsmanEntity;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * アドオンのエンティティ登録
 *
 * 新しいMobを追加する際は:
 *   1. entity/ パッケージにエンティティクラスを作成する
 *   2. このクラスに RegistryObject を追加する
 *   3. registerAttributes() に createAttributes() を追加する
 *   4. client/AddonEntityRenderers にレンダラーを登録する
 *   5. AddonItems にスポーンエッグを追加し、lang / models を用意する
 */
@Mod.EventBusSubscriber(modid = MawAlifeAddon.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public class AddonEntities {

    public static final DeferredRegister<EntityType<?>> REGISTRY =
        DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MawAlifeAddon.MODID);

    /** 放浪剣士 — 相手に応じて戦う中立Mob */
    public static final RegistryObject<EntityType<WanderingSwordsmanEntity>> WANDERING_SWORDSMAN =
        REGISTRY.register("wandering_swordsman",
            () -> EntityType.Builder.<WanderingSwordsmanEntity>of(WanderingSwordsmanEntity::new, MobCategory.CREATURE)
                .setShouldReceiveVelocityUpdates(true)
                .setTrackingRange(64)
                .setUpdateInterval(3)
                .sized(0.6f, 1.8f)
                .build("wandering_swordsman"));

    /** 沈んだ庭園の折れた橋に浮かぶ、向こう岸へ渡るための剣 */
    public static final RegistryObject<EntityType<BridgeBladeEntity>> BRIDGE_BLADE =
        REGISTRY.register("bridge_blade",
            () -> EntityType.Builder.<BridgeBladeEntity>of(BridgeBladeEntity::new, MobCategory.MISC)
                .setShouldReceiveVelocityUpdates(false)
                .setTrackingRange(10)
                .setUpdateInterval(20)
                .sized(0.14f, 2.45f)
                .fireImmune()
                .noSummon()
                .build("bridge_blade"));

    @SubscribeEvent
    public static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(WANDERING_SWORDSMAN.get(), WanderingSwordsmanEntity.createAttributes().build());
    }
}
