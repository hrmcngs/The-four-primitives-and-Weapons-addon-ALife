package com.example.mawalife.entity;

import com.example.mawalife.client.BridgeBladeParticles;
import com.example.mawalife.event.BridgeCrossing;
import com.example.mawalife.worldgen.SunkenGardenShape;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.network.NetworkHooks;

/**
 * 沈んだ庭園の折れた橋に、人が近づくと現れる半透明の剣。右クリックで掴んだまま、向こう岸か
 * 別の橋の剣に狙いを合わせると、剣が砕けて瞬間移動する。掴んでいる間の処理は BridgeCrossing が行う。
 */
public class BridgeBladeEntity extends Entity {

    /** 砕けた剣が元に戻るまで ( tick ) */
    private static final int RESTORE = 40;
    /** 人がこの距離まで近づくと現れ、離れると消える。遠いと、着く前に現れ終わって見逃す */
    private static final double APPEAR = 6;
    /** 空間が割れ始めてから、剣が現れきるまで ( tick )。離れたときは逆にたどる */
    private static final int APPEAR_TIME = 18;
    /** 空間が中央から割れて広がるまでと、閉じるまで ( tick )。剣は割れきってから出てくる */
    private static final int CRACK_TIME = 5, CLOSE_TIME = 7;
    /** 剣が中央へ吸い込まれ、砕けるまで ( tick ) */
    public static final int GATHER_TIME = 10;
    /** 剣の中心からこの距離に立つ人は、剣の中にいるとみなす。OUTSIDE まで出ると剣が元に戻る */
    private static final double INSIDE = 0.25, OUTSIDE = 1;
    /** 鍔などが体に重なったとき、1 tick ごとに横へ押し出す速さ */
    private static final double SHOVE = 0.08;
    private static final byte SHATTER_EVENT = 3;
    /** 剣を掴める距離。この中に入ると、別の剣にマーカーが出る */
    public static final double REACH = 6;
    /** 別の剣に狙いが合ったとみなす角度の余弦（約8度）。狭いと、剣を狙ったつもりでもそばの岸へ飛んでしまう */
    public static final double AIM = Math.cos(Math.toRadians(8));
    public static final double AIM_RANGE = 150;
    /** これより近い岸へは移動しない。足元の橋や、すぐ横の縁を狙いに含めないため */
    private static final double MIN_DISTANCE = 32;

    private static final EntityDataAccessor<Boolean> DATA_SHATTERED =
            SynchedEntityData.defineId(BridgeBladeEntity.class, EntityDataSerializers.BOOLEAN);

    private int restoreTicks;
    /** 移動してきた人が中に立っている。その間は姿を消し、体もカーソルも当たらない */
    private boolean occupied;
    /** クライアントだけで使う、現れ具合と、砕け始めてからの時間。負なら歪んでいない */
    private int appear, appearBefore;
    private int shardAge = -1;
    /** 庭園の中心。y は地表 */
    private BlockPos center;
    /** 別の橋の剣の足元と、剣の所に立てないとき代わりに足を置くマス。同じ順に並ぶ */
    private BlockPos[] blades = {};
    private BlockPos[] landings = {};

    private final BridgeBladePart[] parts;

    public BridgeBladeEntity(EntityType<? extends BridgeBladeEntity> type, Level level) {
        super(type, level);
        parts = BridgeBladePart.create(this);
        setId(getId());
        noPhysics = true;
        setNoGravity(true);
    }

    public void setTargets(BlockPos center, BlockPos[] blades, BlockPos[] landings) {
        this.center = center;
        this.blades = blades;
        this.landings = landings;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(DATA_SHATTERED, false);
    }

    public boolean isShattered() {
        return entityData.get(DATA_SHATTERED);
    }

