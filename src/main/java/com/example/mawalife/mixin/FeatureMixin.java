package com.example.mawalife.mixin;

import com.example.mawalife.worldgen.SunkenGardenGuard;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 後から生成される隣のチャンクの地物が、完成した沈んだ庭園へはみ出すのを防ぐ */
@Mixin(Feature.class)
public abstract class FeatureMixin {

    private static final String ARGS = "(Lnet/minecraft/world/level/levelgen/feature/configurations/FeatureConfiguration;"
            + "Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/chunk/ChunkGenerator;"
            + "Lnet/minecraft/util/RandomSource;Lnet/minecraft/core/BlockPos;)Z";

    // refmap を使わず、製品版(SRG)と開発環境(official)の両方の名前を並べる。
    @Inject(method = { "m_225028_" + ARGS, "place" + ARGS }, at = @At("HEAD"), cancellable = true, remap = false, require = 1)
    private void mawalife$keepOutOfGarden(FeatureConfiguration config, WorldGenLevel level, ChunkGenerator generator,
            RandomSource random, BlockPos origin, CallbackInfoReturnable<Boolean> result) {
        if (SunkenGardenGuard.blocks((Feature<?>) (Object) this, level, origin)) result.setReturnValue(false);
    }
}
