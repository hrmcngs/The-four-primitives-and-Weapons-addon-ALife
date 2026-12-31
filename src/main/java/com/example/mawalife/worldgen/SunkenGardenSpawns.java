package com.example.mawalife.worldgen;

import com.example.mawalife.MawAlifeAddon;
import com.example.mawalife.init.AddonEntities;

import it.unimi.dsi.fastutil.longs.LongIterator;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 沈んだ庭園の列柱より内側に、動物とコウモリを自然に湧かせない。
 *
 * 構造物JSONの spawn_overrides は地形生成時に置かれる動物には効かないため、
 * 両方が通る湧き判定で止める。繁殖・スポーンエッグ・コマンドは妨げない。
 */
@Mod.EventBusSubscriber(modid = MawAlifeAddon.MODID)
public final class SunkenGardenSpawns {

    private static final int RADIUS = SunkenGardenRuins.COLONNADE_RADIUS + 3;

    private SunkenGardenSpawns() {}

    @SubscribeEvent
    public static void onSpawnCheck(MobSpawnEvent.SpawnPlacementCheck event) {
        if (event.getSpawnType() != MobSpawnType.NATURAL && event.getSpawnType() != MobSpawnType.CHUNK_GENERATION) return;
        if (isAnimal(event.getEntityType()) && isInside(event.getLevel(), event.getPos())) event.setResult(Event.Result.DENY);
    }

    /** 放浪剣士も分類上は CREATURE なので除く */
    private static boolean isAnimal(EntityType<?> type) {
        MobCategory category = type.getCategory();
        return (category == MobCategory.CREATURE || category == MobCategory.AMBIENT)
                && type != AddonEntities.WANDERING_SWORDSMAN.get();
    }

    /** 地形生成中は隣のチャンクを読めないので、このチャンクが持つ構造物への参照だけで判定する */
    private static boolean isInside(LevelReader level, BlockPos pos) {
        ChunkAccess chunk = level.getChunk(pos);
        for (var reference : chunk.getAllReferences().entrySet()) {
            if (!(reference.getKey() instanceof SunkenGardenStructure)) continue;
            for (LongIterator starts = reference.getValue().iterator(); starts.hasNext();) {
                ChunkPos start = new ChunkPos(starts.nextLong());
                int dx = pos.getX() - start.getMiddleBlockX();
                int dz = pos.getZ() - start.getMiddleBlockZ();
                if (dx * dx + dz * dz <= RADIUS * RADIUS) return true;
            }
        }
        return false;
    }
}
