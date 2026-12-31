package com.example.mawalife.init;

import com.example.mawalife.MawAlifeAddon;

import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** パーティクルの登録 */
public class AddonParticles {

    public static final DeferredRegister<ParticleType<?>> REGISTRY =
        DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, MawAlifeAddon.MODID);

    /** 夜の水辺をゆっくり明滅しながら漂うホタル */
    public static final RegistryObject<SimpleParticleType> FIREFLY =
        REGISTRY.register("firefly", () -> new SimpleParticleType(false));
}
