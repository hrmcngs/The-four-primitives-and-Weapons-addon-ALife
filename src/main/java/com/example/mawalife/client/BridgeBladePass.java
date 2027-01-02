package com.example.mawalife.client;

import com.example.mawalife.MawAlifeAddon;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.BufferBuilder;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import org.joml.Matrix4f;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 橋渡しの剣を、ほかのエンティティとは別にまとめて描く。剣は奥行き、本体、光の膜の順に重ねるので、順番が変わると見えなくなる。
 * Oculus は共通のバッファの描く順番を並べ替えるため、専用のバッファを使い、頼んだ順のまま描く。
 */
@Mod.EventBusSubscriber(modid = MawAlifeAddon.MODID, value = Dist.CLIENT)
public final class BridgeBladePass {

    private static final MultiBufferSource.BufferSource BUFFER = MultiBufferSource.immediate(new BufferBuilder(1 << 16));
    /** この画面で描く剣。影など別の描画で二度頼まれても、1本は1回だけ描く */
    private static final Map<Integer, Consumer<MultiBufferSource>> WAITING = new LinkedHashMap<>();
    /** 視点の向き。AFTER_LEVEL で渡される行列には入っていないので、その前に写しておく */
    private static final Matrix4f VIEW = new Matrix4f();

    private BridgeBladePass() {}

    static void add(int id, Consumer<MultiBufferSource> blade) {
        WAITING.put(id, blade);
    }

    /** 剣が映った画面をひびが写し取れるよう、BridgeBladeRift より先に描く */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderStage(RenderLevelStageEvent event) {
        if (WAITING.isEmpty()) return;
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            // シェーダーパックは剣の色や光も塗り替えてしまうので、使っているときは、パックが画面を仕上げたあとに描く。
            if (ShaderPacks.inUse()) VIEW.set(event.getPoseStack().last().pose());
            else draw();
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
            Lighting.setupLevel(VIEW);
            draw();
        }
    }

    private static void draw() {
        WAITING.values().forEach(blade -> blade.accept(BUFFER));
        BUFFER.endBatch();
        WAITING.clear();
    }
}
