package com.example.mawalife.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * 沈んだ庭園の形状。中心からの相対座標と、中心ごとに決まる坂道の位置だけで決まり、
 * Minecraftには依存しない。
 *
 * 高さは地表ブロックを0とする相対値。チャンクごとに分割して生成されるため、
 * どの列も隣の列の生成状況を参照せずに計算できる必要がある。
 */
public final class SunkenGardenShape {

    /** 大穴の半径 */
    public static final int RADIUS = 56;
    /** 外周の絶壁の高さ */
    public static final int WALL_HEIGHT = 35;
    public static final int TERRACES = 8;
    public static final int TERRACE_WIDTH = 5;
    public static final int TERRACE_STEP = 3;
    /** 最下層の広場の半径 */
    public static final int PLAZA_RADIUS = RADIUS - TERRACES * TERRACE_WIDTH;
    public static final int POOL_RADIUS = 7;
    /** 軽く崩れた池の底の、最も深い所 */
    public static final int MAX_POOL_DEPTH = 3;
    /** 池を囲む石の縁の幅 */
    private static final int POOL_RIM = 2;
    /** 地表から広場までの深さ */
    public static final int DEPTH = WALL_HEIGHT + TERRACES * TERRACE_STEP;
    /** 絶壁の裏側に積む石材の厚み。回廊を収め、その奥で洞窟や地下水を遮る */
    public static final int WALL_LINING = 8;
    /** 床下に積む厚み */
    public static final int FLOOR_LINING = 7;
    /** 坂道の出口を周囲の地形へなじませる距離 */
    public static final int APPROACH = 8;
    public static final int OUTER_RADIUS = RADIUS + APPROACH;
    /** 絶壁の奥を一周する回廊の階数。最下階は最上段の段々畑と同じ高さ */
    public static final int GALLERY_TIERS = 2;
    /** 回廊の床から上の階の床まで */
    public static final int TIER_HEIGHT = 9;
    /** 絶壁の中ほどを一周する帯の高さ。最上階の回廊の天井でもある */
    public static final int LEDGE = -WALL_HEIGHT + GALLERY_TIERS * TIER_HEIGHT;

    private static final int RAMP_WIDTH = 3;
    /** 1ブロック上るのに進む角度 */
    private static final double RAMP_SLOPE = 78.0 / 35;
    private static final double EXIT_LANDING = 8;
    private static final double GALLERY_LANDING = 5;
    /** 2階から底へ降りる坂道の数 */
    private static final int LOWER_RAMPS = 2;
    /** 坂道の床の厚み */
    private static final int RAMP_THICKNESS = 2;
    /** 坂道を支える柱を、絶壁の柱の何本おきに立てるか */
    private static final int SUPPORT_INTERVAL = 2;
    /** 絶壁の上端が崩れ落ちている所の数と、最も深い所 */
    private static final int BREACHES = 5;
    private static final int MAX_BREACH_DEPTH = 14;
    /** 縁石が欠けている段の区間と、崩れているアーチの割合 */
    private static final double BROKEN_TERRACES = 0.35;
    private static final double BROKEN_ARCHES = 0.35;
    /** 坂道の崩れを決める区間の長さ（角度）と、何区間に1つを無傷で残すか */
    private static final double BREAK_SECTION = 9;
    private static final int INTACT_SECTION_INTERVAL = 3;
    /** 坂道が崩れても必ず残る、壁側の幅。これより狭いと歩いて通れない所ができる */
    private static final double RAMP_KEEP = 1.5;
    /** 坂道の下がこれより低い所は、空洞にせず埋める */
    private static final int MIN_RAMP_CLEARANCE = 3;
    /** 坂道どうしの間に必ず空ける角度 */
    private static final double RAMP_GAP = 8;
    /** 壊れた橋の本数 */
    public static final int MIN_BRIDGES = 2, MAX_BRIDGES = 5;
    /** 壊れた橋の、縁から折れた先までの長さ */
    private static final int MIN_BRIDGE_LENGTH = 15, MAX_BRIDGE_LENGTH = 22;
    /** 橋を等間隔からずらす幅。間隔に対する割合で、隣の橋とは必ず間が空く */
    private static final double BRIDGE_SPREAD = 0.2;
    private static final double BRIDGE_CLEARANCE = 7;
    /** 橋の下をくぐるとき、坂道がこれより低ければ頭がぶつからない */
    private static final int BELOW_BRIDGE = -12;
    private static final int STAIR_HALF_WIDTH = 2;
    private static final int WALL_SECTORS = 56;
    private static final double PILLAR_SHARE = 0.35;
    private static final int GALLERY_WIDTH = 3;

