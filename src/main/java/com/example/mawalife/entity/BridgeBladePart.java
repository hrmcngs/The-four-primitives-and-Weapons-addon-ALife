package com.example.mawalife.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.entity.PartEntity;

/** 橋渡しの剣の当たり判定の1区画。刃・鍔・柄などに分け、剣の回転と浮き沈みに合わせて動かす */
public class BridgeBladePart extends PartEntity<BridgeBladeEntity> {

    /** 剣の中心からの範囲。{太さの半分, 下端, 上端, 手前端, 奥端}。モデル（models/entity/bridge_blade.json）の寸法に合わせる */
    public static final float[][] SHAPE = {
            { 0.017F, -1.057F, 0.341F, -0.061F, 0.061F }, // 刃
            { 0.044F, 0.341F, 0.551F, -0.070F, 0.070F }, // 鍔の中心
            { 0.032F, 0.551F, 0.965F, -0.032F, 0.032F }, // 柄
            { 0.035F, 0.965F, 1.083F, -0.066F, 0.066F }, // 柄頭
            // 鍔の腕。斜めを向いても箱が広がりすぎないよう、長さを分ける。
            { 0.028F, 0.457F, 0.517F, -0.158F, -0.070F },
            { 0.021F, 0.451F, 0.493F, -0.254F, -0.158F },
            { 0.014F, 0.459F, 0.493F, -0.359F, -0.254F },
            { 0.028F, 0.457F, 0.517F, 0.070F, 0.142F },
            { 0.021F, 0.451F, 0.493F, 0.142F, 0.221F },
            { 0.014F, 0.459F, 0.493F, 0.221F, 0.307F },
    };

    private final float[] shape;
    /** 立っている人に重なっている。押し出すまでの間、ぶつからないようにする */
    private boolean overlapped;

    private BridgeBladePart(BridgeBladeEntity blade, float[] shape) {
        super(blade);
        this.shape = shape;
        noPhysics = true;
    }

    static BridgeBladePart[] create(BridgeBladeEntity blade) {
        BridgeBladePart[] parts = new BridgeBladePart[SHAPE.length];
        for (int i = 0; i < parts.length; i++) parts[i] = new BridgeBladePart(blade, SHAPE[i]);
        return parts;
    }

    /** 描くときと同じ向き・高さに合わせる。箱は傾けられないので、回した形を囲む大きさにする */
    void follow(float clock) {
        float angle = BridgeBladeEntity.spin(clock) * Mth.DEG_TO_RAD, sin = Mth.sin(angle), cos = Mth.cos(angle);
        double middle = (shape[3] + shape[4]) / 2, half = (shape[4] - shape[3]) / 2;
        double wide = Math.abs(cos) * shape[0] + Math.abs(sin) * half, deep = Math.abs(sin) * shape[0] + Math.abs(cos) * half;
        double x = getParent().getX() + sin * middle, z = getParent().getZ() + cos * middle;
        double y = getParent().getY() + BridgeBladeEntity.hover(clock);
        xo = xOld = getX();
        yo = yOld = getY();
        zo = zOld = getZ();
        setPos(x, y, z);
        setBoundingBox(new AABB(x - wide, y + shape[1], z - deep, x + wide, y + shape[2], z + deep));
    }

    void setOverlapped(boolean overlapped) {
        this.overlapped = overlapped;
    }

    @Override
    public boolean isPickable() {
        return getParent().isSolid();
    }

    @Override
    public boolean canBeCollidedWith() {
        return getParent().isSolid() && !overlapped;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean is(Entity entity) {
        return this == entity || getParent() == entity;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void defineSynchedData() {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
