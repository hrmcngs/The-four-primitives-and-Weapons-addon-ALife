package com.example.mawalife.client;

import com.example.mawalife.MawAlifeAddon;
import com.example.mawalife.entity.BridgeBladeEntity;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 橋渡しの剣が現れるときと消えるときに、剣に沿って空間に入るひび。剣の真ん中から切先と柄へ走り、ところどころで枝分かれする。
 * 描き終わった画面を写し取り、ひびのまわりの景色を四角いマスごとに少しずらして、歪ませる。
 */
@Mod.EventBusSubscriber(modid = MawAlifeAddon.MODID, value = Dist.CLIENT)
public final class BridgeBladeRift {

    /** ひびの1ドットの大きさ。ブロックの模様と同じ */
    private static final float PIXEL = 1 / 16F;
    /** ひびが真ん中から上下へ走る長さ (ドット)。剣の長さに合わせる */
    private static final int LENGTH = 16;
    /** ひびの濃さ */
    private static final float CRACK_ALPHA = 0.5F;
    /** ひびの左右で景色が歪む幅 (ブロック) */
    private static final float WIDTH = 0.34F;
    /** 景色がひびへ引き込まれる強さ */
    private static final float PULL = 0.45F;
    /** ひびを境に、左右の景色が上下へ食い違う幅 (ブロック) */
    private static final float SLIP = 0.05F;
    /** 剣よりこれだけ手前に描く */
    private static final float FORWARD = 0.3F;

    /** この画面で割れている剣と、割れ具合 */
    private static final Map<Integer, Crack> OPEN = new LinkedHashMap<>();
    private static final Map<Integer, Shape> SHAPES = new HashMap<>();
    private static RenderTarget copy;

    /** center と、剣の長さの向き up は、視点から見たもの */
    private record Crack(Vector3f center, Vector3f up, float open, int seed) {}

    private BridgeBladeRift() {}

    /** pose は剣の足元。AFTER_LEVEL で渡される行列には視点の向きが入っていないので、剣を描くときに位置を求めておく */
    static void add(BridgeBladeEntity blade, float crack, float hover, PoseStack.Pose pose) {
        OPEN.put(blade.getId(), new Crack(pose.pose().transformPosition(new Vector3f(0, hover, 0)),
                pose.pose().transformDirection(new Vector3f(0, 1, 0)), crack, blade.getId()));
    }

