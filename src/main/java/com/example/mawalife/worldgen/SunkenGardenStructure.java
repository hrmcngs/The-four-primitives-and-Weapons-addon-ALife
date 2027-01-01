package com.example.mawalife.worldgen;

import com.example.mawalife.init.AddonStructures;
import com.mojang.serialization.Codec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import java.util.Optional;

/** 平原に開いた段々の大穴。周囲一帯が平らで水のない平原である場所だけを選ぶ */
public class SunkenGardenStructure extends Structure {

    public static final Codec<SunkenGardenStructure> CODEC = simpleCodec(SunkenGardenStructure::new);

    /** 立地を調べる半径。穴とその縁がすべて平原に収まることを求める */
    private static final int SURVEY_RADIUS = SunkenGardenShape.OUTER_RADIUS;
    /** 調べる間隔。粗い格子で大半を落とし、残りは細い川も見落とさない細かさで調べる */
    private static final int[] SURVEY_STEPS = { 32, 16, 8 };
    private static final int MAX_HEIGHT_DIFFERENCE = 12;
    /** 最下部の床材から岩盤層までの余白 */
    private static final int BOTTOM_MARGIN = 8;

    public SunkenGardenStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        ChunkPos chunk = context.chunkPos();
        int centerX = chunk.getMiddleBlockX();
        int centerZ = chunk.getMiddleBlockZ();
        int seaLevel = context.chunkGenerator().getSeaLevel();
        // 高さの計算は重いので、先にバイオームだけで候補を絞る。
        for (int step : SURVEY_STEPS) {
            for (int dx = -SURVEY_RADIUS; dx <= SURVEY_RADIUS; dx += step) {
                for (int dz = -SURVEY_RADIUS; dz <= SURVEY_RADIUS; dz += step) {
                    if (inSurvey(dx, dz) && isNew(step, dx, dz) && !isPlains(context, centerX + dx, seaLevel, centerZ + dz)) return Optional.empty();
                }
            }
        }

        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;
        for (int step : SURVEY_STEPS) {
            for (int dx = -SURVEY_RADIUS; dx <= SURVEY_RADIUS; dx += step) {
                for (int dz = -SURVEY_RADIUS; dz <= SURVEY_RADIUS; dz += step) {
                    if (!inSurvey(dx, dz) || !isNew(step, dx, dz)) continue;
                    // 水面も含む高さなので、海面より低ければ川・海・池とみなせる。
                    int y = surface(context, centerX + dx, centerZ + dz);
                    if (y < seaLevel) return Optional.empty();
                    lowest = Math.min(lowest, y);
                    highest = Math.max(highest, y);
                    if (highest - lowest > MAX_HEIGHT_DIFFERENCE) return Optional.empty();
                }
            }
        }

        // 坂道の出口の地面を基準にすると、起伏があっても必ず歩いて出入りできる。
        SunkenGardenShape shape = new SunkenGardenShape(centerX, centerZ);
        int groundY = surface(context, centerX + shape.exitX(), centerZ + shape.exitZ());
        if (groundY + SunkenGardenPiece.LOWEST - BOTTOM_MARGIN < context.heightAccessor().getMinBuildHeight()) {
            return Optional.empty();
        }
        if (isOverDripstoneCaves(context, centerX, groundY, centerZ)) return Optional.empty();
        BlockPos center = new BlockPos(centerX, groundY, centerZ);
        return Optional.of(new GenerationStub(center, pieces -> pieces.addPiece(new SunkenGardenPiece(center))));
    }

    /** 鍾乳洞の中に掘ると、あとから生える鍾乳石が回廊や石段を塞いでしまう */
    private static boolean isOverDripstoneCaves(GenerationContext context, int centerX, int groundY, int centerZ) {
        int radius = SURVEY_RADIUS + 8;
        for (int dx = -radius; dx <= radius; dx += 8) {
            for (int dz = -radius; dz <= radius; dz += 8) {
                if (dx * dx + dz * dz > radius * radius) continue;
                for (int y = groundY + SunkenGardenPiece.LOWEST; y < groundY; y += 8) {
                    if (context.biomeSource().getNoiseBiome(QuartPos.fromBlock(centerX + dx), QuartPos.fromBlock(y),
                            QuartPos.fromBlock(centerZ + dz), context.randomState().sampler()).is(Biomes.DRIPSTONE_CAVES)) return true;
                }
            }
        }
        return false;
    }

    /** もっと粗い格子で、もう調べた点ではないか */
    private static boolean isNew(int step, int dx, int dz) {
        int coarser = step * 2;
        return step == SURVEY_STEPS[0] || Math.floorMod(dx + SURVEY_RADIUS, coarser) != 0 || Math.floorMod(dz + SURVEY_RADIUS, coarser) != 0;
    }

    private static boolean inSurvey(int dx, int dz) {
        return dx * dx + dz * dz <= SURVEY_RADIUS * SURVEY_RADIUS;
    }

    private static int surface(GenerationContext context, int x, int z) {
        return context.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG,
                context.heightAccessor(), context.randomState());
    }

    private static boolean isPlains(GenerationContext context, int x, int y, int z) {
        return context.validBiome().test(context.biomeSource().getNoiseBiome(
                QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), context.randomState().sampler()));
    }

    @Override
    public StructureType<?> type() {
        return AddonStructures.SUNKEN_GARDEN.get();
    }
}
