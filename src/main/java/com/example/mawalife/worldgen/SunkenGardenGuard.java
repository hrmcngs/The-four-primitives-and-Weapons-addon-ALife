package com.example.mawalife.worldgen;

import com.example.mawalife.init.AddonStructures;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.GeodeFeature;
import net.minecraft.world.level.levelgen.feature.LakeFeature;
import net.minecraft.world.level.levelgen.feature.MonsterRoomFeature;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * 庭園より先に置かれる大きな地物を、庭園の近くでは置かせない。
 *
 * 同じチャンクなら庭園が上書きするが、隣のチャンクが後から生成されると、そこの地物が
 * 完成した庭園の中へはみ出して宙に浮く。はみ出しは最大で隣のチャンクまで。
 */
public final class SunkenGardenGuard {

    private SunkenGardenGuard() {}

    public static boolean blocks(Feature<?> feature, WorldGenLevel level, BlockPos origin) {
        if (!(feature instanceof GeodeFeature || feature instanceof LakeFeature || feature instanceof MonsterRoomFeature)) return false;
        // /place などで置いたものは、置いた人の意図どおりにする。
        if (!(level instanceof WorldGenRegion)) return false;
        int chunkX = SectionPos.blockToSectionCoord(origin.getX());
        int chunkZ = SectionPos.blockToSectionCoord(origin.getZ());
        for (int x = chunkX - 1; x <= chunkX + 1; x++) {
            for (int z = chunkZ - 1; z <= chunkZ + 1; z++) {
                if (!level.hasChunk(x, z)) continue;
                for (Structure structure : level.getChunk(x, z).getAllReferences().keySet()) {
                    if (structure.type() == AddonStructures.SUNKEN_GARDEN.get()) return true;
                }
            }
        }
        return false;
    }
}
