package com.example.mawalife.init;

import com.example.mawalife.MawAlifeAddon;
import com.example.mawalife.block.NightMossBlock;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** ブロックの登録 */
public class AddonBlocks {

    public static final DeferredRegister<Block> REGISTRY =
        DeferredRegister.create(ForgeRegistries.BLOCKS, MawAlifeAddon.MODID);

    /** 夜だけ苔が光る石レンガ。沈んだ庭園の石積みに混ざる。クラフトもできる */
    public static final RegistryObject<Block> NIGHT_MOSS_STONE_BRICKS =
        REGISTRY.register("night_moss_stone_bricks", () -> new NightMossBlock(Blocks.MOSSY_STONE_BRICKS));

    /** 夜だけ苔が光る丸石 */
    public static final RegistryObject<Block> NIGHT_MOSS_COBBLESTONE =
        REGISTRY.register("night_moss_cobblestone", () -> new NightMossBlock(Blocks.MOSSY_COBBLESTONE));
}
