package com.example.mawalife.client;

import com.example.mawalife.entity.BridgeBladeEntity;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/** 人が近づくと現れる半透明の剣。本体MODの刀と同じく、回転させない箱をずらしてつないだモデルを使う */
public class BridgeBladeRenderer extends EntityRenderer<BridgeBladeEntity> {

    static final ResourceLocation MODEL = new ResourceLocation("maw_alife_addon", "entity/bridge_blade");
    private static final ResourceLocation MARKER = new ResourceLocation("maw_alife_addon", "textures/misc/bridge_blade_marker.png");
    /** 剣のモデルの中心（ブロック単位）。刃は +Y、平たい面は ±X を向く */
    private static final float CENTER_X = 0.025F, CENTER_Y = 0.725F, CENTER_Z = 1;
    /** モデルは縦に縮めて作られているので、手に持ったときと同じ比率へ戻す */
    private static final float LENGTHEN = 1.5F;
    private static final float SCALE = 1.4F;
    /** 現れきったときの不透明度 */
    private static final float ALPHA = 0.65F;
    /** 剣に掛ける色。テクスチャは淡い水色なので、青紫に寄せる */
    private static final float RED = 0.66F, GREEN = 0.56F, BLUE = 1;
    /** 剣を包む光の膜の厚みと濃さ。内側から順に描く */
    private static final float[] AURA_SIZE = { 0.018F, 0.045F }, AURA_ALPHA = { 0.2F, 0.11F };
    /** 流れる光の模様の細かさ */
    private static final float GLINT_SCALE = 3;

    /** 歪ませるとき、長い箱もなめらかに曲がるよう、この長さに刻む */
    private static final float SLICE = 0.06F;
    /** 剣の中心から切先までの長さ */
    private static final float TIP = 1.1F;
    /** 切先が中心よりどれだけ遅れて吸い込まれるか。大きいほど、真ん中が先に細くくびれる */
    private static final float LAG = 0.5F;
    /** 吸い込まれきったときに残る長さの割合 */
    private static final float CORE = 0.03F;

    /**
     * 剣そのものの歪み。空間のひびに沿って折れ曲がりながら、中心に近い所から順に中央の一点へ吸い込まれる。
     * pull は0で元の形、1で吸い込まれきった形。現れるときは逆にたどる。sideways は、ひびがずれる横の向き。
     */
    private record Form(float pull, Vector3f sideways, int seed) {
        static final Form WHOLE = new Form(0, new Vector3f(), 0);

        Vector3f bend(float x, float y, float z) {
            float distance = Mth.sqrt(x * x + y * y + z * z) / TIP;
            float pulled = Mth.clamp(pull * (1 + LAG) - distance * LAG, 0, 1);
            pulled *= pulled * (3 - 2 * pulled);
            float length = Mth.lerp(pulled, 1, CORE);
            // 長さほどには細くせず、消える直前まで歪んだ形が見えるようにする。
            float width = Mth.sqrt(Mth.sqrt(length));
            // 剣は逆さに描くので、高さは裏返っている。
            float aside = BridgeBladeRift.line(seed, -y * length) * Math.min(1, pull * 3);
            return new Vector3f(x * width, y * length, z * width).fma(aside, sideways);
        }
    }

    /** 面ごとの頂点（位置とテクスチャ座標）。中心を原点とし、大きさは描くときと同じ */
    private List<float[][]> sword;
    /** sword を縦に刻んだもの。歪ませるときだけ使う */
    private List<float[][]> sliced;
    /** 剣を一回り大きくした、光の膜の面と、それを縦に刻んだもの */
    private List<List<float[][]>> auras, slicedAuras;
    /** 隣の箱と接している面。段差からのぞく所が別の色に見えないよう、平たい面と同じ明るさで塗る */
    private Set<float[][]> joints;

