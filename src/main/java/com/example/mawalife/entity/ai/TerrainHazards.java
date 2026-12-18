package com.example.mawalife.entity.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.*;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import static com.example.mawalife.entity.ai.CombatPolicy.Function.TERRAIN_HAZARD;
import static com.example.mawalife.entity.ai.CombatPolicy.flag;

/** Re-evaluated against current equipment/effects, rather than caching a block as universally harmful. */
public final class TerrainHazards {
    public record Risk(String kind, float expectedDamage, boolean mobilityRisk, boolean dangerous) {}
    private static final Risk SAFE = new Risk("safe",0,false,false);
    private final Mob mob;
    private final CombatPolicy.Context policy = new CombatPolicy.Context();
    public TerrainHazards(Mob mob) { this.mob=mob; }
    private static TagKey<Block> tag(String name){return TagKey.create(Registries.BLOCK,new ResourceLocation("maw_alife_addon","terrain/"+name));}
    private static final TagKey<Block> CONTACT=tag("contact_damage"), HOT=tag("hot_floor"), FIRE=tag("fire_damage"), FREEZE=tag("freezing"), SINK=tag("sinking"), CAMPFIRE=tag("campfire_damage");

    public Risk inspect(BlockGetter world, BlockPos pos, BlockState state) {
        if(state.isAir() && !state.is(CONTACT) && !state.is(FIRE) && !state.is(HOT) && !state.is(FREEZE) && !state.is(SINK) && !state.is(CAMPFIRE)) return SAFE;
        var sources=mob.damageSources();
        DamageSource source=null;float damage=0;boolean mobility=false, immune=false;String kind="safe";
        if(state.is(Blocks.MAGMA_BLOCK)||state.is(HOT)) {
            kind="hot_floor";source=sources.hotFloor();damage=1;immune=EnchantmentHelper.hasFrostWalker(mob);
        } else if(state.getFluidState().is(FluidTags.LAVA)) {
            kind="lava";source=sources.lava();damage=4;mobility=true;
        } else if(state.getFluidState().is(FluidTags.WATER)) {
            kind="water";source=sources.drown();damage=2;mobility=true;
            immune=mob.hasEffect(MobEffects.WATER_BREATHING)||mob.canBreatheUnderwater();
        } else if(state.getBlock() instanceof the_four_primitives_and_weapons.brewing.AlchemicalBurnerBlock) {
            if(!state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)
                    || !(world.getBlockEntity(pos) instanceof the_four_primitives_and_weapons.brewing.AlchemicalBurnerBlockEntity burner)
                    || !burner.burning()) return SAFE;
            kind="alchemical_burner";source=sources.inFire();damage=2;immune=EnchantmentHelper.hasFrostWalker(mob);
        } else if(state.getBlock() instanceof CampfireBlock || state.is(CAMPFIRE)) {
            if(state.hasProperty(CampfireBlock.LIT) && !state.getValue(CampfireBlock.LIT)) return SAFE;
            kind="campfire";source=sources.inFire();damage=state.is(Blocks.SOUL_CAMPFIRE)?2:1;
            immune=EnchantmentHelper.hasFrostWalker(mob);
        } else if(state.is(BlockTags.FIRE)||state.is(FIRE)||state.isBurning(world,pos)) {
            kind="fire";source=sources.inFire();damage=1;
        } else if(state.is(Blocks.CACTUS)) {
            kind="cactus";source=sources.cactus();damage=1;
        } else if(state.is(Blocks.SWEET_BERRY_BUSH)) {
            kind="berries";source=sources.sweetBerryBush();damage=state.getValue(SweetBerryBushBlock.AGE)>0?1:0;
        } else if(state.is(Blocks.WITHER_ROSE)) {
            if(mob.level().getDifficulty()==net.minecraft.world.Difficulty.PEACEFUL)return SAFE; kind="wither";source=sources.wither();damage=1;immune=!mob.canBeAffected(new net.minecraft.world.effect.MobEffectInstance(MobEffects.WITHER,40));
        } else if(state.is(Blocks.POWDER_SNOW)||state.is(FREEZE)) {
            kind="freezing";source=sources.freeze();damage=1;immune=!mob.canFreeze();
            mobility=state.is(Blocks.POWDER_SNOW)&&!PowderSnowBlock.canEntityWalkOnPowderSnow(mob);
        } else if(state.is(Blocks.POINTED_DRIPSTONE)) {
            kind="stalagmite";source=sources.stalagmite();damage=4;
        } else if(state.is(CONTACT)) {
            kind="contact";source=sources.generic();damage=1;
        } else if(state.is(SINK)) {
            kind="sinking";mobility=true;
        } else {
            BlockPathTypes type=state.getBlockPathType(world,pos,mob);
            if(type==null) type=state.getFluidState().getBlockPathType(world,pos,mob,false);
            if(type==null) return SAFE;
            String name=type.name();
            if(name.contains("FIRE")||name.equals("LAVA")) {kind="mod_fire";source=sources.inFire();damage=1;}
            else if(name.contains("DAMAGE")||name.contains("DANGER")){kind="mod_contact";source=sources.generic();damage=1;}
            else return SAFE;
        }
        float expected=source==null?0:remainingDamage(source,damage,immune,kind.equals("fire")||kind.equals("lava")||kind.equals("mod_fire"));
        policy.run(TERRAIN_HAZARD,expected,flag(mobility));
        return new Risk(kind,expected,mobility,policy.test(0));
    }
    private float remainingDamage(DamageSource source,float amount,boolean specialImmunity,boolean ignites) {
        if(specialImmunity||mob.isInvulnerableTo(source)) return 0;
        if(source.is(DamageTypeTags.IS_FIRE)&&mob.hasEffect(MobEffects.FIRE_RESISTANCE)
                && mob.getEffect(MobEffects.FIRE_RESISTANCE).getDuration()>(ignites?180:40)) return 0;
        float result=amount;
        if(!source.is(DamageTypeTags.BYPASSES_ARMOR))
            result=CombatRules.getDamageAfterAbsorb(result,mob.getArmorValue(),(float)mob.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        if(!source.is(DamageTypeTags.BYPASSES_EFFECTS)) {
            var resistance=mob.getEffect(MobEffects.DAMAGE_RESISTANCE);
            if(resistance!=null&&!source.is(DamageTypeTags.BYPASSES_RESISTANCE))
                result=Math.max(0,result*(25-(resistance.getAmplifier()+1)*5)/25f);
            if(!source.is(DamageTypeTags.BYPASSES_ENCHANTMENTS))
                result=CombatRules.getDamageAfterMagicAbsorb(result,EnchantmentHelper.getDamageProtection(mob.getArmorSlots(),source));
        }
        return Math.max(0,result);
    }
}
