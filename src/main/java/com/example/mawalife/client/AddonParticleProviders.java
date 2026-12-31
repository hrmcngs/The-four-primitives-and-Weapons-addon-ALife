package com.example.mawalife.client;

import com.example.mawalife.MawAlifeAddon;
import com.example.mawalife.client.particle.FireflyParticle;
import com.example.mawalife.init.AddonParticles;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** パーティクルの見た目の登録（クライアント専用） */
@Mod.EventBusSubscriber(modid = MawAlifeAddon.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AddonParticleProviders {

    private AddonParticleProviders() {}

    @SubscribeEvent
    public static void register(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(AddonParticles.FIREFLY.get(), sprites ->
                (type, level, x, y, z, dx, dy, dz) -> new FireflyParticle(level, x, y, z, sprites));
    }
}