    public enum Kind { OUTSIDE, APPROACH, WALL, PILLAR, LEDGE, RAMP, RAMP_SLAB, BROKEN_RAMP, STAIR, GRASS, MASONRY, PATH, RUBBLE, POOL }

    /** top は立てる床ブロック（POOLは最も深い底、OUTSIDE/WALLは地形任せなので0）の相対高さ */
    public record Column(Kind kind, int top) {}

    /**
     * 絶壁に沿う坂道。start から direction の向きへ、bottom から top まで上る。
     * 上り口と下り口には平らな踊り場が付く。
     */
    private record Ramp(double start, int direction, int bottom, int top, double lowLanding, double highLanding) {
        double slopeEnd() {
            return lowLanding + (top - bottom) * RAMP_SLOPE;
        }

        double length() {
            return slopeEnd() + highLanding;
        }

        /** 下端から測った角度。length を超える所には坂道がない */
        double along(double angle) {
            double along = (angle - start) * direction % 360;
            return along < 0 ? along + 360 : along;
        }

        double height(double along) {
            return bottom + Math.max(0, Math.min(1, (along - lowLanding) / (slopeEnd() - lowLanding))) * (top - bottom);
        }

        boolean overlaps(Ramp other) {
            for (double at = 0; at <= length(); at++) {
                double along = other.along(start + direction * at);
                if (along <= other.length() + RAMP_GAP || along >= 360 - RAMP_GAP) return true;
            }
            return false;
        }

        boolean hitsBridge(List<Bridge> bridges) {
            for (Bridge bridge : bridges) {
                for (double offset = -BRIDGE_CLEARANCE; offset <= BRIDGE_CLEARANCE; offset++) {
                    double along = along(bridge.angle() + offset);
                    if (along <= length() && height(along) > BELOW_BRIDGE) return true;
                }
            }
            return false;
        }
    }

    /** 縁から angle の向きに、中央へ length だけ突き出して折れた橋 */
    public record Bridge(double angle, int length) {}

    /** 池の縁が崩れた所。angle を中心に、左右へ halfWidth 度ずつ広がる */
    private record PoolBreak(double angle, double halfWidth) {}

    /** 絶壁の上端が崩れ落ちた所。angle を中心に、左右へ halfWidth 度ずつ広がる */
    private record Breach(double angle, double halfWidth, double depth) {}

    private final List<Bridge> bridges = new ArrayList<>();
    private final List<Breach> breaches = new ArrayList<>();

    private final long seed;
    private final List<PoolBreak> poolBreaks = new ArrayList<>();

    /** 先頭は地上から2階へ、残りは2階から底へ降りる坂道 */
    private final List<Ramp> ramps = new ArrayList<>();

