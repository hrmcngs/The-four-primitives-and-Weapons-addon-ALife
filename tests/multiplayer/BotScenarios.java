import com.example.mawalife.entity.BridgeBladeEntity;
import com.example.mawalife.event.BridgeCrossing;

import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.phys.*;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** ボットで沈んだ庭園の橋渡しの剣を使う。maw.bots.play があれば人が入って一緒に遊べ、なければ自動で確認して終わる */
public final class BotScenarios {
    private static MinecraftServer server;
    private static ServerLevel level;
    private static BlockPos center;
    /** 狙いを合わせてから離すまで ( ミリ秒 ) */
    private static final int HOLD = 400;
    /** 橋の剣が浮かぶ所。自動の確認では先頭の4本を使う */
    private static List<Vec3> spots;
    private static final List<BotPlayer> bots = new CopyOnWriteArrayList<>();

    public static String run(MinecraftServer running) throws Exception {
        server = running;
        level = server.overworld();
        prepare();
        var clock = Executors.newSingleThreadScheduledExecutor(task -> { var thread = new Thread(task, "bot-clock"); thread.setDaemon(true); return thread; });
        clock.scheduleAtFixedRate(() -> {
            for (BotPlayer bot : bots) try { bot.tick(); } catch (Throwable failure) { failure.printStackTrace(); }
        }, 50, 50, TimeUnit.MILLISECONDS);
        if (System.getProperty("maw.bots.play") != null) play();
        test();
        return "PASS\n";
    }

    // ---- 自動の確認 ----

