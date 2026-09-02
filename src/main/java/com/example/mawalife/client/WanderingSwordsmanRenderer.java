package com.example.mawalife.client;

import com.example.mawalife.entity.WanderingSwordsmanEntity;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.resources.ResourceLocation;

/**
 * 放浪剣士のレンダラー
 *
 * 本体の A-Life Mob と同じくプレイヤーモデル（Wide / Slim）を使い、
 * 防具と手持ち武器を描画する。テクスチャはバニラの steve / alex を流用しているので
 * アドオン側に画像を用意しなくても動く。独自スキンにしたい場合は
 * assets/maw_alife_addon/textures/entity/ に png を置いて下の定数を差し替える。
 */
public class WanderingSwordsmanRenderer
        extends HumanoidMobRenderer<WanderingSwordsmanEntity, PlayerModel<WanderingSwordsmanEntity>> {

    private static final ResourceLocation WIDE_SKIN =
        new ResourceLocation("textures/entity/player/wide/steve.png");
    private static final ResourceLocation SLIM_SKIN =
        new ResourceLocation("textures/entity/player/slim/alex.png");

    private final PlayerModel<WanderingSwordsmanEntity> normalModel;
    private final PlayerModel<WanderingSwordsmanEntity> slimModel;

    public WanderingSwordsmanRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5f);

        this.normalModel = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false);
        this.slimModel = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);

        this.addLayer(new HumanoidArmorLayer<>(
            this,
            new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
            new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)),
            context.getModelManager()
        ));
        this.addLayer(new ItemInHandLayer<>(this, context.getItemInHandRenderer()));
    }

    @Override
    public void render(WanderingSwordsmanEntity entity, float entityYaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        this.model = useSlim(entity) ? this.slimModel : this.normalModel;
        super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(WanderingSwordsmanEntity entity) {
        return useSlim(entity) ? SLIM_SKIN : WIDE_SKIN;
    }

    private boolean useSlim(WanderingSwordsmanEntity entity) {
        int type = entity.getSkinType();
        if (type >= 0) {
            return type == 1;
        }
        // NBT未設定の個体は UUID から決める
        return Math.abs((int) (entity.getUUID().getMostSignificantBits() % 2)) == 1;
    }
}