    public void shatter() {
        entityData.set(DATA_SHATTERED, true);
        restoreTicks = RESTORE;
        level().broadcastEntityEvent(this, SHATTER_EVENT);
        // 剣が歪む音。割れる音は GATHER_TIME のあとに鳴る。
        level().playSound(null, blockPosition(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1, 0.6F);
    }

    /** 0で見えず、1で現れきっている */
    public float appearance(float partialTick) {
        return Mth.clamp((Mth.lerp(partialTick, appearBefore, appear) - CRACK_TIME) / (APPEAR_TIME - CRACK_TIME), 0, 1);
    }

    /** 剣のまわりの空間の割れ具合。0で割れておらず、1で割れきっている */
    public float crack(float partialTick) {
        float opening, closing;
        if (shardAge >= 0) {
            opening = shardAge + partialTick;
            closing = GATHER_TIME + CLOSE_TIME - opening;
        } else {
            opening = isShattered() ? 0 : Mth.lerp(partialTick, appearBefore, appear);
            closing = APPEAR_TIME - opening;
        }
        return Mth.clamp(Math.min(opening / CRACK_TIME, closing / CLOSE_TIME), 0, 1);
    }

    /** 砕け始めてからの時間 ( tick )。GATHER_TIME で粒になって散り、そのあと空間の割れが閉じるまで続く。砕けていなければ負 */
    public float shardAge(float partialTick) {
        return shardAge < 0 ? -1 : shardAge + partialTick;
    }

    @Override
    public void handleEntityEvent(byte event) {
        if (event != SHATTER_EVENT) {
            super.handleEntityEvent(event);
            return;
        }
        shardAge = 0;
    }

    @Override
    public void tick() {
        super.tick();
        for (BridgeBladePart part : parts) part.follow(clock(0));
        // 歩いて近づいても剣にぶつかって INSIDE までは入れないので、中にいるのは移動してきた人だけ。
        occupied = isAnyoneWithin(occupied ? OUTSIDE : INSIDE);
        shoveOverlapping();
        if (!level().isClientSide) {
            if (!isShattered()) return;
            restoreTicks--;
            if (restoreTicks == RESTORE - GATHER_TIME) BridgeCrossing.playShatter((ServerLevel) level(), blockPosition());
            if (restoreTicks <= 0) entityData.set(DATA_SHATTERED, false);
            return;
        }
        if (shardAge >= 0) {
            shardAge++;
            if (shardAge == GATHER_TIME) BridgeBladeParticles.burst(this);
            if (shardAge >= GATHER_TIME + CLOSE_TIME) shardAge = -1;
        }
        if (isShattered()) appear = 0;
        appearBefore = appear;
        if (isShattered()) return;
        boolean near = !occupied && level().getNearestPlayer(this, APPEAR) != null;
        appear = Math.max(0, Math.min(APPEAR_TIME, appear + (near ? 1 : -1)));
    }

    /**
     * 剣は回って上下するので、立っている人の頭に鍔が重なることがある。ぶつかるままだと、立つ隙間がないとみなされて
     * しゃがまされる。重なった区画は当たらなくし、剣の中心から外へ押し出す。
     */
    private void shoveOverlapping() {
        for (BridgeBladePart part : parts) part.setOverlapped(false);
        if (!isSolid()) return;
        for (Player player : level().players()) {
            if (player.isSpectator() || !player.isAlive() || player.isPassenger() || distanceToSqr(player) > 9) continue;
            // しゃがんでいる人が立ち上がるときも引っかからないよう、いつも立った高さで調べる。
            AABB body = player.getDimensions(Pose.STANDING).makeBoundingBox(player.position());
            boolean overlapped = false;
            for (BridgeBladePart part : parts) {
                if (!part.getBoundingBox().intersects(body)) continue;
                part.setOverlapped(true);
                overlapped = true;
            }
            // 動かすのは、その人自身の画面。サーバーは位置を受け取るだけ。
            if (!overlapped || !level().isClientSide || !player.isLocalPlayer()) continue;
            Vec3 away = new Vec3(player.getX() - getX(), 0, player.getZ() - getZ()).normalize().scale(SHOVE);
            player.setDeltaMovement(player.getDeltaMovement().add(away));
        }
    }

    private boolean isAnyoneWithin(double distance) {
        for (Player player : level().players()) {
            if (!player.isSpectator() && player.isAlive() && Math.abs(player.getY() - getY()) < 2.5
                    && Mth.square(player.getX() - getX()) + Mth.square(player.getZ() - getZ()) < distance * distance) return true;
        }
        return false;
    }

    /** 体がぶつかり、カーソルが当たるか */
    public boolean isSolid() {
        return isWhole() && !occupied;
    }

    /** 砕けていない間は、掴むことができる */
    public boolean isWhole() {
        return !isRemoved() && !isShattered();
    }

    // ---- 当たり判定 ----

    /** 剣の向きと高さを決める時計。サーバーとクライアントで当たり判定がずれないよう、ワールドの時刻を使う */
    public float clock(float partialTick) {
        // 24000で割った余りなら、向きも高さも途切れずにつながる。
        return level().getGameTime() % 24000 + partialTick;
    }

    /** 剣の向き ( 度 ) */
    public static float spin(float clock) {
        return clock * 1.5F;
    }

    /** 足元から剣の中心までの高さ。80 tick で1往復する */
    public static float hover(float clock) {
        return 1.35F + Mth.sin(clock * Mth.TWO_PI / 80) * 0.08F;
    }

    @Override
    public boolean isMultipartEntity() {
        return true;
    }

    /** 体がぶつかるのも、クリックできるのも、剣の形に分けた区画だけ */
    @Override
    public PartEntity<?>[] getParts() {
        return parts;
    }

    /** 区画の番号は、サーバーとクライアントで揃える。普通のエンティティは正の番号なので、負なら重ならない */
    @Override
    public void setId(int id) {
        super.setId(id);
        for (int i = 0; i < parts.length; i++) parts[i].setId(-(id * 16 + i + 1));
    }

    /** 剣の芯だけを囲む */
    @Override
    protected AABB makeBoundingBox() {
        return new AABB(getX() - 0.07, getY() + 0.29, getZ() - 0.07, getX() + 0.07, getY() + 2.44, getZ() + 0.07);
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(1.5);
    }

    /** 向こう岸からもマーカーが見えるよう、遠くまで描く */
    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < AIM_RANGE * AIM_RANGE;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    // ---- 狙い ----

    /** player のカーソルが合っている、REACH までの剣。手前にブロックがあれば null */
    public static BridgeBladeEntity underCursor(Player player) {
        Vec3 eye = player.getEyePosition(), end = eye.add(player.getLookAngle().scale(REACH));
        HitResult block = player.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        double nearest = eye.distanceToSqr(block.getLocation());
        BridgeBladeEntity found = null;
        for (BridgeBladeEntity blade : player.level().getEntitiesOfClass(BridgeBladeEntity.class, player.getBoundingBox().inflate(REACH + 1), BridgeBladeEntity::isSolid)) {
            for (BridgeBladePart part : blade.parts) {
                Vec3 hit = part.getBoundingBox().clip(eye, end).orElse(null);
                if (hit == null || eye.distanceToSqr(hit) >= nearest) continue;
                nearest = eye.distanceToSqr(hit);
                found = blade;
            }
        }
        return found;
    }

    /** 狙いの先で足を置く所。別の剣なら、その剣の真ん中に立つ。別の剣を優先し、なければ向こう岸の縁を探す。どちらでもなければ null */
    public Vec3 aim(Player player) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        double best = AIM;
        int aimed = -1;
        for (int i = 0; i < blades.length; i++) {
            double match = match(eye, look, Vec3.atBottomCenterOf(blades[i]));
            if (match <= best) continue;
            best = match;
            aimed = i;
        }
        if (aimed >= 0) {
            Vec3 inside = findStanding(player, blades[aimed], 2, -2);
            return inside != null ? inside : findStanding(player, landings[aimed], 2, -2);
        }
        return aimShore(player, eye, look);
    }

