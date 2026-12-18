package com.example.mawalife.entity.ai;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import the_four_primitives_and_weapons.damage.*;
import the_four_primitives_and_weapons.skill.WeaponStatsRegistry;
import the_four_primitives_and_weapons.util.WeaponAttackGeometry;

/** Same fan cluster positions, tilt, scale and thrust line spacing as player skill effects. */
public final class SwordsmanMotionEffects {
    private static final ParticleOptions NEUTRAL = new DustParticleOptions(new Vector3f(.867f,.835f,.835f),1);
    private SwordsmanMotionEffects() {}
    public static void emit(LivingEntity mob, ItemStack weapon, InteractionHand hand, Vec3 direction, MainModCombat.Attack attack) {
        if (!(mob.level() instanceof ServerLevel level)) return;
        var element=ElementalDamageUtils.getEffectiveElementType(weapon);
        ParticleOptions dust=ElementalParticles.dustOf(element);
        if(dust==null) dust=NEUTRAL;
        Vec3 origin=MainModCombat.origin(mob,hand,direction);
        if(attack.motion().equals("thrust") || attack.motion().equals("dash_rush")) {
            Vec3 start=origin.add(0,mob.getEyeHeight()*.8,0);
            int steps=Math.max(1,(int)Math.round((attack.reach()-.6)/.25));
            for(int i=0;i<=steps;i++) {
                Vec3 p=start.add(direction.scale(.6+(attack.reach()-.6)*i/steps));
                ElementalParticles.sendForced(level,dust,p.x,p.y,p.z,3,.05,.05,.05,0);
            }
            mob.playSound(SoundEvents.PLAYER_ATTACK_KNOCKBACK,1,1.2f);
        } else if(attack.motion().equals("slam_down")) {
            for(int i=0;i<=6;i++) {
                double t=i/6.0;
                Vec3 p=origin.add(direction.scale(1.5+t*.5)).add(0,2.2-t*2,0);
                ElementalParticles.sendForced(level,dust,p.x,p.y,p.z,3,.05,.05,.05,0);
            }
            mob.playSound(SoundEvents.PLAYER_ATTACK_STRONG,1,.85f);
        } else {
            double tilt=switch(attack.motion()) {case "upper_left_slash" -> -.7; case "upper_right_slash" -> .7; default -> 0;};
            boolean left=mob.getMainArm()==net.minecraft.world.entity.HumanoidArm.LEFT;
            if(left != (hand==InteractionHand.OFF_HAND)) tilt=-tilt;
            double scale=Math.max(.4,1+WeaponStatsRegistry.attackRangeBonus(weapon)*.25);
            for(Vec3 p:WeaponAttackGeometry.fanPoints(direction,origin,tilt,scale)) {
                if(element!=ElementType.NONE) ElementalParticles.spawnWide(level,element,p.x,p.y,p.z,12,scale,0);
                else ElementalParticles.sendForced(level,NEUTRAL,p.x,p.y,p.z,18,scale,0,scale,.001);
            }
            mob.playSound(SoundEvents.PLAYER_ATTACK_SWEEP,1,1);
        }
    }
    public static void spin(LivingEntity mob, ItemStack weapon, double startYaw, int sign, double previous, double swept, double range) {
        if(!(mob.level() instanceof ServerLevel level)) return;
        ParticleOptions dust=ElementalParticles.dustOf(ElementalDamageUtils.getEffectiveElementType(weapon));
        if(dust==null) dust=NEUTRAL;
        int steps=Math.max(1,(int)Math.round((swept-previous)/22.5));
        for(int i=0;i<steps;i++) {
            double angle=Math.toRadians(startYaw+(previous+(swept-previous)*(i+.5)/steps)*sign+90);
            double x=mob.getX()+Math.cos(angle)*range*.75;
            double z=mob.getZ()+Math.sin(angle)*range*.75;
            ElementalParticles.sendForced(level,dust,x,mob.getY()+1.1,z,3,.15,.1,.15,.001);
        }
    }

}
