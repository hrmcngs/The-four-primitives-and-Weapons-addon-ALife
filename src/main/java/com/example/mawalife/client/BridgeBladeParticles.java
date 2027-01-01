package com.example.mawalife.client;

import com.example.mawalife.entity.BridgeBladeEntity;
import com.example.mawalife.entity.BridgeBladePart;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** 橋渡しの剣が砕けたときの、ブロックを壊したときと同じ四角いパーティクル */
public final class BridgeBladeParticles {

    /** 剣の長さ1ブロックあたりの粒の数 */
    private static final int DENSITY = 34;

    private BridgeBladeParticles() {}

    /** 歪みきった剣の形から、粒を散らす */
    public static void burst(BridgeBladeEntity blade) {
        if (!(blade.level() instanceof ClientLevel level)) return;
        RandomSource random = level.random;
        // 描いているときと同じく、歪み始めた瞬間の向きと高さに合わせる。
        float clock = blade.clock(0) - BridgeBladeEntity.GATHER_TIME;
        float angle = BridgeBladeEntity.spin(clock) * Mth.DEG_TO_RAD, sin = Mth.sin(angle), cos = Mth.cos(angle);
        double middle = blade.getY() + BridgeBladeEntity.hover(clock);
        for (float[] box : BridgeBladePart.SHAPE) {
            int count = Math.max(2, Math.round(Math.max(box[2] - box[1], box[4] - box[3]) * DENSITY));
            for (int i = 0; i < count; i++) {
                float x = (random.nextFloat() * 2 - 1) * box[0];
                Vec3 at = BridgeBladeRenderer.gathered(x, Mth.lerp(random.nextFloat(), box[1], box[2]),
                        Mth.lerp(random.nextFloat(), box[3], box[4]), blade.tickCount);
                Minecraft.getInstance().particleEngine.add(new Fragment(level, blade.getX() + at.x * cos + at.z * sin, middle + at.y,
                        blade.getZ() - at.x * sin + at.z * cos, random));
            }
        }
    }

    private static final class Fragment extends TerrainParticle {
        Fragment(ClientLevel level, double x, double y, double z, RandomSource random) {
            super(level, x, y, z, random.nextDouble() - 0.5, random.nextDouble() - 0.5, random.nextDouble() - 0.5,
                    Blocks.AMETHYST_BLOCK.defaultBlockState());
            // アメジストの模様を、剣の青紫に寄せる。粒ごとに少し明るさを変える。
            float shade = 0.8F + random.nextFloat() * 0.2F;
            setColor(0.72F * shade, 0.78F * shade, shade);
        }

        /** 剣と同じく、夜でも光って見える */
        @Override
        public int getLightColor(float partialTick) {
            return LightTexture.FULL_BRIGHT;
        }
    }
}
