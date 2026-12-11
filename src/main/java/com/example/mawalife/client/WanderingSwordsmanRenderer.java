package com.example.mawalife.client;

import com.example.mawalife.MawAlifeAddon;
import com.example.mawalife.entity.WanderingSwordsmanEntity;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.resources.ResourceLocation;

/** Draws the swordsman's outfit on the slim player model. */
public class WanderingSwordsmanRenderer
        extends HumanoidMobRenderer<WanderingSwordsmanEntity, PlayerModel<WanderingSwordsmanEntity>> {

    private static final ResourceLocation SKIN =
            new ResourceLocation(MawAlifeAddon.MODID, "textures/entity/wandering_swordsman.png");

    public WanderingSwordsmanRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true), 0.5f);
        this.addLayer(new ItemInHandLayer<>(this, context.getItemInHandRenderer()));
    }

    @Override
    public ResourceLocation getTextureLocation(WanderingSwordsmanEntity entity) {
        return SKIN;
    }
}