    /** 色を付けず、奥行きだけを書き込む描画。RenderType の部品は継承しないと使えない */
    private static final class DepthOnly extends RenderType {
        static final RenderType TYPE = create("maw_alife_addon_depth_only", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1024, false, false,
                CompositeState.builder().setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_CULL_SHADER)
                        .setTextureState(new TextureStateShard(InventoryMenu.BLOCK_ATLAS, false, false))
                        .setLightmapState(LIGHTMAP).setOverlayState(OVERLAY).setWriteMaskState(DEPTH_WRITE).createCompositeState(false));

        private DepthOnly() {
            super("", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {});
        }
    }

    public BridgeBladeRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(BridgeBladeEntity blade, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffer, int light) {
        if (ShaderPacks.drawingShadows()) return;
        if (!blade.isShattered()) drawMarker(blade, partialTick, pose, buffer);
        float age = blade.shardAge(partialTick);
        // 砕け始めたら、回転と浮き沈みを止める。
        float clock = blade.clock(partialTick) - Math.max(0, age), hover = BridgeBladeEntity.hover(clock);
        float crack = blade.crack(partialTick);
        if (crack > 0) BridgeBladeRift.add(blade, crack, hover, pose.last());
        float appearance = blade.isShattered() ? 0 : blade.appearance(partialTick);
        float gather = age / BridgeBladeEntity.GATHER_TIME;
        if (age < 0 && appearance <= 0 || gather >= 1) return;
        if (sword == null) bake();

        // 描くのは後なので、今の位置と向きを写しておく。
        PoseStack placed = new PoseStack();
        placed.last().pose().set(pose.last().pose());
        placed.last().normal().set(pose.last().normal());
        placed.translate(0, hover, 0);
        Vector3f sideways = BridgeBladeRift.sideways(placed.last().pose().transformDirection(new Vector3f(0, 1, 0)), placed.last().pose().transformPosition(new Vector3f()));
        placed.mulPose(Axis.YP.rotationDegrees(BridgeBladeEntity.spin(clock)));
        // 切先を下に向けて浮かべる。
        placed.mulPose(Axis.XP.rotationDegrees(180));
        float pull = age >= 0 ? gather : 1 - appearance;
        Form form = pull <= 0 ? Form.WHOLE : new Form(pull, placed.last().normal().transpose(new Matrix3f()).transform(sideways), blade.getId());
        float strength = age >= 0 ? 1 : Math.min(1, appearance * 6);
        BridgeBladePass.add(blade.getId(), direct -> drawBlade(form, strength, placed.last(), direct));
    }

    /** 描く順番に意味があるので、buffer は頼んだ順に描くものでなければならない */
    private void drawBlade(Form form, float strength, PoseStack.Pose pose, MultiBufferSource buffer) {
        List<float[][]> faces = form == Form.WHOLE ? sword : sliced, bent = bend(faces, form);
        // 先に奥行きだけを描き、箱のつなぎ目や裏側の面が透けて重ならないようにする。
        drawDepth(bent, pose, buffer);
        // entityTranslucentCull は描くのが後回しにされ、光の膜の奥行きに隠れてしまう。
        VertexConsumer vertices = buffer.getBuffer(RenderType.entityTranslucent(InventoryMenu.BLOCK_ATLAS));
        // こちらを向いている側の、平たい面の向き。
        Vector3f side = new Vector3f(pose.normal().transform(new Vector3f(1, 0, 0)).z >= 0 ? 1 : -1, 0, 0);
        for (int i = 0; i < faces.size(); i++) draw(bent.get(i), joints.contains(faces.get(i)) ? side : normal(bent.get(i)), pose, vertices, ALPHA * strength);
        drawGlint(faces, bent, pose, buffer);

        // 膜どうしが重なった所だけ濃くならないよう、膜ごとに奥行きを描いてから、いちばん手前の面だけを光らせる。
        for (int i = 0; i < AURA_SIZE.length; i++) {
            List<float[][]> aura = (form == Form.WHOLE ? auras : slicedAuras).get(i), bentAura = bend(aura, form);
            drawDepth(bentAura, pose, buffer);
            VertexConsumer haze = buffer.getBuffer(BridgeBladeAura.HAZE);
            for (float[][] face : bentAura) for (float[] vertex : face) {
                haze.vertex(pose.pose(), vertex[0], vertex[1], vertex[2]).color(0.42F, 0.28F, 1, AURA_ALPHA[i] * strength).endVertex();
            }
            drawGlint(aura, bentAura, pose, buffer);
        }
    }

    private static void drawDepth(List<float[][]> bent, PoseStack.Pose pose, MultiBufferSource buffer) {
        VertexConsumer depth = buffer.getBuffer(DepthOnly.TYPE);
        // 色は付かないので、面の向きは何でもよい。
        Vector3f any = new Vector3f(0, 1, 0);
        for (float[][] face : bent) draw(face, any, pose, depth, 1);
    }

    /** 模様は歪む前の形に合わせて貼る */
    private static void drawGlint(List<float[][]> faces, List<float[][]> bent, PoseStack.Pose pose, MultiBufferSource buffer) {
        VertexConsumer glint = buffer.getBuffer(BridgeBladeAura.GLINT);
        for (int f = 0; f < faces.size(); f++) {
            float[][] face = faces.get(f), at = bent.get(f);
            for (int i = 0; i < face.length; i++) {
                glint.vertex(pose.pose(), at[i][0], at[i][1], at[i][2])
                        .uv((face[i][0] + face[i][2]) * GLINT_SCALE, face[i][1] * GLINT_SCALE).endVertex();
            }
        }
    }

    /** 吸い込まれきった瞬間に、剣の中心からの位置 (x, y, z) がどこへ動くか。描くときは剣を逆さにするので、y と z は裏返す */
    static Vec3 gathered(float x, float y, float z) {
        Vector3f at = new Form(1, Form.WHOLE.sideways, 0).bend(x, -y, -z);
        return new Vec3(at.x, -at.y, -at.z);
    }

    private static List<float[][]> bend(List<float[][]> faces, Form form) {
        if (form == Form.WHOLE) return faces;
        List<float[][]> all = new ArrayList<>(faces.size());
        for (float[][] face : faces) {
            float[][] bent = new float[face.length][];
            for (int i = 0; i < face.length; i++) {
                Vector3f at = form.bend(face[i][0], face[i][1], face[i][2]);
                bent[i] = new float[] { at.x, at.y, at.z, face[i][3], face[i][4] };
            }
            all.add(bent);
        }
        return all;
    }

    private static void draw(float[][] face, Vector3f normal, PoseStack.Pose pose, VertexConsumer vertices, float alpha) {
        Matrix4f matrix = pose.pose();
        Matrix3f normals = pose.normal();
        for (float[] vertex : face) {
            vertices.vertex(matrix, vertex[0], vertex[1], vertex[2]).color(RED, GREEN, BLUE, alpha).uv(vertex[3], vertex[4])
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                    .normal(normals, normal.x, normal.y, normal.z).endVertex();
        }
    }

    /** 箱ごとに、どの面も外へ size だけ広げる */
    private static List<float[][]> inflate(List<float[][]> sword, float size) {
        List<float[][]> inflated = new ArrayList<>();
        for (List<float[][]> box : boxes(sword)) {
            float[][] bounds = bounds(box);
            for (float[][] face : box) {
                float[][] moved = new float[face.length][];
                for (int i = 0; i < face.length; i++) {
                    moved[i] = face[i].clone();
                    for (int axis = 0; axis < 3; axis++) moved[i][axis] += face[i][axis] * 2 > bounds[0][axis] + bounds[1][axis] ? size : -size;
                }
                inflated.add(moved);
            }
        }
        return inflated;
    }

    /** 縦に長い面を、上下に刻んで分ける。分けた面も、元の面と同じく joints に入れる */
    private static List<float[][]> slice(List<float[][]> sword, Set<float[][]> joints) {
        List<float[][]> sliced = new ArrayList<>();
        for (float[][] face : List.copyOf(sword)) {
            // 0→1 と 3→2 の辺が縦になるよう、必要なら1つずらす。
            int first = Math.abs(face[1][1] - face[0][1]) >= Math.abs(face[2][1] - face[1][1]) ? 0 : 1;
            float[] a = face[first], b = face[first + 1], c = face[(first + 2) % 4], d = face[(first + 3) % 4];
            int count = Math.max(1, Math.round(Math.abs(b[1] - a[1]) / SLICE));
            for (int i = 0; i < count; i++) {
                float low = (float) i / count, high = (i + 1F) / count;
                float[][] part = { mix(a, b, low), mix(a, b, high), mix(d, c, high), mix(d, c, low) };
                sliced.add(part);
                if (joints.contains(face)) joints.add(part);
            }
        }
        return sliced;
    }

    private static float[] mix(float[] a, float[] b, float at) {
        float[] mixed = new float[a.length];
        for (int i = 0; i < a.length; i++) mixed[i] = Mth.lerp(at, a[i], b[i]);
        return mixed;
    }

    private static Vector3f normal(float[][] face) {
        Vector3f sum = new Vector3f();
        for (int i = 1; i + 1 < face.length; i++) {
            sum.add(new Vector3f(face[i][0] - face[0][0], face[i][1] - face[0][1], face[i][2] - face[0][2])
                    .cross(face[i + 1][0] - face[0][0], face[i + 1][1] - face[0][1], face[i + 1][2] - face[0][2]));
        }
        return sum.lengthSquared() < 1.0E-12F ? sum.set(0, 1, 0) : sum.normalize();
    }

    // ---- モデル ----

    private void bake() {
        BakedModel model = Minecraft.getInstance().getModelManager().getModel(MODEL);
        List<BakedQuad> quads = new ArrayList<>(model.getQuads(null, null, RandomSource.create(42)));
        for (Direction side : Direction.values()) quads.addAll(model.getQuads(null, side, RandomSource.create(42)));
        sword = new ArrayList<>();
        for (BakedQuad quad : quads) {
            int[] data = quad.getVertices();
            int size = data.length / 4;
            float[][] face = new float[4][];
            for (int i = 0; i < 4; i++) {
                int at = i * size;
                face[i] = new float[] { (Float.intBitsToFloat(data[at]) - CENTER_X) * SCALE, (Float.intBitsToFloat(data[at + 1]) - CENTER_Y) * SCALE * LENGTHEN,
                        (Float.intBitsToFloat(data[at + 2]) - CENTER_Z) * SCALE, Float.intBitsToFloat(data[at + 4]), Float.intBitsToFloat(data[at + 5]) };
            }
            sword.add(face);
        }
        joints = joints(sword);
        sliced = slice(sword, joints);
        auras = new ArrayList<>();
        slicedAuras = new ArrayList<>();
        for (float size : AURA_SIZE) {
            List<float[][]> aura = inflate(sword, size);
            auras.add(aura);
            slicedAuras.add(slice(aura, joints));
        }
    }

    private static Set<float[][]> joints(List<float[][]> sword) {
        List<List<float[][]>> boxes = boxes(sword);
        Set<float[][]> joints = Collections.newSetFromMap(new IdentityHashMap<>());
        for (List<float[][]> box : boxes) for (float[][] face : box) {
            for (List<float[][]> other : boxes) if (other != box && meets(bounds(List.of(new float[][][] { face })), bounds(other))) joints.add(face);
        }
        return joints;
    }

    /** 厚みのない face が、box の面に重なっているか */
    private static boolean meets(float[][] face, float[][] box) {
        for (int axis = 0; axis < 3; axis++) {
            if (face[1][axis] - face[0][axis] > 1.0E-4F) continue;
            int b = (axis + 1) % 3, c = (axis + 2) % 3;
            return Math.min(Math.abs(face[0][axis] - box[0][axis]), Math.abs(face[0][axis] - box[1][axis])) < 1.0E-4F
                    && overlaps(face, box, b) && overlaps(face, box, c);
        }
        return false;
    }

    private static boolean overlaps(float[][] a, float[][] b, int axis) {
        return Math.min(a[1][axis], b[1][axis]) - Math.max(a[0][axis], b[0][axis]) > 1.0E-4F;
    }

    /** 面の集まりを囲む、いちばん小さい角と大きい角 */
    private static float[][] bounds(List<float[][]> faces) {
        float[] low = { Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE }, high = { -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE };
        for (float[][] face : faces) for (float[] vertex : face) for (int axis = 0; axis < 3; axis++) {
            low[axis] = Math.min(low[axis], vertex[axis]);
            high[axis] = Math.max(high[axis], vertex[axis]);
        }
        return new float[][] { low, high };
    }

    /** 頂点を共有する面どうしをまとめ、元の箱に分ける */
    private static List<List<float[][]>> boxes(List<float[][]> sword) {
        List<List<float[][]>> boxes = new ArrayList<>();
        for (float[][] face : sword) {
            List<float[][]> joined = new ArrayList<>(List.of(new float[][][] { face }));
            boxes.removeIf(box -> {
                if (!touches(box, face)) return false;
                joined.addAll(box);
                return true;
            });
            boxes.add(joined);
        }
        return boxes;
    }

    private static boolean touches(List<float[][]> box, float[][] face) {
        for (float[][] other : box) for (float[] a : other) for (float[] b : face) {
            if (Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + Math.abs(a[2] - b[2]) < 1.0E-4F) return true;
        }
        return false;
    }

    /** 別の剣のそばにいる間、行ける剣の位置を壁越しにも示す。狙っている剣は大きく金色にする */
    private void drawMarker(BridgeBladeEntity blade, float partialTick, PoseStack pose, MultiBufferSource buffer) {
        var player = Minecraft.getInstance().player;
        if (player == null || player.isPassenger() || player.isSpectator()) return;
        double reach = BridgeBladeEntity.REACH;
        if (blade.distanceToSqr(player) <= reach * reach || !BridgeBladeInput.isHolding() && player.level().getEntitiesOfClass(BridgeBladeEntity.class,
                player.getBoundingBox().inflate(reach), near -> near.isWhole() && near.distanceToSqr(player) <= reach * reach).isEmpty()) return;
        Vec3 eye = player.getEyePosition(partialTick);
        boolean aimed = BridgeBladeEntity.match(eye, player.getViewVector(partialTick), blade.position()) > BridgeBladeEntity.AIM;
        pose.pushPose();
        pose.translate(0, 1.3F, 0);
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        // どの距離から見ても、画面の上では同じ大きさにする。
        float half = (float) eye.distanceTo(blade.position()) * (aimed ? 0.05F : 0.032F);
        Matrix4f matrix = pose.last().pose();
        VertexConsumer quad = buffer.getBuffer(RenderType.textSeeThrough(MARKER));
        int red = aimed ? 255 : 150, green = aimed ? 214 : 235, blue = aimed ? 90 : 255, alpha = aimed ? 255 : 190;
        quad.vertex(matrix, -half, -half, 0).color(red, green, blue, alpha).uv(1, 1).uv2(LightTexture.FULL_BRIGHT).endVertex();
        quad.vertex(matrix, -half, half, 0).color(red, green, blue, alpha).uv(1, 0).uv2(LightTexture.FULL_BRIGHT).endVertex();
        quad.vertex(matrix, half, half, 0).color(red, green, blue, alpha).uv(0, 0).uv2(LightTexture.FULL_BRIGHT).endVertex();
        quad.vertex(matrix, half, -half, 0).color(red, green, blue, alpha).uv(0, 1).uv2(LightTexture.FULL_BRIGHT).endVertex();
        pose.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(BridgeBladeEntity blade) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