    @SubscribeEvent
    public static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || OPEN.isEmpty()) return;
        copyScreen();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        OPEN.forEach((id, crack) -> {
            Vector3f center = crack.center;
            float distance = center.length();
            // カメラのすぐ前や後ろでは、画面いっぱいに広がってしまう。
            if (distance > FORWARD + 0.4F && center.z < -0.3F) draw(center, 1 - FORWARD / distance, crack, event.getProjectionMatrix());
        });
        OPEN.clear();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    private static void copyScreen() {
        RenderTarget screen = Minecraft.getInstance().getMainRenderTarget();
        if (copy == null) copy = new TextureTarget(screen.width, screen.height, false, Minecraft.ON_OSX);
        else if (copy.width != screen.width || copy.height != screen.height) copy.resize(screen.width, screen.height, Minecraft.ON_OSX);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, screen.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, copy.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, screen.width, screen.height, 0, 0, copy.width, copy.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        // 空などは不透明度が0のまま写り、シェーダーに捨てられてしまうので、不透明にそろえる。
        GlStateManager._colorMask(false, false, false, true);
        GlStateManager._clearColor(0, 0, 0, 1);
        GlStateManager._clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
        GlStateManager._colorMask(true, true, true, true);
        screen.bindWrite(false);
    }

    private static void draw(Vector3f center, float nearer, Crack crack, Matrix4f projection) {
        // 剣の長さに沿って立て、横はこちらへ向ける。
        Vector3f right = sideways(crack.up, center).mul(nearer), up = new Vector3f(crack.up).mul(nearer);
        // 手前に寄せたぶん小さくして、画面の上では剣とぴったり重ねる。
        center.mul(nearer);
        Shape shape = shape(crack.seed);
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, copy.getColorTextureId());
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        int columns = Mth.ceil(WIDTH / PIXEL) + 2;
        for (int row = -LENGTH; row <= LENGTH; row++) {
            // ひびが届いた高さだけが、ひびを境に歪む。
            float open = Mth.clamp((crack.open - reached(Math.abs(row))) * 4, 0, 1) * Math.min(1, (LENGTH + 1 - Math.abs(row)) / 4F);
            if (open <= 0) continue;
            float line = shape.line[row + LENGTH];
            for (int column = -columns; column <= columns; column++) {
                float away = (column - line) * PIXEL, near = (1 - Math.abs(away) / WIDTH) * open;
                if (near <= 0) continue;
                // 外側の景色を映すと、ひびへ引き込まれて見える。
                float shiftX = away * PULL * near * 2, shiftY = Math.signum(away) * SLIP * near;
                for (int corner = 0; corner < 4; corner++) {
                    float x = (column + (corner < 2 ? -0.5F : 0.5F)) * PIXEL, y = (row + (corner == 0 || corner == 3 ? -0.5F : 0.5F)) * PIXEL;
                    Vector3f at = at(center, right, up, x, y);
                    Vector4f seen = projection.transform(new Vector4f(at(center, right, up, x + shiftX, y + shiftY), 1));
                    buffer.vertex(at.x, at.y, at.z).uv(Mth.clamp(seen.x / seen.w * 0.5F + 0.5F, 0, 1), Mth.clamp(seen.y / seen.w * 0.5F + 0.5F, 0, 1))
                            .color(1F, 1F, 1F, 1F).endVertex();
                }
            }
        }
        Tesselator.getInstance().end();

        Map<Long, Float> pixels = shape.pixels;
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        pixels.forEach((key, reached) -> {
            if (crack.open < reached) return;
            int x = (int) (key >> 32), y = key.intValue();
            pixel(buffer, center, right, up, x, y, 0.2F, 0.13F, 0.4F, CRACK_ALPHA);
            // ブロックのひびと同じく、すぐ下を明るくして、割れた縁に見せる。
            if (!pixels.containsKey(key(x, y - 1))) pixel(buffer, center, right, up, x, y - 1, 0.7F, 0.6F, 1, CRACK_ALPHA * 0.6F);
        });
        Tesselator.getInstance().end();
    }

    /** ひびの形。pixels は通るドットと、そこが割れるときの割れ具合。line は高さごとの、幹の左右のずれ (ドット) */
    private record Shape(Map<Long, Float> pixels, float[] line) {}

    /** 剣ごとに違い、同じ剣ではいつも同じ形になる */
    private static Shape shape(int seed) {
        if (SHAPES.size() > 64) SHAPES.clear();
        return SHAPES.computeIfAbsent(seed, BridgeBladeRift::create);
    }

    /** 剣の中心から上へ height ブロックの所で、ひびの幹がどれだけ横へずれているか (ブロック)。剣もこれに沿って歪む */
    static float line(int seed, float height) {
        float[] line = shape(seed).line;
        float row = Mth.clamp(height / PIXEL + LENGTH, 0, line.length - 1);
        int low = Math.min((int) row, line.length - 2);
        return Mth.lerp(row - low, line[low], line[low + 1]) * PIXEL;
    }

    /** 剣の長さの向き up と視線に直角な、画面の横向き。どちらも視点から見た向き */
    static Vector3f sideways(Vector3f up, Vector3f center) {
        return center.cross(up, new Vector3f()).normalize();
    }

    /** ひびの幹が、真ん中から step ドットの高さに届くときの割れ具合 */
    private static float reached(int step) {
        return (step + 1F) / (LENGTH + 1) * 0.8F;
    }

    private static Shape create(int seed) {
        RandomSource random = RandomSource.create(seed * 31L + 7);
        Map<Long, Float> pixels = new LinkedHashMap<>();
        float[] line = new float[LENGTH * 2 + 1];
        for (int way = -1; way <= 1; way += 2) {
            int x = 0, side = way, untilBranch = 2;
            for (int step = 0; step <= LENGTH; step++) {
                float reached = reached(step);
                int from = x;
                pixels.putIfAbsent(key(x, step * way), reached);
                if (random.nextFloat() < 0.45F) {
                    x = Mth.clamp(x + (random.nextBoolean() ? 1 : -1), -2, 2);
                    pixels.putIfAbsent(key(x, step * way), reached);
                }
                line[step * way + LENGTH] = (from + x) / 2F;
                if (--untilBranch > 0) continue;
                untilBranch = 3 + random.nextInt(3);
                side = -side;
                // 枝は剣から斜めに離れていく。先へ行くほど短い。
                int branchX = x, branchY = step * way, size = 2 + random.nextInt(4 - step * 2 / LENGTH);
                for (int i = 1; i <= size; i++) {
                    branchX += side;
                    pixels.putIfAbsent(key(branchX, branchY), reached + i * 0.04F);
                    if (random.nextFloat() < 0.6F) {
                        branchY += way;
                        pixels.putIfAbsent(key(branchX, branchY), reached + i * 0.04F);
                    }
                }
            }
        }
        return new Shape(pixels, line);
    }

    private static long key(int x, int y) {
        return (long) x << 32 | y & 0xFFFFFFFFL;
    }

    private static void pixel(BufferBuilder buffer, Vector3f center, Vector3f right, Vector3f up, int x, int y, float red, float green, float blue, float alpha) {
        for (int corner = 0; corner < 4; corner++) {
            Vector3f at = at(center, right, up, (x + (corner < 2 ? -0.5F : 0.5F)) * PIXEL, (y + (corner == 0 || corner == 3 ? -0.5F : 0.5F)) * PIXEL);
            buffer.vertex(at.x, at.y, at.z).color(red, green, blue, alpha).endVertex();
        }
    }

    private static Vector3f at(Vector3f center, Vector3f right, Vector3f up, float x, float y) {
        return new Vector3f(center).fma(x, right).fma(y, up);
    }
}
