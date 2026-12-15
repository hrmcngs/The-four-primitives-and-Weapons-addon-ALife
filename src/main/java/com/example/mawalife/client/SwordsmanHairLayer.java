package com.example.mawalife.client;

import com.example.mawalife.MawAlifeAddon;
import com.example.mawalife.entity.SwordsmanAppearance;
import com.example.mawalife.entity.WanderingSwordsmanEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Slightly longer side/back locks follow the head during all existing animations. */
final class SwordsmanHairLayer extends RenderLayer<WanderingSwordsmanEntity, PlayerModel<WanderingSwordsmanEntity>> {
    static final ModelLayerLocation LAYER = new ModelLayerLocation(new ResourceLocation(MawAlifeAddon.MODID, "swordsman_hair"), "main");
    private static final ResourceLocation TEXTURE = new ResourceLocation("minecraft", "textures/block/white_concrete.png");
    private final ModelPart root;
    SwordsmanHairLayer(RenderLayerParent<WanderingSwordsmanEntity, PlayerModel<WanderingSwordsmanEntity>> parent, ModelPart root) {
        super(parent); this.root = root;
    }
    static LayerDefinition definition() {
        var mesh = new MeshDefinition();
        for (int length = 0; length < SwordsmanAppearance.LENGTHS; length++) {
            float height = 2 + length * 1.5f;
            mesh.getRoot().addOrReplaceChild("length_" + length, CubeListBuilder.create()
                    .texOffs(0, 0).addBox(-4.15f, -2, 3.5f, 8.3f, height, .8f)
                    .texOffs(0, 0).addBox(-4.25f, -3, -.5f, .7f, height + .5f, 4.2f)
                    .texOffs(0, 0).addBox(3.55f, -3, -.5f, .7f, height + .5f, 4.2f), PartPose.ZERO);
        }
        return LayerDefinition.create(mesh, 16, 16);
    }
    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, WanderingSwordsmanEntity entity,
                       float limbSwing, float limbAmount, float partialTick, float age, float yaw, float pitch) {
        if (entity.isInvisible()) return;
        int color = SwordsmanAppearance.HAIR[entity.getHairColorIndex()];
        pose.pushPose();
        getParentModel().head.translateAndRotate(pose);
        root.getChild("length_" + entity.getHairLength()).render(pose,
                buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), light, OverlayTexture.NO_OVERLAY,
                (color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, 1);
        pose.popPose();
    }
}