    /** 橋と坂道の位置と向きは穴の中心座標から決まり、同じ穴なら何度作っても同じになる */
    public SunkenGardenShape(int centerX, int centerZ) {
        seed = centerX * 341873128712L + centerZ * 132897987541L;
        SplittableRandom random = new SplittableRandom(seed);
        int count = MIN_BRIDGES + random.nextInt(MAX_BRIDGES - MIN_BRIDGES + 1);
        double first = random.nextDouble() * 360;
        for (int i = 0; i < count; i++) {
            double angle = first + (i + (random.nextDouble() * 2 - 1) * BRIDGE_SPREAD) * 360 / count;
            bridges.add(new Bridge((angle + 360) % 360, MIN_BRIDGE_LENGTH + random.nextInt(MAX_BRIDGE_LENGTH - MIN_BRIDGE_LENGTH + 1)));
        }
        while (ramps.size() <= LOWER_RAMPS) {
            boolean upper = ramps.isEmpty();
            Ramp ramp = new Ramp(random.nextDouble() * 360, random.nextBoolean() ? 1 : -1,
                    tierFloor(upper ? 1 : 0), upper ? 0 : tierFloor(1),
                    upper ? GALLERY_LANDING : 0, upper ? EXIT_LANDING : GALLERY_LANDING);
            if (!ramp.hitsBridge(bridges) && ramps.stream().noneMatch(ramp::overlaps)) ramps.add(ramp);
        }
        // 橋の付け根と、地上へ出る坂道のある所は崩さない。
        for (int attempt = 0; attempt < 200 && breaches.size() < BREACHES; attempt++) {
            Breach breach = new Breach(random.nextDouble() * 360, 7 + random.nextDouble() * 8,
                    MAX_BREACH_DEPTH * (0.6 + random.nextDouble() * 0.4));
            if (isBreachAllowed(breach)) breaches.add(breach);
        }
        // 東西南北の階段の前は残し、その間の4か所のうち3か所を崩す。
        int intact = random.nextInt(4);
        for (int quarter = 0; quarter < 4; quarter++) {
            if (quarter == intact) continue;
            poolBreaks.add(new PoolBreak(quarter * 90 + 37 + random.nextDouble() * 16, 16 + random.nextDouble() * 12));
        }
    }

    private boolean isBreachAllowed(Breach breach) {
        for (Bridge bridge : bridges) {
            if (apart(bridge.angle(), breach.angle()) < breach.halfWidth() + BRIDGE_CLEARANCE) return false;
        }
        for (Breach other : breaches) {
            if (apart(other.angle(), breach.angle()) < breach.halfWidth() + other.halfWidth() + 6) return false;
        }
        Ramp exit = ramps.get(0);
        for (double offset = -breach.halfWidth() - 3; offset <= breach.halfWidth() + 3; offset++) {
            if (exit.along(breach.angle() + offset) <= exit.length()) return false;
        }
        return true;
    }

    public List<Bridge> bridges() {
        return bridges;
    }

    private static double apart(double angle, double other) {
        double apart = Math.abs(angle - other) % 360;
        return Math.min(apart, 360 - apart);
    }

    /** 絶壁の上端の崩れ具合。中央で1、崩れていない所で0 */
    public double breach(int dx, int dz) {
        double angle = angle(dx, dz);
        double strength = 0;
        for (Breach breach : breaches) strength = Math.max(strength, 1 - apart(angle, breach.angle()) / breach.halfWidth());
        return strength;
    }

    /** 絶壁の上端が崩れて低くなった高さ。穴に近いほど深い */
    public int breachDrop(int dx, int dz) {
        double angle = angle(dx, dz);
        double outward = Math.max(0, distance(dx, dz) - RADIUS);
        for (Breach breach : breaches) {
            double strength = 1 - apart(angle, breach.angle()) / breach.halfWidth();
            if (strength <= 0) continue;
            double drop = breach.depth() * Math.sqrt(strength) * (1 - outward / 7) + noise(dx, dz, 10) * 2 - 1;
            return (int) Math.max(0, Math.min(MAX_BREACH_DEPTH, Math.round(drop)));
        }
        return 0;
    }

    /** 地上への出口の中央 */
    public int exitX() {
        return (int) Math.round(Math.cos(exitAngle()) * OUTER_RADIUS);
    }

    public int exitZ() {
        return (int) Math.round(Math.sin(exitAngle()) * OUTER_RADIUS);
    }

    private double exitAngle() {
        Ramp ramp = ramps.get(0);
        return Math.toRadians(ramp.start() + ramp.direction() * (ramp.length() - EXIT_LANDING / 2));
    }

    private Ramp rampAt(double angle) {
        for (Ramp ramp : ramps) {
            if (ramp.along(angle) <= ramp.length()) return ramp;
        }
        return null;
    }

