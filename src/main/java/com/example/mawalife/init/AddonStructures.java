package com.example.mawalife.init;

import com.example.mawalife.MawAlifeAddon;
import com.example.mawalife.worldgen.SunkenGardenPiece;
import com.example.mawalife.worldgen.SunkenGardenStructure;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/** 構造物の登録。出現率とバイオームは data/maw_alife_addon/worldgen のJSONで決める */
public class AddonStructures {

    private static final DeferredRegister<StructureType<?>> TYPES =
        DeferredRegister.create(Registries.STRUCTURE_TYPE, MawAlifeAddon.MODID);
    private static final DeferredRegister<StructurePieceType> PIECES =
        DeferredRegister.create(Registries.STRUCTURE_PIECE, MawAlifeAddon.MODID);

    /** 沈んだ庭園 — 平原に開いた段々の大穴 */
    public static final RegistryObject<StructureType<SunkenGardenStructure>> SUNKEN_GARDEN =
        TYPES.register("sunken_garden", () -> () -> SunkenGardenStructure.CODEC);
    public static final RegistryObject<StructurePieceType> SUNKEN_GARDEN_PIECE =
        PIECES.register("sunken_garden", () -> (StructurePieceType.ContextlessType) SunkenGardenPiece::new);

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        PIECES.register(bus);
    }
}
