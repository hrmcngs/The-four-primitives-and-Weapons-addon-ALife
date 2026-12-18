import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.effect.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.Vec3;
import com.example.mawalife.init.*;
import com.example.mawalife.entity.ai.*;

public final class HazardEquipmentSmoke {
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    public static String run(MinecraftServer server){
        var level=server.overworld();var pos=new BlockPos(0,79,0);
        for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++)level.setBlock(new BlockPos(x,79,z),Blocks.STONE.defaultBlockState(),2);
        var mob=AddonEntities.WANDERING_SWORDSMAN.get().create(level);mob.moveTo(.5,80,.5,0,0);mob.setOnGround(true);
        for(var slot:EquipmentSlot.values())mob.setItemSlot(slot,ItemStack.EMPTY);
        var hazards=new TerrainHazards(mob);
        for(var block:new Block[]{Blocks.MAGMA_BLOCK,Blocks.FIRE,Blocks.SOUL_FIRE,Blocks.CACTUS,Blocks.WITHER_ROSE,Blocks.POWDER_SNOW,Blocks.POINTED_DRIPSTONE})
            check(hazards.inspect(level,pos,block.defaultBlockState()).dangerous(),"Recognize damaging block "+block);
        check(!hazards.inspect(level,pos,Blocks.SWEET_BERRY_BUSH.defaultBlockState()).dangerous(),"Fresh berry seedling does not deal contact damage");
        check(hazards.inspect(level,pos,Blocks.SWEET_BERRY_BUSH.defaultBlockState().setValue(SweetBerryBushBlock.AGE,3)).dangerous(),"Mature berries deal contact damage");
        var cold=Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT,false);
        check(!hazards.inspect(level,pos,cold).dangerous(),"Unlit campfire is safe");
        check(hazards.inspect(level,pos,cold.setValue(CampfireBlock.LIT,true)).dangerous(),"Lit campfire is dangerous");
        level.setBlock(pos,Blocks.MAGMA_BLOCK.defaultBlockState(),2);
        float hp=mob.getHealth();Blocks.MAGMA_BLOCK.stepOn(level,pos,level.getBlockState(pos),mob);
        check(mob.getHealth()<hp,"Actual unprotected magma damage");
        var boots=new ItemStack(Items.IRON_BOOTS);boots.enchant(Enchantments.FROST_WALKER,1);mob.setItemSlot(EquipmentSlot.FEET,boots);
        check(!hazards.inspect(level,pos,Blocks.MAGMA_BLOCK.defaultBlockState()).dangerous(),"Frost Walker prevents hot-floor damage");
        mob.invulnerableTime=0;hp=mob.getHealth();Blocks.MAGMA_BLOCK.stepOn(level,pos,level.getBlockState(pos),mob);
        check(mob.getHealth()==hp,"Actual Frost Walker magma protection");
        check(hazards.inspect(level,pos,Blocks.FIRE.defaultBlockState()).dangerous(),"Frost Walker does not protect open fire");
        mob.setItemSlot(EquipmentSlot.FEET,ItemStack.EMPTY);
        check(hazards.inspect(level,pos,Blocks.MAGMA_BLOCK.defaultBlockState()).dangerous(),"Removing boots updates immediately");
        mob.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE,200));
        check(!hazards.inspect(level,pos,Blocks.FIRE.defaultBlockState()).dangerous(),"Fire resistance prevents fire damage");
        check(hazards.inspect(level,pos,Blocks.LAVA.defaultBlockState()).mobilityRisk(),"Fire resistance does not turn lava into walkable ground");
        mob.removeAllEffects();
        mob.setItemSlot(EquipmentSlot.CHEST,new ItemStack(Items.LEATHER_CHESTPLATE));
        var powder=hazards.inspect(level,pos,Blocks.POWDER_SNOW.defaultBlockState());
        check(powder.expectedDamage()==0 && powder.mobilityRisk(),"Leather chest prevents freezing but not sinking");
        mob.setItemSlot(EquipmentSlot.FEET,new ItemStack(Items.LEATHER_BOOTS));
        check(!hazards.inspect(level,pos,Blocks.POWDER_SNOW.defaultBlockState()).dangerous(),"Leather boots prevent freezing and sinking");
        mob.setItemSlot(EquipmentSlot.CHEST,new ItemStack(Items.NETHERITE_CHESTPLATE));
        check(hazards.inspect(level,pos,Blocks.CACTUS.defaultBlockState()).dangerous(),"Armor reduces cactus damage but is not immunity");
        // Check protected collision shapes and actual navigation, not just the risk label.
        level.setBlock(pos,Blocks.POWDER_SNOW.defaultBlockState(),2);
        var terrain=new CombatTerrain(mob);
        check(terrain.observe(mob.position(),new Vec3(1.5,80,.5)).supported(),"Entity-aware support with leather boots");
        var protectedPath=mob.getNavigation().createPath(new BlockPos(2,80,0),0);
        check(protectedPath!=null && protectedPath.canReach() && terrain.pathSafe(protectedPath),"Native pathfinding accepts protected powder snow surface");
        level.setBlock(pos,Blocks.STONE.defaultBlockState(),2);
        var armor=new ItemStack[]{new ItemStack(Items.NETHERITE_HELMET),new ItemStack(Items.NETHERITE_CHESTPLATE),new ItemStack(Items.NETHERITE_LEGGINGS),new ItemStack(Items.NETHERITE_BOOTS)};
        var slots=new EquipmentSlot[]{EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
        for(int i=0;i<armor.length;i++){armor[i].enchant(Enchantments.FIRE_PROTECTION,4);mob.setItemSlot(slots[i],armor[i]);}
        mob.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE,200,3));
        var reducedFire=hazards.inspect(level,pos,Blocks.FIRE.defaultBlockState());
        check(reducedFire.expectedDamage()>0 && reducedFire.dangerous(),"Tiny remaining damage is still dangerous, not immunity");
        mob.removeAllEffects();
        level.setBlock(pos,the_four_primitives_and_weapons.init.TheFourPrimitivesAndWeaponsModBlocks.ALCHEMICAL_BURNER.get().defaultBlockState(),2);
        var burner=(the_four_primitives_and_weapons.brewing.AlchemicalBurnerBlockEntity)level.getBlockEntity(pos);
        check(!hazards.inspect(level,pos,level.getBlockState(pos)).dangerous(),"Unlit mod burner safe");
        burner.fuel(new ItemStack(Items.BLAZE_POWDER),true);burner.ignite();
        check(hazards.inspect(level,pos,level.getBlockState(pos)).dangerous(),"Burning mod burner recognized");
        mob.setItemSlot(EquipmentSlot.FEET,boots);
        check(!hazards.inspect(level,pos,level.getBlockState(pos)).dangerous(),"Frost Walker protects from mod burner");
        level.setBlock(pos,Blocks.STONE.defaultBlockState(),2);
        mob.discard();
        return "PASS damaging blocks, actual magma/Frost Walker, fire resistance, leather freezing vs sinking, armor is not immunity\nPASS\n";
    }
}
