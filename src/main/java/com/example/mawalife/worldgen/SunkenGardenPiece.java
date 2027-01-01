package com.example.mawalife.worldgen;

import com.example.mawalife.init.AddonStructures;
import com.example.mawalife.worldgen.SunkenGardenShape.Column;
import com.example.mawalife.worldgen.SunkenGardenShape.Kind;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.phys.AABB;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 沈んだ庭園のブロック配置。
 *
 * postProcess は重なるチャンクごとに呼ばれる。継ぎ目が出ないよう、乱数は引数の
 * random ではなく座標のハッシュから取り、書き込みは chunkBox の内側に限る。
 */
public class SunkenGardenPiece extends StructurePiece {

    /** 池の底の床材まで含めた最下部（地表からの相対値） */
    static final int LOWEST = -SunkenGardenShape.DEPTH - SunkenGardenShape.MAX_POOL_DEPTH - 1 - SunkenGardenShape.FLOOR_LINING;
    /** 先に生成された隣のチャンクからはみ出した花や木も消すため、地形より上まで掘る高さ */
    private static final int HEADROOM = 16;
    private static final int TREE_CELL = 7;
    private static final int TREE_REACH = 2;
    /** 木の根元をずらす幅。升目より狭くして、隣の木と枝葉が重ならないようにする */
    private static final int TREE_JITTER = 4;
    private static final int TREE_TRIES = 8;
    private static final int MAX_TRUNK = 7;

    private final BlockPos center;
    private final SunkenGardenShape shape;
    /**
     * 計算済みの、洞窟に削られる前の地面の高さ。1列の計算が重く、同じ柱や橋の高さを何度も使うので覚えておく。
     * 隣り合うチャンクが別のスレッドで同時に生成されることもある。
     */
    private final Map<Long, Integer> surfaces = new ConcurrentHashMap<>();
    private final Map<Long, Integer> floors = new ConcurrentHashMap<>();

    public SunkenGardenPiece(BlockPos center) {
        super(AddonStructures.SUNKEN_GARDEN_PIECE.get(), 0, new BoundingBox(
                center.getX() - SunkenGardenRuins.EXTENT, center.getY() + LOWEST, center.getZ() - SunkenGardenRuins.EXTENT,
                center.getX() + SunkenGardenRuins.EXTENT, center.getY() + HEADROOM, center.getZ() + SunkenGardenRuins.EXTENT));
        this.center = center;
        this.shape = new SunkenGardenShape(center.getX(), center.getZ());
    }

