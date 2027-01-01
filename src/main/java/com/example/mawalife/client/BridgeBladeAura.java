package com.example.mawalife.client;

import com.example.mawalife.MawAlifeAddon;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;

/** 橋渡しの剣がまとう、青紫のエンチャントの光。流れる模様は、本体MODの色を変えられるシェーダー（keito_glint）で描く */
@Mod.EventBusSubscriber(modid = MawAlifeAddon.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
final class BridgeBladeAura extends RenderType {

    /** 流れる光の色。1を超えると強く光る */
    private static final float RED = 0.85F, GREEN = 0.5F, BLUE = 2.1F;

    private static ShaderInstance shader;

    /** 先に描いた面と、ちょうど同じ所だけに重なる流れる光 */
    static final RenderType GLINT = create("maw_alife_addon_blade_glint", DefaultVertexFormat.POSITION_TEX, VertexFormat.Mode.QUADS, 1024, false, false,
            CompositeState.builder().setShaderState(new ShaderStateShard(() -> {
                if (shader == null) return GameRenderer.getRendertypeEntityGlintShader();
                shader.safeGetUniform("GlintColor").set(RED, GREEN, BLUE);
                return shader;
            })).setTextureState(new TextureStateShard(ItemRenderer.ENCHANTED_GLINT_ENTITY, true, false))
                    .setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL).setDepthTestState(EQUAL_DEPTH_TEST)
                    .setTransparencyState(GLINT_TRANSPARENCY).setTexturingState(ENTITY_GLINT_TEXTURING).createCompositeState(false));

    /** 明るい空の前でも見えるよう、光の下に敷く薄い色 */
    static final RenderType HAZE = create("maw_alife_addon_blade_haze", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1024, false, false,
            CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL)
                    .setDepthTestState(EQUAL_DEPTH_TEST).setTransparencyState(TRANSLUCENT_TRANSPARENCY).createCompositeState(false));

    private BridgeBladeAura() {
        super("", DefaultVertexFormat.POSITION_TEX, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {});
    }

    @SubscribeEvent
    public static void registerShaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), new ResourceLocation("the_four_primitives_and_weapons", "keito_glint"),
                DefaultVertexFormat.POSITION_TEX), loaded -> shader = loaded);
    }
}
