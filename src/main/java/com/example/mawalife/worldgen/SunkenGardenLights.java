package com.example.mawalife.worldgen;

import com.example.mawalife.init.AddonBlocks;
import com.example.mawalife.worldgen.SunkenGardenShape.Column;
import com.example.mawalife.worldgen.SunkenGardenShape.Kind;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 沈んだ庭園の夜の灯り。
 *
 * 昼の景色を変えないよう、灯りになるものは置かない。積み終えた石の一部を、昼は苔むした
 * 石レンガに見え、夜だけ光る石に差し替える。隣のチャンクの状態は生成順で変わるので、
 * 見るのは自分の列のブロックと形状だけにする。
 */
final class SunkenGardenLights {

    /** 光る苔のまとまりを1つまで置く升目の大きさと、実際に置く割合 */
    private static final int PATCH_CELL = 9;
    private static final double PATCH_SHARE = 0.45;

    private final SunkenGardenPiece piece;
    private final WorldGenLevel level;
    private final BlockPos center;
    private final SunkenGardenShape shape;

    SunkenGardenLights(SunkenGardenPiece piece, WorldGenLevel level, BlockPos center, SunkenGardenShape shape) {
        this.piece = piece;
        this.level = level;
        this.center = center;
        this.shape = shape;
    }

    void place(int minX, int maxX, int minZ, int maxZ) {
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                int dx = x - center.getX();
                int dz = z - center.getZ();
                double distance = Math.sqrt((double) dx * dx + (double) dz * dz);
                Column column = shape.column(dx, dz);
                switch (column.kind()) {
                    case POOL -> lightPool(x, z);
                    case MASONRY, PATH, STAIR, RUBBLE, GRASS -> lightPatches(x, z, column.top(), column.top() + 8);
                    case PILLAR, RAMP, RAMP_SLAB, BROKEN_RAMP -> lightPatches(x, z, -SunkenGardenShape.WALL_HEIGHT, 4);
                    case WALL -> {
                        if (SunkenGardenShape.isGalleryFront(dx, dz) && facesPit(dx, dz)) lightPatches(x, z, -SunkenGardenShape.WALL_HEIGHT, 0);
                    }
                    default -> {
                        if (Math.abs(distance - SunkenGardenRuins.COLONNADE_RADIUS) <= 3) lightPatches(x, z, 0, 16);
                    }
                }
            }
        }
    }

    /** 夜の景色の中心になる池。底の石をほどよく光らせる */
    private void lightPool(int x, int z) {
        for (int y = -SunkenGardenShape.DEPTH - 1; y >= SunkenGardenPiece.LOWEST; y--) {
            if (!isMasonry(x, y, z)) continue;
            if (piece.hash(x, 1600, z) < 0.3) light(x, y, z);
            return;
        }
    }

    /**
     * 池のほかは、ごくまばらな場所にだけ、苔が広がったような小さなまとまりで光らせる。
     * 一様に散らすと、斑点のように見えて気味が悪い。
     */
    private void lightPatches(int x, int z, int from, int to) {
        for (int y = from; y <= to; y++) {
            int cellX = Math.floorDiv(x, PATCH_CELL);
            int cellY = Math.floorDiv(y, PATCH_CELL);
            int cellZ = Math.floorDiv(z, PATCH_CELL);
            if (piece.hash(cellX, 1200 + cellY, cellZ) >= PATCH_SHARE) continue;
            double offX = Math.floorMod(x, PATCH_CELL) - 2 - piece.hash(cellX, 1300 + cellY, cellZ) * (PATCH_CELL - 5);
            double offY = Math.floorMod(y, PATCH_CELL) - 2 - piece.hash(cellX, 1400 + cellY, cellZ) * (PATCH_CELL - 5);
            double offZ = Math.floorMod(z, PATCH_CELL) - 2 - piece.hash(cellX, 1500 + cellY, cellZ) * (PATCH_CELL - 5);
            double away = Math.sqrt(offX * offX + offY * offY + offZ * offZ) + piece.hash(x, 1700 + y, z) * 0.8;
            if (away < 2.5 && isMasonry(x, y, z)) light(x, y, z);
        }
    }

    private boolean facesPit(int dx, int dz) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (shape.column(dx + side.getStepX(), dz + side.getStepZ()).kind() == Kind.LEDGE) return true;
        }
        return false;
    }

    private void light(int x, int y, int z) {
        BlockState state = state(x, y, z);
        boolean cobble = state.is(Blocks.COBBLESTONE) || state.is(Blocks.MOSSY_COBBLESTONE);
        piece.set(level, x, y, z, (cobble ? AddonBlocks.NIGHT_MOSS_COBBLESTONE : AddonBlocks.NIGHT_MOSS_STONE_BRICKS).get().defaultBlockState());
    }

    private boolean isMasonry(int x, int y, int z) {
        BlockState state = state(x, y, z);
        return state.is(Blocks.STONE_BRICKS) || state.is(Blocks.CRACKED_STONE_BRICKS) || state.is(Blocks.MOSSY_STONE_BRICKS)
                || state.is(Blocks.COBBLESTONE) || state.is(Blocks.MOSSY_COBBLESTONE) || state.is(Blocks.POLISHED_ANDESITE);
    }

    private BlockState state(int x, int y, int z) {
        return level.getBlockState(new BlockPos(x, center.getY() + y, z));
    }
}
