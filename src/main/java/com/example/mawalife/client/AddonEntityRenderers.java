package com.example.mawalife.client;

import com.example.mawalife.MawAlifeAddon;
import com.example.mawalife.init.AddonEntities;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** アドオンのエンティティレンダラー登録（クライアント専用） */
@Mod.EventBusSubscriber(modid = MawAlifeAddon.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AddonEntityRenderers {

    private AddonEntityRenderers() {}

    @SubscribeEvent
    public static void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(AddonEntities.WANDERING_SWORDSMAN.get(), WanderingSwordsmanRenderer::new);
    }
}
