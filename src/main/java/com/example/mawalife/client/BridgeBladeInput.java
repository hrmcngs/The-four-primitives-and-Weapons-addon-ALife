package com.example.mawalife.client;

import com.example.mawalife.MawAlifeAddon;
import com.example.mawalife.entity.BridgeBladeEntity;
import com.example.mawalife.network.AddonNetwork;

import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 右クリックを押し始めたとき、カーソルが橋の剣に合っていれば掴み、ボタンを離したらサーバーへ伝える。
 * 掴んでいる間は、手に持った物を使わせない。
 */
@Mod.EventBusSubscriber(modid = MawAlifeAddon.MODID, value = Dist.CLIENT)
public final class BridgeBladeInput {

    private static boolean holding;
    /** 前の tick でボタンが押されていたか。押したまま剣へカーソルを動かしても掴まないようにする */
    private static boolean wasDown;

    private BridgeBladeInput() {}

    static boolean isHolding() {
        return holding;
    }

    @SubscribeEvent
    public static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (!holding && !wasDown && minecraft.player != null && !minecraft.player.isSpectator()) {
            BridgeBladeEntity blade = BridgeBladeEntity.underCursor(minecraft.player);
            if (blade != null) {
                holding = true;
                AddonNetwork.sendGrab(blade.getId());
            }
        }
        if (!holding) return;
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft minecraft = Minecraft.getInstance();
        wasDown = minecraft.player != null && minecraft.options.keyUse.isDown();
        if (!holding || wasDown) return;
        holding = false;
        if (minecraft.getConnection() != null) AddonNetwork.sendRelease(minecraft.screen != null || !minecraft.isWindowActive());
    }
}