    private static void test() throws Exception {
        for (int i = 0; i < 4; i++) join("Bot" + (i + 1));
        for (int i = 0; i < 4; i++) stand(bots.get(i), i, 0);
        for (BotPlayer bot : bots) waitFor(bot.name + " sees the other three", () -> bot.others.size() == 3);
        say("4 players joined over the network and see each other");

        // 4人が同時に、それぞれ別の橋へ。
        // 起動直後はサーバーが遅れている。遠くの剣がまだ届いていない人には、砕けたことも届かない。
        for (int i = 0; i < 4; i++) {
            int spot = i;
            waitFor("Everybody knows the blade at bridge " + i, () -> onServer(() -> watchers(spot)) == 4);
        }
        for (BotPlayer bot : bots) { bot.shattered.clear(); bot.jumps.clear(); }
        int together = warpAll(new int[] {1, 2, 3, 0});
        check(together == 4, "All four blades were shattered at once: " + together);
        for (BotPlayer watcher : bots) {
            waitFor(watcher.name + " saw four blades shatter", () -> watcher.shattered.size() == 4);
            for (int i = 0; i < 4; i++) {
                BotPlayer mover = bots.get(i);
                Vec3 to = spots.get((i + 1) % 4);
                if (mover != watcher) waitFor(watcher.name + " saw " + mover.name + " arrive", () -> watcher.jumps.containsKey(mover.id) && watcher.jumps.get(mover.id).distanceTo(to) < 6);
            }
        }
        say("4 players warped at the same time and saw each other's blades shatter");

        // 3人が同じ橋へ同時に着く。
        for (int i = 0; i < 4; i++) stand(bots.get(i), i, 0);
        warpAll(new int[] {3, 3, 3, 0});
        say("3 players arrived on the same bridge together");

        // 1本の剣を2人が同時に掴み、ほとんど同時に離す。
        BotPlayer first = bots.get(0), second = bots.get(1);
        stand(first, 0, -0.8);
        stand(second, 0, 0.8);
        Vec3 before = second.position;
        grab(first, 0, 1);
        grab(second, 0, 2);
        Thread.sleep(HOLD);
        first.release();
        // 別々の通信なので、順番が入れ替わらないだけの間を空ける。剣はまだ砕けている途中。
        waitFor("The blade shatters", () -> onServer(() -> blade(0).isShattered()));
        second.release();
        landed(first, 1);
        check(second.position.distanceTo(before) < 0.1 && second.health == 20, "The other player stays where they were");
        warp(second, 0, 3);
        landed(second, 3);
        say("2 players grabbed one blade: one warped, the other could use it once it was whole again");

        // 掴んでいるだけでは移動せず、ほかの人が離しても移動しない。離した瞬間に合わせていた剣へ移動する。
        stand(first, 0, 0);
        stand(second, 1, 0);
        Vec3 still = first.position;
        grab(first, 0, 2);
        second.release();
        Thread.sleep(1500);
        check(first.position.distanceTo(still) < 0.1, "Holding alone does not warp");
        first.lookAt(spots.get(1).add(0, 1.3, 0));
        first.release();
        landed(first, 1);
        say("the player warps on release, to the blade aimed at in that moment");

        // 短く押しただけ、空を見て離したとき、画面を開いたときは移動しない。
        stand(first, 0, 0);
        grab(first, 0, 2);
        first.lookAt(spots.get(0).add(0, 1.3, 0));
        first.release();
        Thread.sleep(500);
        // 遠くの剣は掴めない。
        first.grab(onServer(() -> blade(1).getId()));
        first.lookAt(spots.get(2).add(0, 1.3, 0));
        Thread.sleep(HOLD);
        first.release();
        Thread.sleep(500);
        grab(first, 0, 2);
        Thread.sleep(HOLD);
        first.lookAt(first.position.add(0, 50, 0.1));
        first.release();
        Thread.sleep(500);
        grab(first, 0, 2);
        Thread.sleep(HOLD);
        first.release(true);
        Thread.sleep(500);
        check(first.position.distanceTo(still) < 0.1 && onServer(() -> blade(0).isWhole()), "Cancelled presses do nothing");
        say("a short press, releasing at the sky and opening a screen do not warp");

        // 剣が砕けてから移動するまでの間に切断し、入り直す。
        warp(first, 0, 2);
        waitFor("Shattered before the disconnect", () -> onServer(() -> !remembered("DEPARTURES").isEmpty()));
        first.drop();
        bots.remove(first);
        waitFor("The player left", () -> onServer(() -> server.getPlayerList().getPlayerByName(first.name) == null));
        BotPlayer back = join(first.name);
        Thread.sleep(500);
        landed(back, onServer(() -> player(back).position().distanceTo(spots.get(0)) < 6) ? 0 : 2);
        say("a player who disconnected while the blade shattered came back safely");

        // 剣が砕けてから移動するまでの間に死ぬ。
        stand(back, 0, 0);
        warp(back, 0, 1);
        waitFor("Died while the blade shattered", () -> onServer(() -> {
            if (remembered("DEPARTURES").isEmpty()) return false;
            player(back).kill();
            return true;
        }));
        Thread.sleep(500);
        check(onServer(() -> remembered("DEPARTURES").isEmpty() && player(back).position().distanceTo(spots.get(1)) > 20), "The dead do not warp");
        back.respawn();
        waitFor("Respawned", () -> onServer(() -> player(back) != null && player(back).isAlive()));
        Thread.sleep(500);
        stand(back, 0, 0);
        warp(back, 0, 1);
        landed(back, 1);
        say("a player who died while the blade shattered could warp again");

        // 掴んだまま切断する。
        stand(back, 0, 0);
        grab(back, 0, 1);
        back.drop();
        bots.remove(back);
        waitFor("Left while holding", () -> onServer(() -> server.getPlayerList().getPlayerByName(back.name) == null));
        stand(second, 0, 0);
        warp(second, 0, 1);
        landed(second, 1);
        waitFor("Nothing is remembered", () -> onServer(() -> remembered("HOLDS").isEmpty() && remembered("DEPARTURES").isEmpty()));
        check(onServer(() -> level.getEntitiesOfClass(BridgeBladeEntity.class, new AABB(center).inflate(80)).size()) == spots.size(), "No blade was lost");
        for (BotPlayer bot : bots) check(bot.disconnected == null, bot.name + " was disconnected: " + bot.disconnected);
        say("leaving while holding a blade leaves nothing behind");
    }