    public Column column(int dx, int dz) {
        double distance = Math.sqrt((double) dx * dx + (double) dz * dz);
        double angle = angle(dx, dz);
        Ramp ramp = distance >= RADIUS - RAMP_WIDTH && distance < OUTER_RADIUS ? rampAt(angle) : null;

        if (distance >= RADIUS) {
            if (ramp != null && ramp.top() == 0 && ramp.along(angle) >= ramp.slopeEnd()) return new Column(Kind.APPROACH, 0);
            if (distance >= RADIUS + WALL_LINING) return new Column(Kind.OUTSIDE, 0);
            return new Column(Kind.WALL, 0);
        }

        if (ramp != null) {
            if (isRampBroken(ramp, ramp.along(angle), distance, dx, dz)) return new Column(Kind.BROKEN_RAMP, -WALL_HEIGHT);
            // 半ブロック単位で上る坂道。奇数段はハーフブロックを載せる。
            int halves = (int) Math.round((ramp.height(ramp.along(angle)) - ramp.bottom()) * 2);
            return new Column(halves % 2 == 0 ? Kind.RAMP : Kind.RAMP_SLAB, ramp.bottom() + halves / 2);
        }

        if (distance >= RADIUS - 1) {
            return new Column(isPillar(angle) ? Kind.PILLAR : Kind.LEDGE, -WALL_HEIGHT);
        }

        int along = Math.max(Math.abs(dx), Math.abs(dz));
        boolean onAxis = Math.min(Math.abs(dx), Math.abs(dz)) <= STAIR_HALF_WIDTH;
        if (onAxis && along > POOL_RADIUS + 1) return walkway(along);

        if (distance < POOL_RADIUS) return new Column(Kind.POOL, -DEPTH - MAX_POOL_DEPTH - 1);
        if (distance < POOL_RADIUS + POOL_RIM) {
            // 崩れた縁は、内側が水に沈み、外側は一段低い瓦礫になる。
            double collapse = onAxis ? 0 : poolCollapse(dx, dz) * (POOL_RIM + 1);
            if (distance < POOL_RADIUS + collapse - 1) return new Column(Kind.POOL, -DEPTH - MAX_POOL_DEPTH - 1);
            if (distance < POOL_RADIUS + collapse) return new Column(Kind.RUBBLE, -DEPTH - 1);
            return new Column(Kind.MASONRY, -DEPTH);
        }
        int terrace = terrace(distance);
        if (Math.min(Math.abs(dx), Math.abs(dz)) == STAIR_HALF_WIDTH + 1 && terrace >= 0 && terrace < TERRACES - 1) {
            // 切れ込みの両脇は石で土留めする。ところどころ欠けている。
            return new Column(Kind.MASONRY, level(distance) - (noise(dx, dz, 18) < 0.25 ? 1 : 0));
        }
        boolean edge = terrace >= 0 && distance < PLAZA_RADIUS + terrace * TERRACE_WIDTH + 1;
        if (edge && noise((int) (angle * distance / 300), terrace, 11) < BROKEN_TERRACES) {
            return new Column(Kind.MASONRY, level(distance) - 1 - (noise(dx, dz, 12) < 0.4 ? 1 : 0));
        }
        return new Column(edge ? Kind.MASONRY : Kind.GRASS, level(distance));
    }

    /**
     * 池から絶壁へまっすぐ延びる階段。下の段にはせり出さず、上の段を掘り込んで上る。
     * 踊り場は両脇の段と同じ高さになる。
     */
    private static Column walkway(int along) {
        int terrace = terrace(along);
        int level = level(along);
        if (terrace < 0) return new Column(Kind.PATH, level);
        int step = level - TERRACE_STEP + 1 + along - PLAZA_RADIUS - terrace * TERRACE_WIDTH;
        return step <= level ? new Column(Kind.STAIR, step) : new Column(Kind.PATH, level);
    }

    /** 坂道の下の空洞。bottom より上、top 以下が空く。空洞がなければ両方とも床の高さ */
    public record Hollow(int bottom, int top) {}

