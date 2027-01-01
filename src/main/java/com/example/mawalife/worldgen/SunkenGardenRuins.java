package com.example.mawalife.worldgen;

import com.example.mawalife.entity.BridgeBladeEntity;
import com.example.mawalife.init.AddonEntities;
import com.example.mawalife.worldgen.SunkenGardenShape.Kind;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * 沈んだ庭園の地上部分。崩れたアーチ列柱、外壁の上面、穴へ突き出す壊れた橋、周囲の遺跡と瓦礫。
 *
 * 穴と違い地形は均さず、各列の地面に合わせて建てる。どこが崩れているかは座標の
 * ハッシュで決まるので、チャンクをまたいでも食い違わない。
 */
final class SunkenGardenRuins {

    /** 遺跡が広がる半径 */
    static final int EXTENT = 96;

    static final int COLONNADE_RADIUS = 71;
    private static final int PILLARS = 36;
    /** 列柱の上端。地形に関係なく高さを揃える */
    private static final int COLONNADE_TOP = 14;
    private static final int MIN_PILLAR_HEIGHT = 6;
    private static final int MAX_PILLAR_HEIGHT = 24;

    /** 橋の折れた先から、剣までと、移動してきた人が立つ所までの距離 */
    private static final int BRIDGE_BLADE = 6;
    private static final int BRIDGE_LANDING = 10;
    private static final int BRIDGE_ABUTMENT = 4;

    private static final int GATES = 6;
    /** 段々畑に倒れている柱の数 */
    private static final int FALLEN_COLUMNS = 9;

    private final SunkenGardenPiece piece;
    private final WorldGenLevel level;
    private final ChunkGenerator generator;
    private final BlockPos center;
    private final SunkenGardenShape shape;

    SunkenGardenRuins(SunkenGardenPiece piece, WorldGenLevel level, ChunkGenerator generator, BlockPos center,
                      SunkenGardenShape shape) {
        this.piece = piece;
        this.level = level;
        this.generator = generator;
        this.center = center;
        this.shape = shape;
    }