    private static Map<?, ?> remembered(String field) {
        try {
            var map = BridgeCrossing.class.getDeclaredField(field);
            map.setAccessible(true);
            return (Map<?, ?>) map.get(null);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }

    /** 全員が今いる橋の剣で一斉に移動する。同時に砕けていた剣の最大の本数を返す */
    private static int warpAll(int[] targets) throws Exception {
        // 全部の剣が戻ってから、そろって始める。
        waitFor("All blades are whole", () -> onServer(() -> shattered() == 0));
        for (int i = 0; i < 4; i++) grab(bots.get(i), i, targets[i]);
        Thread.sleep(HOLD);
        for (int i = 0; i < 4; i++) bots.get(i).release();
        int most = 0;
        boolean[] moved = new boolean[4];
        for (long end = System.currentTimeMillis() + 15000; System.currentTimeMillis() < end; Thread.sleep(20)) {
            most = Math.max(most, onServer(BotScenarios::shattered));
            boolean done = true;
            for (int i = 0; i < 4; i++) {
                if (!moved[i] && bots.get(i).position.distanceTo(spots.get(targets[i])) < 6) moved[i] = true;
                done &= moved[i];
            }
            if (done) break;
        }
        for (int i = 0; i < 4; i++) landed(bots.get(i), targets[i]);
        return most;
    }

    // ---- 人と一緒に遊ぶ ----

    private static void play() throws Exception {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL, false,
                net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent.class, event -> {
            if (!(event.getEntity() instanceof ServerPlayer human) || human.getGameProfile().getName().startsWith("Bot")) return;
            // 最初の1ティックを待ち、橋の上に、穴の中央を向いて立たせる。
            server.tell(new net.minecraft.server.TickTask(server.getTickCount() + 5, () -> {
                Vec3 to = beside(0, 0);
                double yaw = Math.toDegrees(Math.atan2(-(center.getX() + 0.5 - to.x), center.getZ() + 0.5 - to.z));
                human.teleportTo(level, to.x, to.y, to.z, (float) yaw, 0);
            }));
        });
        Random random = new Random();
        int count = Integer.getInteger("maw.bots.play");
        for (int i = 0; i < count; i++) {
            BotPlayer bot = join("Bot" + (i + 1));
            int start = (i + 1) % spots.size();
            Thread life = new Thread(() -> {
                int at = start;
                try { stand(bot, at, 0); } catch (Exception failure) { failure.printStackTrace(); }
                while (bot.disconnected == null) {
                    try {
                        Thread.sleep(1500 + random.nextInt(2500));
                        int here = at, next = (at + 1 + random.nextInt(spots.size() - 1)) % spots.size();
                        warp(bot, here, next);
                        waitFor("Warp", () -> bot.position.distanceTo(spots.get(next)) < 6);
                        at = next;
                        stand(bot, at, 0);
                    } catch (Throwable missed) {
                        // 人に剣を先に取られたときなど。同じ橋でやり直す。
                        bot.release();
                    }
                }
            }, bot.name);
            life.setDaemon(true);
            life.start();
        }
        System.out.println("BOTS READY " + port());
        while (server.isRunning()) Thread.sleep(1000);
    }

    // ---- 部品 ----