    /**
     * 坂道の下のうち、柱が立つ所と、低くてくぐれない所は埋まる。
     * 折れた柱は、根元の残骸と、坂道から垂れ下がる残骸に分かれる。rampTop は坂道の床の高さ。
     */
    public Hollow rampHollow(int dx, int dz, int rampTop) {
        double angle = angle(dx, dz);
        double fromSupport = sector(angle) - PILLAR_SHARE / 2;
        boolean cliffPillar = distance(dx, dz) >= RADIUS - 1 && isPillar(angle);
        int support = (int) Math.round(fromSupport / SUPPORT_INTERVAL);
        // 柱の中央からの距離。柱の両脇は床を厚くして、持ち送りにする。
        double middle = Math.abs(fromSupport - support * SUPPORT_INTERVAL);
        int bracket = middle < PILLAR_SHARE / 2 + 0.17 ? 2 : middle < PILLAR_SHARE / 2 + 0.34 ? 1 : 0;
        int bottom = -WALL_HEIGHT;
        int top = rampTop - RAMP_THICKNESS - bracket;
        if (cliffPillar || top - bottom < MIN_RAMP_CLEARANCE) return new Hollow(bottom, bottom);
        if (middle < PILLAR_SHARE / 2) {
            int index = support % (WALL_SECTORS / SUPPORT_INTERVAL);
            // 隣り合う2本のうち、どちらか1本が折れている。
            boolean broken = index % 2 == (noise(index / 2, 0, 17) < 0.5 ? 0 : 1);
            if (!broken) return new Hollow(bottom, bottom);
            int clearance = top - bottom;
            bottom += (int) (clearance * (0.1 + noise(index, 0, 2) * 0.45) + noise(dx, dz, 3) * 3);
            top -= (int) (clearance * noise(index, 0, 4) * 0.2 + noise(dx, dz, 5) * 2);
            if (top - bottom < 2) return new Hollow(-WALL_HEIGHT, -WALL_HEIGHT);
        }
        return new Hollow(bottom, top);
    }

    /** 崩れた坂道（BROKEN_RAMP）の下に残る柱の上端。柱のない所は床の高さ */
    public int brokenRampPillarTop(int dx, int dz) {
        double angle = angle(dx, dz);
        double fromSupport = sector(angle) - PILLAR_SHARE / 2;
        double middle = Math.abs(fromSupport - Math.round(fromSupport / SUPPORT_INTERVAL) * SUPPORT_INTERVAL);
        if (middle >= PILLAR_SHARE / 2) return -WALL_HEIGHT;
        Ramp ramp = rampAt(angle);
        int rampTop = (int) Math.floor(ramp.height(ramp.along(angle)));
        Hollow hollow = rampHollow(dx, dz, rampTop);
        if (hollow.top() > hollow.bottom()) return hollow.bottom();
        return Math.max(-WALL_HEIGHT, rampTop - RAMP_THICKNESS - (int) (noise(dx, dz, 1) * 4));
    }

    /** 坂道の穴側の端が崩れ落ちた所か。壁側は必ず残り、踊り場も崩れない */
    private boolean isRampBroken(Ramp ramp, double along, double distance, int dx, int dz) {
        if (along < ramp.lowLanding() + 3 || along > ramp.slopeEnd() - 3) return false;
        if (ramp.height(along) + WALL_HEIGHT < RAMP_THICKNESS + MIN_RAMP_CLEARANCE) return false;
        // 坂道を区間に分け、それぞれ別の深さで欠けさせる。
        int section = (int) (along / BREAK_SECTION);
        int id = ramps.indexOf(ramp) * 100 + section;
        int intact = (int) (noise(ramps.indexOf(ramp), 0, 6) * INTACT_SECTION_INTERVAL);
        if (section % INTACT_SECTION_INTERVAL == intact) return false;
        double middle = (section + 0.35 + noise(id, 0, 7) * 0.3) * BREAK_SECTION;
        double halfWidth = BREAK_SECTION * (0.25 + noise(id, 0, 8) * 0.25);
        double depth = (1 - Math.abs(along - middle) / halfWidth) * 2.6 + noise(dx, dz, 9) * 0.6;
        return Math.abs(along - middle) < halfWidth && distance < RADIUS - RAMP_WIDTH + Math.min(depth, RAMP_WIDTH - RAMP_KEEP);
    }

    /** 座標と穴の位置だけで決まる 0以上1未満の値 */
    private double noise(int x, int z, int salt) {
        return new SplittableRandom(seed ^ x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL ^ salt * 0x165667B19E3779F9L).nextDouble();
    }

    private static double distance(int dx, int dz) {
        return Math.sqrt((double) dx * dx + (double) dz * dz);
    }

