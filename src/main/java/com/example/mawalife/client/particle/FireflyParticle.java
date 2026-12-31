package com.example.mawalife.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;

/** 気まぐれに向きを変えて漂い、ゆっくり明滅するホタル */
public class FireflyParticle extends TextureSheetParticle {

    private static final int FULL_BRIGHT = 0xF000F0;
    private static final int FADE = 30;
    private static final double SPEED = 0.025;
    /** 空の明るさ（夜0.2〜昼1.0）がこれを超えたら夜明けとみなす */
    private static final float DAWN = 0.6F;

    private final float blinkOffset = random.nextFloat() * Mth.TWO_PI;
    private final float blinkSpeed = Mth.TWO_PI / (50 + random.nextInt(40));
    /** 地面や水面から見た、このホタルが好む高さ。1匹ごとに違い、飛んでいる間もときどき変わる */
    private double hover = pickHover();
    private double targetX;
    private double targetY;
    private double targetZ;

    public FireflyParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
        super(level, x, y, z);
        lifetime = 160 + random.nextInt(160);
        quadSize = 0.1F + random.nextFloat() * 0.04F;
        friction = 0.95F;
        alpha = 0;
        setColor(0.78F + random.nextFloat() * 0.17F, 1, 0.35F);
        pickSprite(sprites);
    }

    @Override
    public void tick() {
        if (age % 25 == 0) {
            targetX = (random.nextDouble() * 2 - 1) * SPEED;
            if (random.nextInt(4) == 0) hover = pickHover();
            targetY = Mth.clamp((hover - heightAboveGround()) * 0.02, -SPEED, SPEED) + (random.nextDouble() * 2 - 1) * SPEED * 0.4;
            targetZ = (random.nextDouble() * 2 - 1) * SPEED;
            // 水には潜らない。
            if (!level.isEmptyBlock(BlockPos.containing(x, y - 0.4, z))) targetY = SPEED * 0.5;
        }
        xd += (targetX - xd) * 0.08;
        yd += (targetY - yd) * 0.08;
        zd += (targetZ - zd) * 0.08;
        super.tick();
        // 夜が明けたら、残りの寿命を待たずに消えていく。
        if (level.getSkyDarken(1) > DAWN && lifetime - age > FADE) age = lifetime - FADE;
        float fade = Mth.clamp(Math.min(age, lifetime - age) / (float) FADE, 0, 1);
        float blink = Mth.clamp(Mth.sin(age * blinkSpeed + blinkOffset) * 0.8F + 0.45F, 0.04F, 1);
        alpha = fade * blink;
    }

    /** 低い所を好むものが多く、最も高いもので木の梢ほど */
    private double pickHover() {
        double roll = random.nextDouble();
        return 0.5 + roll * roll * 7;
    }

    private double heightAboveGround() {
        int below = 0;
        while (below < 10 && level.isEmptyBlock(BlockPos.containing(x, y - below, z))) below++;
        return y - Mth.floor(y) + below - 1;
    }

    @Override
    protected int getLightColor(float partialTick) {
        return FULL_BRIGHT;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }
}