    private static void prepare() throws Exception {
        onServer(() -> {
            var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                    .getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, new ResourceLocation("maw_alife_addon", "sunken_garden")));
            var found = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(structure), BlockPos.ZERO, 100, false);
            ChunkPos chunk = new ChunkPos(found.getFirst());
            var start = level.getChunk(chunk.x, chunk.z, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(structure.value());
            center = new BlockPos(chunk.getMiddleBlockX(), start.getBoundingBox().maxY() - 16, chunk.getMiddleBlockZ());
            for (int x = center.getX() - 80 >> 4; x <= center.getX() + 80 >> 4; x++) {
                for (int z = center.getZ() - 80 >> 4; z <= center.getZ() + 80 >> 4; z++) level.setChunkForced(x, z, true);
            }
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
            level.setDayTime(6000);
            return null;
        });
        int bridges = new com.example.mawalife.worldgen.SunkenGardenShape(center.getX(), center.getZ()).bridges().size();
        if (System.getProperty("maw.bots.play") == null) check(bridges >= 4, "The test needs a garden with four bridges; choose another MAW_TEST_SEED: " + bridges);
        waitFor("All blades in the garden", () -> onServer(() -> level.getEntitiesOfClass(BridgeBladeEntity.class, new AABB(center).inflate(80)).size() == bridges));
        spots = onServer(() -> level.getEntitiesOfClass(BridgeBladeEntity.class, new AABB(center).inflate(80)).stream().map(blade -> blade.position())
                .sorted(Comparator.comparingDouble(at -> Math.atan2(at.z - center.getZ(), at.x - center.getX()))).toList());
    }

    /** 空いている所を自動で選んだときは、設定の番号が0のままなので、実際に開いた番号を調べる */
    private static int port() throws Exception {
        var field = net.minecraft.server.network.ServerConnectionListener.class.getDeclaredField("channels");
        field.setAccessible(true);
        var channels = (List<?>) field.get(server.getConnection());
        return ((java.net.InetSocketAddress) ((io.netty.channel.ChannelFuture) channels.get(0)).channel().localAddress()).getPort();
    }

    private static BotPlayer join(String name) throws Exception {
        BotPlayer bot = new BotPlayer(name, port());
        bots.add(bot);
        waitFor(name + " logs in", () -> {
            if (bot.disconnected != null) throw new AssertionError(name + " was refused: " + bot.disconnected.getString());
            return bot.id >= 0 && bot.position != null;
        });
        return bot;
    }

    /** 橋の剣の外側。side は横へのずれ */
    private static Vec3 beside(int spot, double side) {
        Vec3 blade = spots.get(spot);
        Vec3 out = new Vec3(blade.x - center.getX() - 0.5, 0, blade.z - center.getZ() - 0.5).normalize();
        return blade.add(out.scale(2.6)).add(-out.z * side, 0.05, out.x * side);
    }

    private static void stand(BotPlayer bot, int spot, double side) throws Exception {
        Vec3 to = beside(spot, side);
        onServer(() -> { player(bot).teleportTo(level, to.x, to.y, to.z, 0, 0); return null; });
        waitFor(bot.name + " moves to bridge " + spot, () -> bot.position.distanceTo(to) < 0.01 && onServer(() -> player(bot).position().distanceTo(to) < 0.01));
        Thread.sleep(100);
    }

    /** 剣を掴み、別の橋の剣に合わせて離す */
    private static void warp(BotPlayer bot, int from, int to) throws Exception {
        grab(bot, from, to);
        Thread.sleep(HOLD);
        bot.release();
    }

    /** 剣を見て右クリックを押し、押したまま別の橋の剣を見る */
    private static void grab(BotPlayer bot, int from, int to) throws Exception {
        // 砕けた剣は、元に戻るまで掴めない。
        waitFor("The blade at bridge " + from + " is there", () -> onServer(() -> blade(from).isWhole()));
        bot.lookAt(spots.get(from).add(0, 1.3, 0));
        bot.grab(onServer(() -> blade(from).getId()));
        bot.lookAt(spots.get(to).add(0, 1.3, 0));
    }

    /** 目的の橋に着き、サーバーとクライアントの位置が合い、無傷で、足元に床があること */
    private static void landed(BotPlayer bot, int spot) throws Exception {
        waitFor(bot.name + " arrives at bridge " + spot, () -> bot.position.distanceTo(spots.get(spot)) < 6
                && onServer(() -> player(bot).position().distanceTo(spots.get(spot)) < 6));
        Thread.sleep(300);
        ServerPlayer player = player(bot);
        check(player.position().distanceTo(spots.get(spot)) < 6, bot.name + " landed at bridge " + spot + ": " + player.position());
        check(player.position().distanceTo(bot.position) < 0.1, bot.name + " and the server agree: " + bot.position + " / " + player.position());
        check(player.getHealth() == 20 && bot.health == 20, bot.name + " is unhurt: " + player.getHealth());
        check(onServer(() -> !level.noCollision(player, player.getBoundingBox().move(0, -0.6, 0))), bot.name + " has ground below");
    }

    private static BridgeBladeEntity blade(int spot) {
        return level.getEntitiesOfClass(BridgeBladeEntity.class, AABB.ofSize(spots.get(spot), 2, 6, 2)).get(0);
    }

    /** 剣の情報が届いている人数 */
    private static int watchers(int spot) {
        try {
            var entities = ChunkMap.class.getDeclaredField("entityMap");
            entities.setAccessible(true);
            Object tracked = ((Map<?, ?>) entities.get(level.getChunkSource().chunkMap)).get(blade(spot).getId());
            var seenBy = tracked.getClass().getDeclaredField("seenBy");
            seenBy.setAccessible(true);
            return ((Set<?>) seenBy.get(tracked)).size();
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static int shattered() {
        return level.getEntitiesOfClass(BridgeBladeEntity.class, new AABB(center).inflate(80), BridgeBladeEntity::isShattered).size();
    }

    private static ServerPlayer player(BotPlayer bot) {
        return server.getPlayerList().getPlayerByName(bot.name);
    }

    private static <T> T onServer(Supplier<T> task) {
        return server.submit(task).join();
    }

    private static void waitFor(String what, BooleanSupplier ready) throws InterruptedException {
        for (long end = System.currentTimeMillis() + 60000; System.currentTimeMillis() < end; Thread.sleep(20)) if (ready.getAsBoolean()) return;
        throw new AssertionError("Timed out: " + what);
    }

    private static void check(boolean passed, String what) {
        if (!passed) throw new AssertionError(what);
    }

    private static void say(String done) {
        System.out.println("MULTI ok: " + done);
    }
}