    public SunkenGardenPiece(CompoundTag tag) {
        super(AddonStructures.SUNKEN_GARDEN_PIECE.get(), tag);
        this.center = new BlockPos(tag.getInt("CenterX"), tag.getInt("GroundY"), tag.getInt("CenterZ"));
        this.shape = new SunkenGardenShape(center.getX(), center.getZ());
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putInt("CenterX", center.getX());
        tag.putInt("GroundY", center.getY());
        tag.putInt("CenterZ", center.getZ());
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
                            RandomSource random, BoundingBox chunkBox, ChunkPos chunk, BlockPos pivot) {
        int minX = Math.max(chunkBox.minX(), boundingBox.minX());
        int maxX = Math.min(chunkBox.maxX(), boundingBox.maxX());
        int minZ = Math.max(chunkBox.minZ(), boundingBox.minZ());
        int maxZ = Math.min(chunkBox.maxZ(), boundingBox.maxZ());
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                placeColumn(level, generator, x, z);
            }
        }
        placeTrees(level, minX, maxX, minZ, maxZ);
        new SunkenGardenRuins(this, level, generator, center, shape).place(minX, maxX, minZ, maxZ);
        new SunkenGardenLights(this, level, center, shape).place(minX, maxX, minZ, maxZ);
        removeMineshaftCarts(level, chunk, chunkBox);
        for (int x = minX; x <= maxX; x++) {
            detachLichen(level, x, minZ - 1);
            detachLichen(level, x, maxZ + 1);
        }
        for (int z = minZ; z <= maxZ; z++) {
            detachLichen(level, minX - 1, z);
            detachLichen(level, maxX + 1, z);
        }
    }

    /**
     * 先に生成された隣のチャンクで、今掘った岩に貼り付いていたヒカリゴケを剥がす。
     *
     * 隣はもうライト計算に入っていることがあり、ここで光るブロックを消すと計算スレッドと
     * 衝突して生成が止まり得る。チャンクの完成後にサーバースレッドで剥がれるよう予約する。
     */
    private void detachLichen(WorldGenLevel level, int x, int z) {
        for (int y = LOWEST; y <= HEADROOM; y++) {
            BlockPos pos = new BlockPos(x, center.getY() + y, z);
            if (level.getBlockState(pos).is(Blocks.GLOW_LICHEN)) level.getChunk(pos).markPosForPostprocessing(pos);
        }
    }

    /**
     * 先に作られた廃坑のうち、庭園に線路ごと消された所のチェスト付きトロッコを取り除く。
     *
     * 線路が残っているトロッコは庭園の外なので触らない。まだ開けられていない戦利品を
     * 持つものだけが対象で、プレイヤーが荷物を入れたトロッコは残す。
     */
    private void removeMineshaftCarts(WorldGenLevel level, ChunkPos chunk, BoundingBox chunkBox) {
        if (level.getChunk(chunk.x, chunk.z) instanceof ProtoChunk proto) {
            String chestCart = EntityType.getKey(EntityType.CHEST_MINECART).toString();
            proto.getEntities().removeIf(tag -> {
                if (!tag.getString("id").equals(chestCart) || !tag.contains("LootTable")) return false;
                ListTag pos = tag.getList("Pos", Tag.TAG_DOUBLE);
                return lostRail(level, BlockPos.containing(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2)));
            });
            return;
        }
        // /place で既存の地形に置いたとき。
        for (MinecartChest cart : level.getEntitiesOfClass(MinecartChest.class, AABB.of(chunkBox))) {
            if (cart.getLootTable() == null || !lostRail(level, cart.blockPosition())) continue;
            // 消すと中身が散らばるので、戦利品が決まる前に空にしておく。
            cart.setLootTable(null, 0);
            cart.discard();
        }
    }

    private boolean lostRail(WorldGenLevel level, BlockPos pos) {
        return boundingBox.isInside(pos)
                && shape.column(pos.getX() - center.getX(), pos.getZ() - center.getZ()).kind() != Kind.OUTSIDE
                && !level.getBlockState(pos).is(BlockTags.RAILS);
    }

    private void placeColumn(WorldGenLevel level, ChunkGenerator generator, int x, int z) {
        int dx = x - center.getX();
        int dz = z - center.getZ();
        Column column = shape.column(dx, dz);
        if (column.kind() == Kind.OUTSIDE) return;

        // 以降の高さはすべて地表（center.y）からの相対値。
        int terrain = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1 - center.getY();
        int top = column.top();
        switch (column.kind()) {
            case APPROACH -> {
                int out = Math.max(0, Mth.floor(Math.sqrt((double) dx * dx + (double) dz * dz)) - SunkenGardenShape.RADIUS);
                int height = Mth.clamp(terrain, -out, out);
                clear(level, x, z, height + 1, terrain + HEADROOM);
                fill(level, x, z, -SunkenGardenShape.WALL_HEIGHT - SunkenGardenShape.FLOOR_LINING, height - 1);
                set(level, x, height, z, hash(x, 0, z) < 0.5 ? Blocks.GRASS_BLOCK.defaultBlockState() : path(x, height, z));
                carveGallery(level, x, z, dx, dz);
            }
            case WALL -> {
                // 縁は地形の高さのまま草地にする。洞窟が開いて欠けている所は、元の地表まで積み直す。
                terrain = Math.max(terrain, naturalSurface(level, generator, x, z, terrain));
                set(level, x, terrain, z, Blocks.GRASS_BLOCK.defaultBlockState());
                fill(level, x, z, -SunkenGardenShape.WALL_HEIGHT - SunkenGardenShape.FLOOR_LINING, terrain - 1);
                carveGallery(level, x, z, dx, dz);
            }
            case PILLAR, LEDGE -> {
                terrain = Math.max(terrain, naturalSurface(level, generator, x, z, terrain));
                clear(level, x, z, top + 1, terrain + HEADROOM);
                fill(level, x, z, top - SunkenGardenShape.FLOOR_LINING, top);
                if (column.kind() == Kind.PILLAR) {
                    // 上端が崩れた所では、柱も途中で折れる。
                    int broken = shape.breachDrop(dx, dz);
                    if (broken > 0) broken += (int) (hash(x, 58, z) * 4);
                    fill(level, x, z, top + 1, Math.max(SunkenGardenShape.LEDGE, Math.min(terrain, 0) - 1 - broken));
                } else {
                    if (terrain > SunkenGardenShape.LEDGE) {
                        set(level, x, SunkenGardenShape.LEDGE, z, masonry(x, SunkenGardenShape.LEDGE, z));
                    }
                    hangVines(level, x, z, dx, dz, terrain);
                }
            }
            case RAMP, RAMP_SLAB -> {
                clear(level, x, z, top + 1, terrain + HEADROOM);
                // 坂道の下は空洞にして、ところどころの柱で支える。
                int floor = -SunkenGardenShape.WALL_HEIGHT;
                SunkenGardenShape.Hollow hollow = shape.rampHollow(dx, dz, top);
                fill(level, x, z, floor - SunkenGardenShape.FLOOR_LINING, floor);
                fill(level, x, z, floor + 1, hollow.bottom());
                clear(level, x, z, hollow.bottom() + 1, hollow.top());
                fill(level, x, z, hollow.top() + 1, top);
                if (column.kind() == Kind.RAMP_SLAB) {
                    set(level, x, top + 1, z, (hash(x, top, z) < 0.4 ? Blocks.MOSSY_STONE_BRICK_SLAB : Blocks.STONE_BRICK_SLAB).defaultBlockState());
                }
            }
            case BROKEN_RAMP -> {
                // 崩れ落ちた石が真下に積もる。
                clear(level, x, z, top + 1, terrain + HEADROOM);
                fill(level, x, z, top - SunkenGardenShape.FLOOR_LINING, top);
                int pillar = shape.brokenRampPillarTop(dx, dz);
                if (pillar > top) {
                    fill(level, x, z, top + 1, pillar);
                    return;
                }
                double roll = hash(x, 57, z);
                if (roll < 0.35) fill(level, x, z, top + 1, top + 1);
                else if (roll < 0.7) set(level, x, top + 1, z, (roll < 0.5 ? Blocks.COBBLESTONE_SLAB : Blocks.STONE_BRICK_SLAB).defaultBlockState());
            }
            case STAIR -> {
                clear(level, x, z, top, terrain + HEADROOM);
                fill(level, x, z, top - SunkenGardenShape.FLOOR_LINING, top - 1);
                Direction outward = Math.abs(dx) > Math.abs(dz)
                        ? (dx > 0 ? Direction.EAST : Direction.WEST)
                        : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
                // 両端の段はところどころ欠けている。中央は歩けるよう残す。
                if (Math.min(Math.abs(dx), Math.abs(dz)) == 2 && hash(x, 59, z) < 0.4) {
                    if (hash(x, 60, z) < 0.5) set(level, x, top, z, Blocks.MOSSY_COBBLESTONE_SLAB.defaultBlockState());
                    return;
                }
                set(level, x, top, z, (hash(x, top, z) < 0.4 ? Blocks.MOSSY_STONE_BRICK_STAIRS : Blocks.STONE_BRICK_STAIRS)
                        .defaultBlockState().setValue(StairBlock.FACING, outward));
            }
            case POOL -> {
                clear(level, x, z, -SunkenGardenShape.DEPTH, terrain + HEADROOM);
                placePool(level, x, z);
            }
            case RUBBLE -> {
                clear(level, x, z, top + 1, terrain + HEADROOM);
                fill(level, x, z, LOWEST, top);
                double roll = hash(x, 56, z);
                if (roll < 0.35) set(level, x, top, z, Blocks.GRAVEL.defaultBlockState());
                else if (roll > 0.6) set(level, x, top + 1, z, (roll > 0.8 ? Blocks.COBBLESTONE_SLAB : Blocks.MOSSY_STONE_BRICK_SLAB).defaultBlockState());
            }
            case GRASS -> {
                clear(level, x, z, top + 1, terrain + HEADROOM);
                boolean besidePool = dx * dx + dz * dz < Mth.square(SunkenGardenShape.POOL_RADIUS + 5);
                fill(level, x, z, besidePool ? LOWEST : top - SunkenGardenShape.FLOOR_LINING, top - 3);
                set(level, x, top - 2, z, Blocks.DIRT.defaultBlockState());
                set(level, x, top - 1, z, Blocks.DIRT.defaultBlockState());
                set(level, x, top, z, Blocks.GRASS_BLOCK.defaultBlockState());
                placePlant(level, x, top + 1, z);
            }
            case MASONRY, PATH -> {
                clear(level, x, z, top + 1, terrain + HEADROOM);
                // 池の周りは、底の横まで石材で囲む。
                boolean besidePool = dx * dx + dz * dz < Mth.square(SunkenGardenShape.POOL_RADIUS + 5);
                fill(level, x, z, besidePool ? LOWEST : top - SunkenGardenShape.FLOOR_LINING, top - 1);
                set(level, x, top, z, column.kind() == Kind.PATH ? path(x, top, z) : masonry(x, top, z));
                if (column.kind() == Kind.MASONRY && hash(x, 61, z) < 0.25) set(level, x, top + 1, z, Blocks.MOSS_CARPET.defaultBlockState());
            }
            default -> { }
        }
    }

    /** 絶壁の奥に、アーチ越しに穴を見下ろす回廊を階ごとに彫る */
    private void carveGallery(WorldGenLevel level, int x, int z, int dx, int dz) {
        boolean corridor = SunkenGardenShape.isCorridor(dx, dz);
        if (!corridor && !SunkenGardenShape.isGalleryFront(dx, dz)) return;
        for (int tier = 0; tier < SunkenGardenShape.GALLERY_TIERS; tier++) {
            int floor = SunkenGardenShape.tierFloor(tier);
            int ceiling = floor + SunkenGardenShape.TIER_HEIGHT;
            if (corridor) {
                clear(level, x, z, floor + 1, ceiling - 1);
                double roll = hash(x, 40 + tier, z);
                if (roll > 0.985) {
                    set(level, x, ceiling - 1, z, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
                } else if (roll > 0.96) {
                    set(level, x, ceiling - 1, z, Blocks.COBWEB.defaultBlockState());
                }
                continue;
            }
            for (int height = 1; height < SunkenGardenShape.TIER_HEIGHT; height++) {
                if (!shape.isArch(dx, dz, tier, height)) continue;
                // 上の階には腰壁を残す。ところどころ崩れている。
                boolean parapet = height == 1 && tier > 0 && !shape.isDoorway(dx, dz, tier) && hash(x, 43 + tier, z) < 0.75;
                if (!parapet) clear(level, x, z, floor + height, floor + height);
            }
        }
    }

    /** 底が軽く崩れた池。縁が崩れた所には、落ちた石が水中に溜まる */
    private void placePool(WorldGenLevel level, int x, int z) {
        int surface = -SunkenGardenShape.DEPTH - 1;
        int depth = poolDepth(x, z);
        int bottom = surface - depth;
        double roll = hash(x, 50, z);
        fill(level, x, z, LOWEST, bottom);
        if (roll < 0.3) set(level, x, bottom, z, (roll < 0.2 ? Blocks.GRAVEL : Blocks.CLAY).defaultBlockState());
        for (int y = bottom + 1; y <= surface; y++) set(level, x, y, z, Blocks.WATER.defaultBlockState());
        boolean debris = shape.poolCollapse(x - center.getX(), z - center.getZ()) > 0
                && Mth.square(x - center.getX()) + Mth.square(z - center.getZ()) >= 20;
        // 水面にスイレンの葉をまばらに浮かべる。
        if (hash(x, 73, z) < 0.08) set(level, x, surface + 1, z, Blocks.LILY_PAD.defaultBlockState());
        if (depth < 2 && !debris) return;
        if (roll > 0.88 && !debris) {
            set(level, x, bottom + 1, z, Blocks.SEAGRASS.defaultBlockState());
        } else if (roll > (debris ? 0.45 : 0.75)) {
            set(level, x, bottom + 1, z, (roll > 0.8 ? Blocks.STONE_BRICK_SLAB : Blocks.MOSSY_STONE_BRICK_SLAB)
                    .defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true));
        }
    }

    private int poolDepth(int x, int z) {
        // 3ブロックの格子に置いた乱数をなめらかにつなぎ、起伏のもとにする。
        int cellX = Math.floorDiv(x, 3);
        int cellZ = Math.floorDiv(z, 3);
        double noise = Mth.lerp2(Math.floorMod(x, 3) / 3.0, Math.floorMod(z, 3) / 3.0,
                hash(cellX, 51, cellZ), hash(cellX + 1, 51, cellZ), hash(cellX, 51, cellZ + 1), hash(cellX + 1, 51, cellZ + 1));
        double depth = 0.9 + noise * 1.6;
        int dx = x - center.getX();
        int dz = z - center.getZ();
        double angle = hash(0, 52, 0) * Math.PI * 2;
        double offset = 1 + hash(0, 53, 0) * 2.5;
        double away = Math.hypot(dx - Math.cos(angle) * offset, dz - Math.sin(angle) * offset);
        depth += Math.max(0, 1 - away / 3.5) * 1.8;
        // 縁が崩れた所の手前は、落ちた石で浅くなる。
        double nearEdge = Mth.clamp((Math.hypot(dx, dz) - 4) / 2, 0, 1);
        depth -= shape.poolCollapse(dx, dz) * nearEdge * 2;
        return Mth.clamp((int) Math.round(depth), 1, SunkenGardenShape.MAX_POOL_DEPTH);
    }

    /** 洞窟に削られる前の地表の高さ。草地が残っている列は計算を省く */
    int naturalSurface(WorldGenLevel level, ChunkGenerator generator, int x, int z, int terrain) {
        if (level.getBlockState(new BlockPos(x, center.getY() + terrain, z)).is(Blocks.GRASS_BLOCK)) return terrain;
        return natural(surfaces, Heightmap.Types.WORLD_SURFACE_WG, level, generator, x, z);
    }

    /** 洞窟に削られる前の地面の高さ。水中なら水底 */
    int naturalFloor(WorldGenLevel level, ChunkGenerator generator, int x, int z) {
        return natural(floors, Heightmap.Types.OCEAN_FLOOR_WG, level, generator, x, z);
    }

    private int natural(Map<Long, Integer> known, Heightmap.Types type, WorldGenLevel level, ChunkGenerator generator, int x, int z) {
        return known.computeIfAbsent(ChunkPos.asLong(x, z), key -> generator.getFirstOccupiedHeight(x, z, type, level,
                level.getLevel().getChunkSource().randomState()) - center.getY());
    }

    private void placePlant(WorldGenLevel level, int x, int y, int z) {
        double roll = hash(x, 1, z);
        Block plant = roll < 0.22 ? Blocks.GRASS
                : roll < 0.26 ? Blocks.FERN
                : roll < 0.275 ? Blocks.OXEYE_DAISY
                : roll < 0.285 ? Blocks.CORNFLOWER
                : roll < 0.30 ? Blocks.AZALEA
                : roll < 0.305 ? Blocks.FLOWERING_AZALEA
                : null;
        if (plant != null) set(level, x, y, z, plant.defaultBlockState());
    }

    /** 帯より上の絶壁に、縁から蔦を垂らす */
    private void hangVines(WorldGenLevel level, int x, int z, int dx, int dz, int terrain) {
        if (hash(x, 2, z) >= 0.5) return;
        // 帯の下にも垂らし、2階のアーチに掛ける。
        if (hash(x, 62, z) < 0.6) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                if (shape.column(dx + side.getStepX(), dz + side.getStepZ()).kind() != Kind.WALL) continue;
                BlockState vine = Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(side), true);
                int length = 2 + (int) (hash(x, 63, z) * 6);
                for (int y = SunkenGardenShape.LEDGE - length; y < SunkenGardenShape.LEDGE; y++) set(level, x, y, z, vine);
                break;
            }
        }
        if (SunkenGardenRuins.isNearBridge(shape, dx, dz)) return;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            Kind neighbor = shape.column(dx + side.getStepX(), dz + side.getStepZ()).kind();
            if (neighbor != Kind.WALL) continue;
            // 壁の上端が隣の列より低いこともあるので、低い方に合わせる。
            int wall = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x + side.getStepX(), z + side.getStepZ()) - 1 - center.getY()
                    - shape.breachDrop(dx + side.getStepX(), dz + side.getStepZ());
            int top = Math.min(Math.min(terrain, wall), 0) - 1;
            int bottom = Math.max(SunkenGardenShape.LEDGE + 1, top - 2 - (int) (hash(x, 3, z) * 8));
            BlockState vine = Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(side), true);
            for (int y = bottom; y <= top; y++) set(level, x, y, z, vine);
            return;
        }
    }

    // ---- 段々の木 ----

    /** 隣のチャンクに根がある木の枝葉も描けるよう、届く範囲の升目をすべて調べる */
    private void placeTrees(WorldGenLevel level, int minX, int maxX, int minZ, int maxZ) {
        for (int cellX = Math.floorDiv(minX - TREE_REACH, TREE_CELL); cellX <= Math.floorDiv(maxX + TREE_REACH, TREE_CELL); cellX++) {
            for (int cellZ = Math.floorDiv(minZ - TREE_REACH, TREE_CELL); cellZ <= Math.floorDiv(maxZ + TREE_REACH, TREE_CELL); cellZ++) {
                double roll = hash(cellX, 10, cellZ);
                if (roll >= 0.6) continue;
                boolean bush = roll < 0.25;
                BlockState leaves = (bush && roll < 0.1 ? Blocks.FLOWERING_AZALEA_LEAVES : Blocks.OAK_LEAVES)
                        .defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
                // 枝葉が欠けずに収まる場所を、升目の中で何度か探す。
                for (int attempt = 0; attempt < TREE_TRIES; attempt++) {
                    int x = cellX * TREE_CELL + (int) (hash(cellX, 100 + attempt, cellZ) * TREE_JITTER);
                    int z = cellZ * TREE_CELL + (int) (hash(cellX, 120 + attempt, cellZ) * TREE_JITTER);
                    int trunk = bush ? 1 : 5 + (int) (hash(cellX, 13, cellZ) * 2);
                    trunk = fitTrunk(x, z, trunk);
                    if (trunk == 0) continue;
                    int rootY = shape.column(x - center.getX(), z - center.getZ()).top() + 1;
                    placeTree(level, x, rootY, z, trunk, leaves, minX, maxX, minZ, maxZ);
                    break;
                }
            }
        }
    }

    /**
     * 枝葉がどこも欠けない幹の高さ。段差や通り道の上に枝が掛かるときは幹を伸ばす。
     * 収まらなければ0
     */
    private int fitTrunk(int rootX, int rootZ, int trunk) {
        Column root = shape.column(rootX - center.getX(), rootZ - center.getZ());
        if (root.kind() != Kind.GRASS) return 0;
        boolean bush = trunk == 1;
        for (int x = rootX - TREE_REACH; x <= rootX + TREE_REACH; x++) {
            for (int z = rootZ - TREE_REACH; z <= rootZ + TREE_REACH; z++) {
                Column ground = shape.column(x - center.getX(), z - center.getZ());
                boolean terrace = ground.kind() == Kind.GRASS || ground.kind() == Kind.MASONRY;
                if (bush) {
                    if (!terrace) return 0;
                    continue;
                }
                boolean walkway = ground.kind() == Kind.PATH || ground.kind() == Kind.STAIR
                        || ground.kind() == Kind.RUBBLE || ground.kind() == Kind.POOL;
                if (!terrace && !walkway) return 0;
                // 通り道の上は、段を上がるときも頭がつかえない高さを空ける。
                int crownBottom = ground.top() + (walkway ? 4 : 1);
                trunk = Math.max(trunk, crownBottom - (root.top() + 1) + 3);
            }
        }
        return trunk <= MAX_TRUNK ? trunk : 0;
    }

    /** 木はバニラのオークと同じ形、低木は幹1つを葉で包んだ形 */
    private void placeTree(WorldGenLevel level, int rootX, int rootY, int rootZ, int trunk, BlockState leaves,
                           int minX, int maxX, int minZ, int maxZ) {
        boolean bush = trunk == 1;
        int crownBottom = bush ? rootY : rootY + trunk - 3;
        int crownTop = rootY + trunk;
        for (int x = Math.max(minX, rootX - TREE_REACH); x <= Math.min(maxX, rootX + TREE_REACH); x++) {
            for (int z = Math.max(minZ, rootZ - TREE_REACH); z <= Math.min(maxZ, rootZ + TREE_REACH); z++) {
                int offX = Math.abs(x - rootX);
                int offZ = Math.abs(z - rootZ);
                if (offX == 0 && offZ == 0) {
                    set(level, x, rootY - 1, z, Blocks.DIRT.defaultBlockState());
                    for (int y = rootY; y < rootY + trunk; y++) set(level, x, y, z, Blocks.OAK_LOG.defaultBlockState());
                }
                int ground = shape.column(x - center.getX(), z - center.getZ()).top();
                for (int y = Math.max(crownBottom, ground + 1); y <= crownTop; y++) {
                    int reach = y >= crownTop - (bush ? 0 : 1) ? 1 : TREE_REACH;
                    if (offX > reach || offZ > reach) continue;
                    if (offX == reach && offZ == reach && (y == crownTop || hash(x, y, z) < 0.5)) continue;
                    if (level.getBlockState(new BlockPos(x, center.getY() + y, z)).is(BlockTags.LOGS)) continue;
                    set(level, x, y, z, leaves);
                }
            }
        }
    }

    // ---- 素材 ----

    /**
     * 石積み。湧き水の生成条件（stone・andesite・tuffなど）に当てはまるブロックは使わない。
     * 使うと後段の地形生成で壁から水や溶岩が噴き出す。
     */
    BlockState masonry(int x, int y, int z) {
        double roll = hash(x, y, z);
        // 苔むした所とひび割れた所を、まとまったまだら模様にする。
        double patch = hash(Math.floorDiv(x, 5), 1000 + Math.floorDiv(y, 4), Math.floorDiv(z, 5));
        if (patch < 0.35) {
            return (roll < 0.5 ? Blocks.MOSSY_STONE_BRICKS : roll < 0.8 ? Blocks.MOSSY_COBBLESTONE
                    : roll < 0.9 ? Blocks.CRACKED_STONE_BRICKS : Blocks.STONE_BRICKS).defaultBlockState();
        }
        if (patch < 0.6) {
            return (roll < 0.5 ? Blocks.CRACKED_STONE_BRICKS : roll < 0.75 ? Blocks.COBBLESTONE
                    : roll < 0.9 ? Blocks.STONE_BRICKS : Blocks.MOSSY_STONE_BRICKS).defaultBlockState();
        }
        Block block = roll < 0.38 ? Blocks.STONE_BRICKS
                : roll < 0.58 ? Blocks.CRACKED_STONE_BRICKS
                : roll < 0.74 ? Blocks.MOSSY_STONE_BRICKS
                : roll < 0.86 ? Blocks.COBBLESTONE
                : roll < 0.94 ? Blocks.MOSSY_COBBLESTONE
                : Blocks.POLISHED_ANDESITE;
        return block.defaultBlockState();
    }

    private BlockState path(int x, int y, int z) {
        double roll = hash(x, y, z);
        return roll < 0.2 ? Blocks.GRASS_BLOCK.defaultBlockState()
                : roll < 0.4 ? Blocks.GRAVEL.defaultBlockState()
                : masonry(x, y + 1, z);
    }

    void fill(WorldGenLevel level, int x, int z, int from, int to) {
        for (int y = from; y <= to; y++) set(level, x, y, z, masonry(x, y, z));
    }

    void clear(WorldGenLevel level, int x, int z, int from, int to) {
        for (int y = from; y <= to; y++) set(level, x, y, z, Blocks.AIR.defaultBlockState());
    }

    void set(WorldGenLevel level, int x, int y, int z, BlockState state) {
        level.setBlock(new BlockPos(x, center.getY() + y, z), state, Block.UPDATE_CLIENTS);
    }

    /** 座標だけで決まる 0以上1未満の値。穴ごとに違う並びになるよう中心座標も混ぜる */
    double hash(int x, int y, int z) {
        long seed = Mth.getSeed(x, y, z) ^ Mth.getSeed(center.getX(), center.getY(), center.getZ()) * 0x9E3779B97F4A7C15L;
        seed = (seed ^ seed >>> 30) * 0xBF58476D1CE4E5B9L;
        seed = (seed ^ seed >>> 27) * 0x94D049BB133111EBL;
        return ((seed ^ seed >>> 31) >>> 11) * 0x1.0p-53;
    }
}
