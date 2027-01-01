import java.util.ArrayDeque;

import com.example.mawalife.worldgen.SunkenGardenShape;
import com.example.mawalife.worldgen.SunkenGardenShape.Kind;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/** 通常地形で実際に生成し、水の侵入がなく、池と外の草原と回廊を歩いて行き来できることを確かめる */
public final class SunkenGardenSmoke {
    static final int R = SunkenGardenShape.OUTER_RADIUS + 12;
    /** 庭園では使わない、ジオードとスポナー部屋のブロック。溶岩湖は液体の検査で見つかる */
    static final java.util.Set<net.minecraft.world.level.block.Block> SPILLED = java.util.Set.of(net.minecraft.world.level.block.Blocks.SMOOTH_BASALT,
            net.minecraft.world.level.block.Blocks.CALCITE, net.minecraft.world.level.block.Blocks.AMETHYST_BLOCK, net.minecraft.world.level.block.Blocks.BUDDING_AMETHYST,
            net.minecraft.world.level.block.Blocks.SPAWNER);
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }

    public static String run(MinecraftServer server) {
        ServerLevel level = server.overworld();
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var id = new ResourceLocation("maw_alife_addon", "sunken_garden");
        var structure = registry.getHolderOrThrow(net.minecraft.resources.ResourceKey.create(Registries.STRUCTURE, id));
        var found = level.getChunkSource().getGenerator().findNearestMapStructure(
                level, net.minecraft.core.HolderSet.direct(structure), BlockPos.ZERO, 100, false);
        check(found != null, "Structure can be located");
        ChunkPos chunk = new ChunkPos(found.getFirst());
        StructureStart start = level.getChunk(chunk.x, chunk.z, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(structure.value());
        check(start != null && start.isValid(), "Valid start");
        BlockPos center = new BlockPos(chunk.getMiddleBlockX(), start.getBoundingBox().maxY() - 16, chunk.getMiddleBlockZ());
        var shape = new SunkenGardenShape(center.getX(), center.getZ());
        for (int x = (center.getX() - R) >> 4; x <= (center.getX() + R) >> 4; x++)
            for (int z = (center.getZ() - R) >> 4; z <= (center.getZ() + R) >> 4; z++) level.getChunk(x, z);
        // プレイヤーが近づいたときと同じく、予約された接続の直しを済ませる。
        for (int x = (center.getX() - R) >> 4; x <= (center.getX() + R) >> 4; x++)
            for (int z = (center.getZ() - R) >> 4; z <= (center.getZ() + R) >> 4; z++) level.getChunk(x, z).postProcessGeneration();

        int pool = 0;
        for (int dx = -R; dx <= R; dx++) for (int dz = -R; dz <= R; dz++) {
            var column = shape.column(dx, dz);
            Kind kind = column.kind();
            if (kind == Kind.OUTSIDE) continue;
            // 絶壁は最下段の床の高さから、それ以外は床から上を調べる。床下の地下水は対象外。
            boolean wall = kind == Kind.WALL || kind == Kind.APPROACH;
            for (int y = wall || kind == Kind.RAMP || kind == Kind.RAMP_SLAB ? -SunkenGardenShape.WALL_HEIGHT : column.top(); y <= 12; y++) {
                BlockPos pos = center.offset(dx, y, dz);
                var state = level.getBlockState(pos);
                check(!state.is(net.minecraft.world.level.block.Blocks.DRIPSTONE_BLOCK) && !state.is(net.minecraft.world.level.block.Blocks.POINTED_DRIPSTONE), "Dripstone at " + dx + "," + y + "," + dz);
                check(!SPILLED.contains(state.getBlock()), "Terrain feature spilled into the garden: " + state + " at " + dx + "," + y + "," + dz);
                // キノコは根元ではなく明るさで生存判定が変わるため除く。
                check(state.isAir() || state.getBlock() instanceof net.minecraft.world.level.block.MushroomBlock || state.canSurvive(level, pos), "Floating " + state + " at " + dx + "," + y + "," + dz);
                var fluid = state.getFluidState();
                if (fluid.isEmpty()) continue;
                if (kind == Kind.POOL && y < -SunkenGardenShape.DEPTH) { pool++; continue; }
                check(false, "Unexpected fluid at " + dx + "," + y + "," + dz + " " + kind);
            }
        }
        int rubble = 0, sunken = 0;
        int columns = 0, shallowest = Integer.MAX_VALUE, deepest = 0;
        for (int dx = -9; dx <= 9; dx++) for (int dz = -9; dz <= 9; dz++) {
            if (shape.column(dx, dz).kind() == Kind.RUBBLE) rubble++;
            if (shape.column(dx, dz).kind() != Kind.POOL) continue;
            if (Math.hypot(dx, dz) >= SunkenGardenShape.POOL_RADIUS) sunken++;
            int depth = 0;
            while (!level.getFluidState(center.offset(dx, -SunkenGardenShape.DEPTH - 1 - depth, dz)).isEmpty()) depth++;
            check(depth >= 1 && depth <= SunkenGardenShape.MAX_POOL_DEPTH, "Pool column " + dx + "," + dz + " depth " + depth);
            columns += depth;
            shallowest = Math.min(shallowest, depth);
            deepest = Math.max(deepest, depth);
        }
        check(pool == columns, "No water under the pool floor: " + pool + "/" + columns);
        check(deepest <= 3 && deepest > shallowest, "Pool floor is slightly collapsed: " + shallowest + ".." + deepest);
        check(rubble >= 3 && sunken >= 3, "Pool rim is partly collapsed: " + rubble + " rubble, " + sunken + " sunken");

        int breached = 0;
        for (int dx = -R; dx <= R; dx++) for (int dz = -R; dz <= R; dz++) {
            if (!SunkenGardenShape.isWallTop(dx, dz) || shape.column(dx, dz).kind() != Kind.WALL || shape.breachDrop(dx, dz) < 3) continue;
            BlockPos top = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, center.offset(dx, 0, dz));
            if (top.getY() <= level.getChunkSource().getGenerator().getFirstOccupiedHeight(top.getX(), top.getZ(), net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, level, level.getChunkSource().randomState())) breached++;
        }
        check(breached > 40, "Cliff top has fallen in places: " + breached);

        int wallTop = 0, bare = 0;
        for (int dx = -R; dx <= R; dx++) for (int dz = -R; dz <= R; dz++) {
            double distance = Math.hypot(dx, dz);
            if (distance < SunkenGardenShape.RADIUS || distance >= SunkenGardenShape.RADIUS + 5 || shape.column(dx, dz).kind() != Kind.WALL) continue;
            wallTop++;
            BlockPos surface = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, center.offset(dx, 0, dz)).below();
            if (level.getBlockState(surface).is(net.minecraft.tags.BlockTags.DIRT)) bare++;
        }
        check(wallTop > 1500 && bare == 0, "Wall top is stone as wide as the gallery: " + bare + "/" + wallTop + " bare");

        int hollow = 0, supports = 0, stumps = 0, broken = 0;
        for (int dx = -R; dx <= R; dx++) for (int dz = -R; dz <= R; dz++) {
            var column = shape.column(dx, dz);
            if (column.kind() == Kind.BROKEN_RAMP) {
                broken++;
                if (shape.brokenRampPillarTop(dx, dz) > -SunkenGardenShape.WALL_HEIGHT && !level.isEmptyBlock(center.offset(dx, -SunkenGardenShape.WALL_HEIGHT + 1, dz))) stumps++;
            }
            if (column.kind() != Kind.RAMP && column.kind() != Kind.RAMP_SLAB || column.top() < -SunkenGardenShape.WALL_HEIGHT + 8) continue;
            check(!level.isEmptyBlock(center.offset(dx, column.top(), dz)) && !level.isEmptyBlock(center.offset(dx, column.top() - 1, dz)), "Ramp deck at " + dx + "," + dz);
            int open = 0;
            for (int y = -SunkenGardenShape.WALL_HEIGHT + 1; y < column.top() - 1; y++) if (level.isEmptyBlock(center.offset(dx, y, dz))) open++;
            if (open == 0) supports++; else if (open >= column.top() + SunkenGardenShape.WALL_HEIGHT - 4) hollow++;
            var gap = shape.rampHollow(dx, dz, column.top());
            if (gap.bottom() > -SunkenGardenShape.WALL_HEIGHT && !level.isEmptyBlock(center.offset(dx, gap.bottom(), dz)) && level.isEmptyBlock(center.offset(dx, gap.top(), dz))) stumps++;
        }
        check(hollow > supports && supports > 30, "Ramps stand on pillars: " + hollow + " hollow, " + supports + " supports");

        check(broken > 10 && broken < hollow && stumps > 5, "Ramps and pillars are partly collapsed: " + broken + " broken, " + stumps + " stumps");

        int colonnade = 0;
        for (int dx = -R; dx <= R; dx++) for (int dz = -R; dz <= R; dz++) {
            if (Math.abs(Math.hypot(dx, dz) - 71) > 3) continue;
            if (level.getBlockState(center.offset(dx, 14, dz)).is(net.minecraft.tags.BlockTags.STONE_BRICKS)) colonnade++;
        }
        check(colonnade > 200, "Colonnade stands around the pit: " + colonnade);

        stairs(level, center, shape);
        blades(level, center, start, shape.bridges().size());
        trees(level, center, shape);
        nightMoss(level, center);

        walk(level, center);
        spawns(level, center);
        carts(level, center, shape, start);
        return "PASS";
    }

    /** 2〜5本の橋それぞれに剣が1つあり、別の剣と向こう岸を狙えて、着く所に立てること */
    static void blades(ServerLevel level, BlockPos center, StructureStart start, int bridges) {
        System.out.println("GARDEN BRIDGES " + bridges);
        check(bridges >= 2 && bridges <= 5, "Number of bridges: " + bridges);
        var type = com.example.mawalife.entity.BridgeBladeEntity.class;
        var area = new net.minecraft.world.phys.AABB(center).inflate(R, 30, R);
        var blades = level.getEntitiesOfClass(type, area);
        check(blades.size() == bridges, "A blade floats on each bridge: " + blades.size());
        var player = net.minecraftforge.common.util.FakePlayerFactory.getMinecraft(level);
        int shores = 0;
        for (var blade : blades) {
            check(!Double.isNaN(stand(level, blade.blockPosition())), "Blade stands on the bridge " + blade.position());
            var saved = new net.minecraft.nbt.CompoundTag();
            check(blade.save(saved) && saved.getLongArray("Landings").length == bridges - 1, "Blade is saved with its targets");
            var out = new net.minecraft.world.phys.Vec3(blade.getX() - center.getX(), 0, blade.getZ() - center.getZ()).normalize();
            player.setPos(blade.position().add(out.scale(2.5)));
            for (var other : blades) {
                if (other == blade) continue;
                player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, other.position().add(0, 1.3, 0));
                var to = blade.aim(player);
                check(to != null && other.position().distanceTo(to) < 0.01, "Arrives inside the blade " + other.position() + " from " + blade.position() + ": " + to);
                check(!Double.isNaN(stand(level, BlockPos.containing(to))), "Room to stand at " + to);
            }
            for (int degrees = 0; degrees < 360; degrees += 10) {
                player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, new net.minecraft.world.phys.Vec3(
                        center.getX() + Math.cos(Math.toRadians(degrees)) * 57, center.getY() - 1, center.getZ() + Math.sin(Math.toRadians(degrees)) * 57));
                var to = blade.aim(player);
                if (to == null) continue;
                check(Math.hypot(to.x - player.getX(), to.z - player.getZ()) > 20, "Shore is across the pit: " + to);
                shores++;
                check(!Double.isNaN(stand(level, BlockPos.containing(to))), "Room to stand at " + to);
            }
            player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, player.position().add(0, 100, 0));
            check(blade.aim(player) == null, "Sky is not a target");
            player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, player.position().add(out));
            check(blade.aim(player) == null, "Own bridge is not a target");
        }
        check(shores > bridges * 10, "Most of the far shore can be aimed at: " + shores + " of " + bridges * 36);
        System.out.println("GARDEN SHORES " + shores);
        var blade = blades.get(0);
        blade.shatter();
        check(!blade.isWhole(), "A shattered blade cannot be grabbed");
        for (int tick = 0; tick < 60; tick++) blade.tick();
        check(blade.isWhole() && !blade.isRemoved(), "Blade returns to the bridge");
        ChunkPos chunk = new ChunkPos(blade.blockPosition());
        start.placeInChunk(level, level.structureManager(), level.getChunkSource().getGenerator(), level.random,
                new net.minecraft.world.level.levelgen.structure.BoundingBox(chunk.getMinBlockX(), level.getMinBuildHeight(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxBuildHeight(), chunk.getMaxBlockZ()), chunk);
        check(level.getEntitiesOfClass(type, area).size() == bridges, "Blades are not duplicated");
    }

    /** 東西南北の階段が上の段を掘り込んで1ブロックずつ上り、踊り場が両脇の段と同じ高さであること */
    static void stairs(ServerLevel level, BlockPos center, SunkenGardenShape shape) {
        for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            var across = side.getClockWise();
            int previous = -SunkenGardenShape.DEPTH, steps = 0;
            for (int along = SunkenGardenShape.PLAZA_RADIUS; along < SunkenGardenShape.RADIUS - 3; along++) {
                int x = side.getStepX() * along, z = side.getStepZ() * along;
                var column = shape.column(x, z);
                String at = " at " + x + "," + z;
                check(column.kind() == Kind.STAIR || column.kind() == Kind.PATH, "Walkway is " + column.kind() + at);
                check(column.top() - previous == (column.kind() == Kind.STAIR ? 1 : 0), "Walkway rises evenly" + at);
                previous = column.top();
                if (column.kind() == Kind.STAIR) steps++;
                for (int offset = -1; offset <= 1; offset++) {
                    var state = level.getBlockState(center.offset(x + across.getStepX() * offset, column.top(), z + across.getStepZ() * offset));
                    check(column.kind() == Kind.STAIR ? state.is(net.minecraft.tags.BlockTags.STAIRS) : !state.isAir(), "Walkway block " + state + at);
                }
                int inside = (along - SunkenGardenShape.PLAZA_RADIUS) % SunkenGardenShape.TERRACE_WIDTH;
                int sunk = Math.max(0, SunkenGardenShape.TERRACE_STEP - 1 - inside);
                for (int offset : new int[] { -4, 4 }) {
                    var flank = shape.column(x + across.getStepX() * offset, z + across.getStepZ() * offset);
                    if (flank.kind() == Kind.GRASS) check(flank.top() - column.top() == sunk, "Walkway is cut into the terrace" + at + ": " + column.top() + " / " + flank.top());
                }
            }
            check(steps >= 20, "Stairs climb the terraces: " + steps);
        }
    }

    /** 庭園の木が十分あり、枝葉がどの側も欠けていないこと。自然に生えた木は葉が PERSISTENT でないので対象外 */
    static void trees(ServerLevel level, BlockPos center, SunkenGardenShape shape) {
        int tall = 0, bushes = 0;
        for (int dx = -R; dx <= R; dx++) for (int dz = -R; dz <= R; dz++) {
            var column = shape.column(dx, dz);
            if (column.kind() != Kind.GRASS) continue;
            BlockPos root = center.offset(dx, column.top() + 1, dz);
            if (!level.getBlockState(root).is(net.minecraft.tags.BlockTags.LOGS)) continue;
            int trunk = 1;
            while (level.getBlockState(root.above(trunk)).is(net.minecraft.tags.BlockTags.LOGS)) trunk++;
            var above = level.getBlockState(root.above(trunk));
            if (!above.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT) || !above.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)) continue;
            if (trunk == 1) bushes++; else tall++;
            for (int below = trunk == 1 ? 1 : 2; below <= (trunk == 1 ? 1 : 3); below++) for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
                if (Math.abs(x) == 2 && Math.abs(z) == 2) continue;
                check(!level.isEmptyBlock(root.offset(x, trunk - below, z)), "Tree crown is cut at " + (dx + x) + "," + (dz + z) + " of tree " + dx + "," + dz + " trunk " + trunk);
            }
        }
        check(tall >= 12 && bushes >= 8, "Trees grow on the terraces: " + tall + " tall, " + bushes + " bushes");
        System.out.println("GARDEN TREES " + tall + " tall, " + bushes + " bushes");
    }

    /** 昼の見た目を変えない石だけが混ざり、夜に光って朝に消えること */
    static void nightMoss(ServerLevel level, BlockPos center) {
        var bricks = com.example.mawalife.init.AddonBlocks.NIGHT_MOSS_STONE_BRICKS.get();
        var cobble = com.example.mawalife.init.AddonBlocks.NIGHT_MOSS_COBBLESTONE.get();
        craft(level, net.minecraft.world.item.Items.MOSSY_STONE_BRICKS, bricks);
        craft(level, net.minecraft.world.item.Items.MOSSY_COBBLESTONE, cobble);
        int cobbles = 0;
        var lit = com.example.mawalife.block.NightMossBlock.LIT;
        var found = new java.util.ArrayList<BlockPos>();
        int pool = 0;
        for (int dx = -R; dx <= R; dx++) for (int dz = -R; dz <= R; dz++) for (int y = -SunkenGardenShape.DEPTH - 6; y <= 16; y++) {
            BlockPos pos = center.offset(dx, y, dz);
            var state = level.getBlockState(pos);
            if (!state.is(bricks) && !state.is(cobble)) continue;
            if (state.is(cobble)) cobbles++;
            check(!state.getValue(lit) && state.getLightEmission(level, pos) == 0, "Night moss starts dark");
            found.add(pos);
            if (Math.hypot(dx, dz) < SunkenGardenShape.POOL_RADIUS) pool++;
        }
        check(found.size() - pool > 50 && found.size() < 900 && pool > 20, "Night moss is mixed into the stone: " + found.size() + ", pool " + pool);
        check(cobbles > 0 && cobbles < found.size(), "Both kinds of night moss are used: " + cobbles);
        long time = level.getDayTime();
        for (boolean night : new boolean[] { true, false }) {
            level.setDayTime(night ? 18000 : 6000);
            level.updateSkyBrightness();
            for (BlockPos pos : found) level.getBlockState(pos).randomTick(level, pos, level.random);
            for (BlockPos pos : found) check((level.getBlockState(pos).getLightEmission(level, pos) > 0) == night, "Night moss at " + (night ? "night" : "day"));
        }
        level.setDayTime(time);
        level.updateSkyBrightness();
    }

    /** ヒカリゴケと合わせて作れ、壊すとそのまま手に入ること */
    static void craft(ServerLevel level, net.minecraft.world.item.Item base, net.minecraft.world.level.block.Block made) {
        var menu = new net.minecraft.world.inventory.AbstractContainerMenu(null, -1) {
            public net.minecraft.world.item.ItemStack quickMoveStack(net.minecraft.world.entity.player.Player player, int slot) { return net.minecraft.world.item.ItemStack.EMPTY; }
            public boolean stillValid(net.minecraft.world.entity.player.Player player) { return true; }
        };
        var grid = new net.minecraft.world.inventory.TransientCraftingContainer(menu, 2, 2);
        grid.setItem(0, new net.minecraft.world.item.ItemStack(base));
        grid.setItem(3, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GLOW_LICHEN));
        var recipe = level.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, grid, level);
        check(recipe.isPresent() && recipe.get().assemble(grid, level.registryAccess()).is(made.asItem()), "Craft " + made);
        var drops = net.minecraft.world.level.block.Block.getDrops(made.defaultBlockState(), level, BlockPos.ZERO, null, null, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE));
        check(drops.size() == 1 && drops.get(0).is(made.asItem()), "Drop of " + made + ": " + drops);
    }

    /** 廃坑と重なっても、線路を失ったチェスト付きトロッコも中身も残らないこと。荷物入りのトロッコは残ること */
    static void carts(ServerLevel level, BlockPos center, SunkenGardenShape shape, StructureStart start) {
        var area = new net.minecraft.world.phys.AABB(center).inflate(R, 0, R).expandTowards(0, -90, 0).expandTowards(0, 12, 0);
        var cartType = net.minecraft.world.entity.vehicle.MinecartChest.class;
        int orphans = 0;
        for (var cart : level.getEntitiesOfClass(cartType, area)) {
            BlockPos at = cart.blockPosition().subtract(center);
            // 庭園の底より下では、廃坑どうしが重なって線路が消えていることがある。
            if (!start.getBoundingBox().isInside(cart.blockPosition())) continue;
            if (shape.column(at.getX(), at.getZ()).kind() != Kind.OUTSIDE && !level.getBlockState(cart.blockPosition()).is(net.minecraft.tags.BlockTags.RAILS)) orphans++;
        }
        check(orphans == 0, "Mineshaft chest carts left in the garden: " + orphans);

        // 既存の地形に置いたときの経路。同じチャンクをもう一度生成させる。
        BlockPos spot = center.offset(3, -30, 3);
        var loot = new net.minecraft.world.entity.vehicle.MinecartChest(level, spot.getX() + 0.5, spot.getY() + 0.5, spot.getZ() + 0.5);
        loot.setLootTable(net.minecraft.world.level.storage.loot.BuiltInLootTables.ABANDONED_MINESHAFT, 1);
        var owned = new net.minecraft.world.entity.vehicle.MinecartChest(level, spot.getX() + 0.5, spot.getY() + 3.5, spot.getZ() + 0.5);
        owned.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND));
        level.addFreshEntity(loot);
        level.addFreshEntity(owned);
        check(level.getEntitiesOfClass(cartType, area).containsAll(java.util.List.of(loot, owned)), "Test carts are visible");
        ChunkPos chunk = new ChunkPos(spot);
        start.placeInChunk(level, level.structureManager(), level.getChunkSource().getGenerator(), level.random,
                new net.minecraft.world.level.levelgen.structure.BoundingBox(chunk.getMinBlockX(), level.getMinBuildHeight(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxBuildHeight(), chunk.getMaxBlockZ()), chunk);
        check(loot.isRemoved(), "Untouched loot cart is removed");
        check(!owned.isRemoved(), "Cart with a player's items is kept");
        int items = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(spot).inflate(8)).size();
        check(items == 0, "Loot does not spill: " + items);
    }

    /** 同じ草地でも、列柱の内側だけ動物が湧けないこと */
    static void spawns(ServerLevel level, BlockPos center) {
        int inside = 0, outside = 0;
        for (int dx = -90; dx <= 90; dx++) for (int dz = -90; dz <= 90; dz++) {
            double distance = Math.hypot(dx, dz);
            if (distance > 90) continue;
            level.getChunk(center.offset(dx, 0, dz));
            BlockPos pos = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, center.offset(dx, 0, dz));
            if (!level.getBlockState(pos.below()).is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK)) continue;
            for (var reason : new net.minecraft.world.entity.MobSpawnType[] { net.minecraft.world.entity.MobSpawnType.NATURAL, net.minecraft.world.entity.MobSpawnType.CHUNK_GENERATION }) {
                boolean allowed = net.minecraft.world.entity.SpawnPlacements.checkSpawnRules(net.minecraft.world.entity.EntityType.COW, level, reason, pos, level.random);
                if (distance <= 74) { inside++; check(!allowed, "Cow can spawn at " + dx + "," + dz + " by " + reason); }
                else if (allowed) outside++;
            }
        }
        check(inside > 1000, "Grass inside was checked: " + inside);
        check(outside > 100, "Cows still spawn outside: " + outside);
    }

    /** 足元が y のマスに立ったときの足の高さ。立てなければ NaN */
    static double stand(ServerLevel level, BlockPos pos) {
        double top = top(level, pos);
        if (top > 0.5 || top(level, pos.above()) > 0) return Double.NaN;
        if (top > 0) return top(level, pos.above(2)) > 0 ? Double.NaN : pos.getY() + top;
        return top(level, pos.below()) == 1 ? pos.getY() : Double.NaN;
    }

    static double top(ServerLevel level, BlockPos pos) {
        var shape = level.getBlockState(pos).getCollisionShape(level, pos);
        return shape.isEmpty() ? 0 : shape.max(net.minecraft.core.Direction.Axis.Y);
    }

    /** 1段までの昇り降りだけで、池から外の草原と回廊の全階を回れるか。昇降とも同じ条件なので逆向きも通れる */
    static void walk(ServerLevel level, BlockPos center) {
        var seen = new java.util.HashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        BlockPos first = center.offset(SunkenGardenShape.POOL_RADIUS + 1, -SunkenGardenShape.DEPTH + 1, 0);
        seen.add(first);
        queue.add(first);
        boolean outside = false;
        while (!queue.isEmpty()) {
            BlockPos at = queue.poll();
            if (Math.hypot(at.getX() - center.getX(), at.getZ() - center.getZ()) > SunkenGardenShape.OUTER_RADIUS + 2) { outside = true; continue; }
            double from = stand(level, at);
            for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) for (int y = -1; y <= 1; y++) {
                BlockPos to = at.relative(side).above(y);
                if (seen.contains(to) || !(Math.abs(stand(level, to) - from) <= 1.01)) continue;
                seen.add(to);
                queue.add(to);
            }
        }
        check(outside, "Walk between the pool and the plains");
        for (int tier = 0; tier < SunkenGardenShape.GALLERY_TIERS; tier++) for (int degrees = 0; degrees < 360; degrees += 15) {
            int x = (int) Math.round(Math.cos(Math.toRadians(degrees)) * 58), z = (int) Math.round(Math.sin(Math.toRadians(degrees)) * 58);
            boolean reached = false;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                reached |= SunkenGardenShape.isCorridor(x + dx, z + dz) && seen.contains(center.offset(x + dx, SunkenGardenShape.tierFloor(tier) + 1, z + dz));
            check(reached, "Walk to gallery tier " + tier + " at " + degrees + " degrees");
        }
    }
}