    /** 池の縁の崩れ具合。崩れた所の中央で1、崩れていない所で0 */
    public double poolCollapse(int dx, int dz) {
        double angle = angle(dx, dz);
        double collapse = 0;
        for (PoolBreak broken : poolBreaks) {
            collapse = Math.max(collapse, 1 - Math.abs(angle - broken.angle()) / broken.halfWidth());
        }
        return collapse;
    }

    /** 内側から数えた段の番号。広場は-1 */
    private static int terrace(double distance) {
        return distance < PLAZA_RADIUS ? -1 : (int) ((distance - PLAZA_RADIUS) / TERRACE_WIDTH);
    }

    private static int level(double distance) {
        return -DEPTH + (terrace(distance) + 1) * TERRACE_STEP;
    }

    private static double sector(double angle) {
        return angle / 360 * WALL_SECTORS;
    }

    private static boolean isPillar(double angle) {
        double sector = sector(angle);
        return sector - Math.floor(sector) < PILLAR_SHARE;
    }

    // ---- 回廊 ----

    public static int tierFloor(int tier) {
        return -WALL_HEIGHT + tier * TIER_HEIGHT;
    }

    /** 絶壁の表面のすぐ奥を通る廊下か */
    public static boolean isCorridor(int dx, int dz) {
        double distance = Math.sqrt((double) dx * dx + (double) dz * dz);
        return distance >= RADIUS + 1 && distance < RADIUS + 1 + GALLERY_WIDTH;
    }

    /** 廊下と穴を隔てる壁か */
    public static boolean isGalleryFront(int dx, int dz) {
        double distance = Math.sqrt((double) dx * dx + (double) dz * dz);
        return distance >= RADIUS && distance < RADIUS + 1;
    }

    /** 地上から見える外壁の上面か。廊下とその両側の壁を合わせた幅がある */
    public static boolean isWallTop(int dx, int dz) {
        double distance = Math.sqrt((double) dx * dx + (double) dz * dz);
        return distance >= RADIUS && distance < RADIUS + GALLERY_WIDTH + 2;
    }

    /** 外壁の上面の、穴側か外側の端の列か */
    public static boolean isWallTopEdge(int dx, int dz) {
        double distance = Math.sqrt((double) dx * dx + (double) dz * dz);
        return isWallTop(dx, dz) && (distance < RADIUS + 1 || distance >= RADIUS + GALLERY_WIDTH + 1);
    }

    /** 坂道の踊り場から廊下へ出入りできる所か */
    public boolean isDoorway(int dx, int dz, int tier) {
        double angle = angle(dx, dz);
        Ramp ramp = rampAt(angle);
        return tier > 0 && ramp != null && Math.abs(ramp.height(ramp.along(angle)) - tierFloor(tier)) < 0.5;
    }

    /** 隔てる壁に開くアーチ。height は床からの高さで、柱の間に一つずつ開く */
    public boolean isArch(int dx, int dz, int tier, int height) {
        if (isDoorway(dx, dz, tier)) return height <= TIER_HEIGHT - 4;
        double angle = angle(dx, dz);
        // 坂道に塞がれる所には開けない。坂道がアーチより上を通る所には開ける。
        Ramp ramp = rampAt(angle);
        if (ramp != null) {
            int top = (int) Math.floor(ramp.height(ramp.along(angle)));
            if (top > tierFloor(tier) && top - RAMP_THICKNESS < tierFloor(tier) + TIER_HEIGHT - 2) return false;
        }
        if (isPillar(angle)) return false;
        double sector = sector(angle);
        double fromMiddle = Math.abs((sector - Math.floor(sector) - PILLAR_SHARE) / (1 - PILLAR_SHARE) * 2 - 1);
        int spring = TIER_HEIGHT - 4;
        // 崩れたアーチは、縁がぎざぎざの大きな穴になる。
        if (noise((int) sector, tier, 13) < BROKEN_ARCHES) return height <= spring + (noise(dx, dz, 14 + tier) < 0.7 ? 2 : 1);
        return height <= spring || height == spring + 1 && fromMiddle < 0.8 || height == spring + 2 && fromMiddle < 0.4;
    }

    private static double angle(int dx, int dz) {
        double angle = Math.toDegrees(Math.atan2(dz, dx));
        return angle < 0 ? angle + 360 : angle;
    }
}