    void place(int minX, int maxX, int minZ, int maxZ) {
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                int dx = x - center.getX();
                int dz = z - center.getZ();
                double distance = Math.sqrt((double) dx * dx + (double) dz * dz);
                if (distance > EXTENT) continue;
                double angle = Math.toDegrees(Math.atan2(dz, dx));
                if (angle < 0) angle += 360;
                Kind kind = shape.column(dx, dz).kind();
                if (SunkenGardenShape.isWallTop(dx, dz) && kind == Kind.WALL) placeWallTop(x, z, dx, dz, angle);
                if (Math.abs(distance - COLONNADE_RADIUS) <= 3) placeColonnade(x, z, distance, angle);
                if (kind == Kind.OUTSIDE) placeRubble(x, z);
                if (kind == Kind.GRASS || kind == Kind.MASONRY) placeFallenStones(x, z, dx, dz, distance);
            }
        }
        for (int i = 0; i < shape.bridges().size(); i++) placeBridge(i, minX, maxX, minZ, maxZ);
        for (int i = 0; i < FALLEN_COLUMNS; i++) placeFallenColumn(i, minX, maxX, minZ, maxZ);
        for (int i = 0; i < GATES; i++) placeGate(i, minX, maxX, minZ, maxZ);
    }

    /** 外壁の上面。奥の回廊と同じ厚みの石積みで、両端の列がところどころ高く残る。崩れた区間は地面の高さになる */
    private void placeWallTop(int x, int z, int dx, int dz, double angle) {
        double state = piece.hash((int) (angle / 9), 20, 0);
        // 洞窟が開いて欠けた所は、積み直した後の地表に合わせる。
        int ground = Math.max(ground(x, z), piece.naturalSurface(level, generator, x, z, ground(x, z)));
        piece.clear(level, x, z, ground + 1, ground + 3);
        int drop = shape.breachDrop(dx, dz);
        if (drop > 0) {
            // 崩れ落ちた所。下は回廊の天井なので、そこまでは崩さない。
            int top = Math.max(SunkenGardenShape.LEDGE + 2, ground - drop);
            piece.clear(level, x, z, top + 1, ground);
            piece.fill(level, x, z, top, top);
            overgrow(x, top + 1, z);
            return;
        }
        int height = state < 0.2 ? 0 : 1;
        if (height > 0 && SunkenGardenShape.isWallTopEdge(dx, dz) && (state > 0.8 || piece.hash(x, 21, z) < 0.15)) height = 2;
        if (height > 0 && piece.hash(x, 37, z) < 0.06) height--;
        piece.fill(level, x, z, ground, ground + height);
        overgrow(x, ground + height + 1, z);
    }

    /** 崩れた石の上に苔や茂みを生やす */
    private void overgrow(int x, int y, int z) {
        double roll = piece.hash(x, 38, z);
        if (roll < 0.22) piece.set(level, x, y, z, Blocks.MOSS_CARPET.defaultBlockState());
        else if (roll < 0.27) piece.set(level, x, y, z, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
        else if (roll < 0.33) piece.set(level, x, y, z, Blocks.COBBLESTONE_SLAB.defaultBlockState());
    }

    // ---- 段々畑に落ちた石 ----

    /** 絶壁の上端が崩れた真下に積もる瓦礫の山と、段々畑に散らばる石 */
    private void placeFallenStones(int x, int z, int dx, int dz, double distance) {
        int ground = shape.column(dx, dz).top();
        if (isLog(x, ground + 1, z)) return;
        double fromPile = Math.abs(distance - (SunkenGardenShape.RADIUS - 3)) / 9;
        double pile = shape.breach(dx, dz) * 6 * (1 - fromPile) + piece.hash(x, 39, z) * 1.4 - 0.7;
        if (fromPile < 1 && shape.breach(dx, dz) > 0 && pile >= 1) {
            int height = (int) pile;
            piece.fill(level, x, z, ground + 1, ground + height);
            overgrow(x, ground + height + 1, z);
            return;
        }
        double cluster = piece.hash(Math.floorDiv(x, 4), 64, Math.floorDiv(z, 4));
        double roll = piece.hash(x, 65, z);
        if (distance < SunkenGardenShape.POOL_RADIUS + 3 || cluster >= 0.16 || roll >= 0.4) return;
        if (roll < 0.2) piece.fill(level, x, z, ground + 1, ground + 1);
        else piece.set(level, x, ground + 1, z, (roll < 0.3 ? Blocks.MOSSY_COBBLESTONE_SLAB : Blocks.STONE_BRICK_SLAB).defaultBlockState());
    }

    /** 段に沿って倒れ、いくつかに割れた柱 */
    private void placeFallenColumn(int index, int minX, int maxX, int minZ, int maxZ) {
        double radians = Math.PI * 2 * (index + piece.hash(index, 66, 0) * 0.8) / FALLEN_COLUMNS;
        int terrace = (int) (piece.hash(index, 67, 0) * SunkenGardenShape.TERRACES);
        double radius = SunkenGardenShape.PLAZA_RADIUS + terrace * SunkenGardenShape.TERRACE_WIDTH + 3;
        double cos = Math.cos(radians);
        double sin = Math.sin(radians);
        double half = 4 + piece.hash(index, 68, 0) * 3.5;
        // 段の縁とは少し斜めに倒れている。
        double lean = (piece.hash(index, 69, 0) - 0.5) * 0.35;
        int columnX = center.getX() + (int) Math.round(cos * radius);
        int columnZ = center.getZ() + (int) Math.round(sin * radius);
        int base = shape.column(columnX - center.getX(), columnZ - center.getZ()).top();
        for (int x = Math.max(minX, columnX - 9); x <= Math.min(maxX, columnX + 9); x++) {
            for (int z = Math.max(minZ, columnZ - 9); z <= Math.min(maxZ, columnZ + 9); z++) {
                double out = (x - columnX) * cos + (z - columnZ) * sin;
                double along = (z - columnZ) * cos - (x - columnX) * sin;
                double across = Math.abs(out - along * lean);
                if (Math.abs(along) > half || across > 1.3) continue;
                // 輪切りの石が、割れ目で途切れる。
                if (piece.hash((int) Math.floor((along + 20) / 1.5), 70, index) < 0.22) continue;
                var ground = shape.column(x - center.getX(), z - center.getZ());
                if (ground.kind() != Kind.GRASS || ground.top() != base || isLog(x, base + 1, z)) continue;
                int height = across < 0.7 && piece.hash(x, 71, z) < 0.8 ? 3 : 2;
                piece.fill(level, x, z, base + 1, base + height);
                if (piece.hash(x, 72, z) < 0.3) piece.set(level, x, base + height + 1, z, Blocks.MOSS_CARPET.defaultBlockState());
            }
        }
    }

    private boolean isLog(int x, int y, int z) {
        return level.getBlockState(new BlockPos(x, center.getY() + y, z)).is(BlockTags.LOGS);
    }

    // ---- 列柱 ----

    private enum Pillar { MISSING, STUMP, WHOLE }

    private Pillar pillar(int index) {
        double radians = Math.PI * 2 * index / PILLARS;
        int height = COLONNADE_TOP - naturalGround(
                center.getX() + (int) Math.round(Math.cos(radians) * COLONNADE_RADIUS),
                center.getZ() + (int) Math.round(Math.sin(radians) * COLONNADE_RADIUS));
        double roll = piece.hash(index, 22, 0);
        if (roll < 0.14 || height > MAX_PILLAR_HEIGHT) return Pillar.MISSING;
        return roll < 0.36 || height < MIN_PILLAR_HEIGHT ? Pillar.STUMP : Pillar.WHOLE;
    }

    private void placeColonnade(int x, int z, double distance, double angle) {
        double position = angle / 360 * PILLARS;
        int index = (int) Math.round(position) % PILLARS;
        double spacing = Math.PI * 2 * COLONNADE_RADIUS / PILLARS;
        double along = Math.abs(position - Math.round(position)) * spacing;
        double across = Math.abs(distance - COLONNADE_RADIUS);
        double offset = Math.max(along, across);

        if (offset <= 2.6) {
            Pillar pillar = pillar(index);
            int ground = ground(x, z);
            if (pillar == Pillar.STUMP) {
                int height = offset > 1.6 ? 1 : 3 + (int) (piece.hash(index, 23, 0) * 4) - (int) (piece.hash(x, 24, z) * 3);
                column(x, z, ground, ground + height);
            } else if (pillar == Pillar.WHOLE) {
                if (offset <= 1.6) {
                    column(x, z, ground, COLONNADE_TOP);
                } else {
                    column(x, z, ground, ground + 1);
                    piece.fill(level, x, z, Math.max(ground + 2, COLONNADE_TOP - 2), COLONNADE_TOP);
                }
            }
        }

        // 両隣の柱が残っている区間にだけアーチを渡す。
        if (offset > 1.6 && across <= 1.6) {
            int left = (int) Math.floor(position);
            if (pillar(left % PILLARS) != Pillar.WHOLE || pillar((left + 1) % PILLARS) != Pillar.WHOLE) return;
            double t = position - left;
            double state = piece.hash(left % PILLARS, 25, 0);
            double ragged = piece.hash(x, 26, z) * 0.12;
            if (state < 0.45 && t > 0.3 - ragged && t < 0.7 + ragged) return;
            int sag = (int) Math.round(Math.pow(Math.abs(t * 2 - 1), 3) * 4);
            int bottom = Math.max(ground(x, z) + 3, COLONNADE_TOP - 1 - sag);
            int top = COLONNADE_TOP + (piece.hash(x, 27, z) < 0.6 ? 1 : 0);
            piece.fill(level, x, z, bottom, top);
        }
    }

    // ---- 橋 ----

    /** 橋とその付け根が壁の上端を作り替える範囲か */
    static boolean isNearBridge(SunkenGardenShape shape, int dx, int dz) {
        for (SunkenGardenShape.Bridge bridge : shape.bridges()) {
            double radians = Math.toRadians(bridge.angle());
            double along = dx * Math.cos(radians) + dz * Math.sin(radians);
            double across = Math.abs(dz * Math.cos(radians) - dx * Math.sin(radians));
            if (along > 0 && across <= 4) return true;
        }
        return false;
    }

    /** 縁から穴の中へ突き出し、途中で折れた橋 */
    private void placeBridge(int index, int minX, int maxX, int minZ, int maxZ) {
        double radians = Math.toRadians(shape.bridges().get(index).angle());
        double cos = Math.cos(radians);
        double sin = Math.sin(radians);
        int length = shape.bridges().get(index).length();
        int inner = SunkenGardenShape.RADIUS - length;
        int outer = SunkenGardenShape.RADIUS + BRIDGE_ABUTMENT;
        Integer deck = null;
        for (int x = Math.max(minX, center.getX() - outer - 3); x <= Math.min(maxX, center.getX() + outer + 3); x++) {
            for (int z = Math.max(minZ, center.getZ() - outer - 3); z <= Math.min(maxZ, center.getZ() + outer + 3); z++) {
                int dx = x - center.getX();
                int dz = z - center.getZ();
                double along = dx * cos + dz * sin;
                double across = Math.abs(dz * cos - dx * sin);
                if (across > 2.5 || along > outer || along < inner + piece.hash(x, 28, z) * 4) continue;
                if (deck == null) deck = bridgeDeck(index);
                // 根元ほど厚い持ち送りで支える。
                double reach = Mth.clamp((along - inner) / length, 0, 1);
                int thickness = 1 + (int) Math.round(reach * reach * 6);
                if (along >= SunkenGardenShape.RADIUS) {
                    // 外壁の上に生やした苔や茂みも、宙に残らないよう一緒に取り除く。
                    piece.clear(level, x, z, deck + 1, Math.max(deck, ground(x, z)) + 4);
                    thickness = Math.max(thickness, deck - ground(x, z) + 1);
                }
                piece.fill(level, x, z, deck - thickness + 1, deck);
                if (across > 1.5 && piece.hash(x, 29, z) < 0.65) piece.fill(level, x, z, deck + 1, deck + 1);
            }
        }
        placeBridgeBlade(index, minX, maxX, minZ, maxZ);
    }

    /** 橋の床の高さ。付け根の地面に合わせる */
    private int bridgeDeck(int index) {
        double radians = Math.toRadians(shape.bridges().get(index).angle());
        return naturalGround(center.getX() + (int) Math.round(Math.cos(radians) * (SunkenGardenShape.RADIUS + 2)),
                center.getZ() + (int) Math.round(Math.sin(radians) * (SunkenGardenShape.RADIUS + 2)));
    }

    /** 橋の折れた先から fromTip だけ戻った所で、橋の上に立つマス。y は使わない */
    private BlockPos onBridge(int index, int fromTip) {
        double radians = Math.toRadians(shape.bridges().get(index).angle());
        double along = SunkenGardenShape.RADIUS - shape.bridges().get(index).length() + fromTip;
        return new BlockPos(center.getX() + (int) Math.round(Math.cos(radians) * along), 0,
                center.getZ() + (int) Math.round(Math.sin(radians) * along));
    }

    /** 折れた先に、向こう岸へ渡るための剣を浮かべる */
    private void placeBridgeBlade(int index, int minX, int maxX, int minZ, int maxZ) {
        BlockPos at = onBridge(index, BRIDGE_BLADE);
        if (at.getX() < minX || at.getX() > maxX || at.getZ() < minZ || at.getZ() > maxZ) return;
        at = at.atY(center.getY() + bridgeDeck(index) + 1);
        if (!level.getEntitiesOfClass(BridgeBladeEntity.class, new AABB(at).inflate(3)).isEmpty()) return;
        BridgeBladeEntity blade = AddonEntities.BRIDGE_BLADE.get().create(level.getLevel());
        if (blade == null) return;
        int others = shape.bridges().size() - 1;
        BlockPos[] blades = new BlockPos[others];
        BlockPos[] landings = new BlockPos[others];
        for (int i = 0; i < others; i++) {
            int other = (index + 1 + i) % (others + 1);
            int y = center.getY() + bridgeDeck(other) + 1;
            blades[i] = onBridge(other, BRIDGE_BLADE).atY(y);
            landings[i] = onBridge(other, BRIDGE_LANDING).atY(y);
        }
        blade.setTargets(center, blades, landings);
        blade.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        level.addFreshEntity(blade);
    }

    // ---- 周囲 ----

    /** 列柱の外に点在する小さな門の残骸 */
    private void placeGate(int index, int minX, int maxX, int minZ, int maxZ) {
        double radians = Math.PI * 2 * (index + piece.hash(index, 30, 0) * 0.7) / GATES;
        double radius = 82 + piece.hash(index, 31, 0) * 8;
        int gateX = center.getX() + (int) Math.round(Math.cos(radians) * radius);
        int gateZ = center.getZ() + (int) Math.round(Math.sin(radians) * radius);
        if (maxX < gateX - 4 || minX > gateX + 4 || maxZ < gateZ - 4 || minZ > gateZ + 4) return;
        boolean alongX = piece.hash(index, 32, 0) < 0.5;
        boolean broken = piece.hash(index, 33, 0) < 0.4;
        int base = naturalGround(gateX, gateZ);
        if (base + center.getY() < generator.getSeaLevel()) return;
        for (int u = -4; u <= 4; u++) {
            for (int v = -1; v <= 1; v++) {
                int x = gateX + (alongX ? u : v);
                int z = gateZ + (alongX ? v : u);
                if (x < minX || x > maxX || z < minZ || z > maxZ) continue;
                int ground = ground(x, z);
                if (Math.abs(ground - base) > 4) continue;
                if (Math.abs(u) >= 3) {
                    int top = broken && u > 0 ? ground + 1 + (int) (piece.hash(x, 34, z) * 3) : base + 6;
                    column(x, z, ground, top);
                } else if (!broken || u < 0) {
                    piece.fill(level, x, z, base + (Math.abs(u) == 2 ? 4 : 5), base + 6);
                }
            }
        }
    }

    /** 草地に転がる瓦礫と低い茂み。4ブロックの升目ごとにまとまりを作る */
    private void placeRubble(int x, int z) {
        double cluster = piece.hash(Math.floorDiv(x, 4), 35, Math.floorDiv(z, 4));
        if (cluster >= 0.12 || piece.hash(x, 36, z) >= 0.35) return;
        int ground = ground(x, z);
        BlockPos above = new BlockPos(x, center.getY() + ground + 1, z);
        if (!level.getBlockState(above.below()).is(Blocks.GRASS_BLOCK) || !level.isEmptyBlock(above)) return;
        BlockState block = cluster < 0.05 ? piece.masonry(x, ground + 1, z)
                : cluster < 0.09 ? Blocks.AZALEA.defaultBlockState()
                : Blocks.FLOWERING_AZALEA.defaultBlockState();
        piece.set(level, x, ground + 1, z, block);
    }

    // ---- 共通 ----

    /** 根元を地面に少し埋めて立てる */
    private void column(int x, int z, int ground, int top) {
        piece.clear(level, x, z, ground + 1, ground + 3);
        piece.fill(level, x, z, ground - 3, top);
    }

    /** この列の地面。水中なら水底 */
    private int ground(int x, int z) {
        return level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1 - center.getY();
    }

    /** 書き込み範囲の外でも参照できる、洞窟に削られる前の地面 */
    private int naturalGround(int x, int z) {
        return piece.naturalFloor(level, generator, x, z);
    }
}