    /** 視線と、feet に浮かぶ剣の真ん中がどれだけ揃っているか。1で真正面 */
    public static double match(Vec3 eye, Vec3 look, Vec3 feet) {
        return feet.add(0, 1.3, 0).subtract(eye).normalize().dot(look);
    }

    /** 視線が当たった向こう岸の所。穴の壁に当たったときや、そこに立てないときは、いちばん近い縁の上 */
    private Vec3 aimShore(Player player, Vec3 eye, Vec3 look) {
        if (center == null) return null;
        BlockHitResult hit = level().clip(new ClipContext(eye, eye.add(look.scale(AIM_RANGE)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit.getType() == HitResult.Type.MISS) return null;
        double x = hit.getLocation().x - center.getX() - 0.5;
        double z = hit.getLocation().z - center.getZ() - 0.5;
        double distance = Math.hypot(x, z);
        // 縁の少し下の絶壁から、縁の奥の列柱までを「向こう岸」とみなす。
        if (distance < SunkenGardenShape.RADIUS - 4 || distance > SunkenGardenShape.RADIUS + 20
                || hit.getLocation().y < center.getY() - 14) return null;
        if (distance > SunkenGardenShape.RADIUS + 1) {
            BlockPos seen = hit.getBlockPos().relative(hit.getDirection());
            Vec3 there = isAcross(eye, seen) ? findStanding(player, seen, 1, -4) : null;
            if (there != null) return there;
        }
        double rim = SunkenGardenShape.RADIUS + 2.5;
        BlockPos spot = new BlockPos(center.getX() + (int) Math.round(x / distance * rim), center.getY(),
                center.getZ() + (int) Math.round(z / distance * rim));
        return isAcross(eye, spot) ? findStanding(player, spot, 9, -6) : null;
    }

    private static boolean isAcross(Vec3 eye, BlockPos spot) {
        return Math.hypot(spot.getX() + 0.5 - eye.x, spot.getZ() + 0.5 - eye.z) >= MIN_DISTANCE;
    }

    /** spot の上下で、いちばん高い立てる所。塞がれたり壊されたりして立てなければ null */
    private Vec3 findStanding(Player player, BlockPos spot, int highest, int lowest) {
        // 遠くて読み込まれていないこともある。
        level().getChunk(spot);
        for (int offset = highest; offset >= lowest; offset--) {
            BlockPos feet = spot.above(offset);
            if (!level().getBlockState(feet.below()).isFaceSturdy(level(), feet.below(), Direction.UP)) continue;
            Vec3 to = Vec3.atBottomCenterOf(feet);
            // 行き先の剣にはぶつからないので、ブロックだけを見る。
            if (!level().getBlockCollisions(null, player.getDimensions(player.getPose()).makeBoundingBox(to)).iterator().hasNext()) return to;
        }
        return null;
    }

    // ---- 保存 ----

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (center == null) return;
        tag.putLong("Center", center.asLong());
        tag.putLongArray("Blades", pack(blades));
        tag.putLongArray("Landings", pack(landings));
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        long[] savedBlades = tag.getLongArray("Blades");
        long[] savedLandings = tag.getLongArray("Landings");
        if (!tag.contains("Center") || savedBlades.length != savedLandings.length) return;
        setTargets(BlockPos.of(tag.getLong("Center")), unpack(savedBlades), unpack(savedLandings));
    }

    private static long[] pack(BlockPos[] positions) {
        return java.util.Arrays.stream(positions).mapToLong(BlockPos::asLong).toArray();
    }

    private static BlockPos[] unpack(long[] positions) {
        return java.util.Arrays.stream(positions).mapToObj(BlockPos::of).toArray(BlockPos[]::new);
    }

    @Override
    public PushReaction getPistonPushReaction() {
        return PushReaction.IGNORE;
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
