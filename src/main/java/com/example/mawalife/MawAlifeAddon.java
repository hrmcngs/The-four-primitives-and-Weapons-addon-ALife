package com.example.mawalife;

import com.example.mawalife.entity.ai.CombatPolicy;
import com.example.mawalife.init.AddonBlocks;
import com.example.mawalife.init.AddonEntities;
import com.example.mawalife.init.AddonItems;
import com.example.mawalife.init.AddonParticles;
import com.example.mawalife.init.AddonStructures;
import com.example.mawalife.network.AddonNetwork;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * MAW A-Life Addon — メインクラス
 *
 * アドオンを作る際は:
 *   1. このクラスの MODID を変更する
 *   2. mods.toml の modId を同じ値に変更する
 *   3. build.gradle の archivesBaseName とグループIDを変更する
 *   4. AddonItems に自分のアイテムを追加する
 *   5. AddonEntities に自分のMobを追加する
 */
@Mod(MawAlifeAddon.MODID)
public class MawAlifeAddon {

    public static final String MODID = "maw_alife_addon";
    public static final Logger LOGGER = LogManager.getLogger(MawAlifeAddon.class);

    public MawAlifeAddon() {
        CombatPolicy.initialize();
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();

        // アイテム登録
        AddonItems.REGISTRY.register(bus);

        // エンティティ登録（A-Life Mob）
        AddonEntities.REGISTRY.register(bus);

        // 構造物登録
        AddonBlocks.REGISTRY.register(bus);
        AddonParticles.REGISTRY.register(bus);
        AddonStructures.register(bus);
        AddonNetwork.register();

        LOGGER.info("[{}] Addon loaded!", MODID);
    }
}
