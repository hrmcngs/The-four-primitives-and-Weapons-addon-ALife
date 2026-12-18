package com.example.mawalife.entity.ai;

import javax.annotation.Nullable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.Vec3;
import the_four_primitives_and_weapons.ai.EnemyAttackRules;
import the_four_primitives_and_weapons.damage.ElementalDamageUtils;
import the_four_primitives_and_weapons.events.PostureCombatHandler;
import the_four_primitives_and_weapons.skill.PlayerSkillData.AttackSlot;
import the_four_primitives_and_weapons.skill.SkillRegistry;
import the_four_primitives_and_weapons.skill.WeaponTypeRegistry;
import the_four_primitives_and_weapons.skill.WeaponStatsRegistry;
import the_four_primitives_and_weapons.util.ThrustHitbox;
import the_four_primitives_and_weapons.util.WeaponAttackGeometry;

/** Resolve the same default motions and geometry used by player weapon skills. */
public final class MainModCombat {
    public record Attack(String motion, double reach, float damage, int windup, int recovery, double halfWidth) {
        public boolean hits(LivingEntity attacker, InteractionHand hand, Vec3 direction, LivingEntity target) {
            Vec3 origin = origin(attacker, hand, direction);
            if (motion.equals("thrust")) {
                Vec3 start = origin.add(0, attacker.getEyeHeight() * .8, 0);
                return ThrustHitbox.intersects(target, start, start.add(direction.scale(reach)), false);
            }
            if (motion.equals("spin_slash")) {
                Vec3 offset = target.position().subtract(attacker.position());
                return target.distanceTo(attacker) <= reach && target.getBoundingBox().maxY >= attacker.getY()-1 && target.getBoundingBox().minY <= attacker.getY()+3;
            }
            Vec3 right = new Vec3(-direction.z, 0, direction.x).normalize();
            return WeaponAttackGeometry.insideLane(target, origin, direction, right,
                    motion.equals("slam_down") ? -.3 : -.5, reach, halfWidth, 3);
        }
    }
    private MainModCombat() {}
    public static Vec3 origin(LivingEntity entity, InteractionHand hand, Vec3 direction) {
        if (entity.getOffhandItem().isEmpty()) return entity.position();
        int side = entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT ? -1 : 1;
        if (hand == InteractionHand.OFF_HAND) side = -side;
        return entity.position().add(-direction.z * .35 * side, 0, direction.x * .35 * side);
    }
    static boolean usesMotion(ItemStack weapon, AttackSlot slot, String motion) {
        return weapon.getItem() instanceof SwordItem && motion.equals(motionFor(weapon,slot,motion));
    }
    static boolean isStaggered(LivingEntity entity) { return PostureCombatHandler.isStaggered(entity); }

    public static Attack attack(CombatPolicy.Context policy, ItemStack weapon, int combo, boolean dash) {
        AttackSlot slot = switch (Math.floorMod(combo,3)) {
            case 0 -> AttackSlot.FIRST_HIT; case 1 -> AttackSlot.SECOND_HIT; default -> AttackSlot.THIRD_HIT;
        };
        String fallback = switch (slot) {
            case FIRST_HIT -> "upper_left_slash"; case SECOND_HIT -> "upper_right_slash"; default -> "horizontal_slash";
        };
        return create(weapon, dash ? "dash_rush" : motionFor(weapon,slot,fallback), false, combo, dash);
    }
    @Nullable
    static Attack chargedAttack(ItemStack weapon) {
        if (weapon.isEmpty() || !(weapon.getItem() instanceof SwordItem)) return null;
        String motion = motionFor(weapon,AttackSlot.CHARGED,"spin_slash");
        return motion.equals("none") ? null : create(weapon,motion,true,0,false);
    }
    private static Attack create(ItemStack weapon, String motion, boolean charged, int combo, boolean dash) {
        double bonus = WeaponStatsRegistry.attackRangeBonus(weapon);
        var type = WeaponTypeRegistry.getTypeForItem(weapon);
        String typeId = weapon.is(com.example.mawalife.init.AddonItems.ODACHI.get()) ? "greatsword" : type == null ? null : type.getId();
        var timing = EnemyAttackRules.choose(typeId,combo,charged,dash);
        double depth = Math.max(1,4.5+bonus), width = Math.max(.75,3+bonus*.5);
        float damage = charged ? 20 : 9;
        switch (motion) {
            case "thrust" -> { depth=Math.max(1, (charged?8:5)+bonus); width=.2; damage=charged?30:7; }
            case "horizontal_slash" -> damage=charged?28:12;
            case "slam_down" -> { depth=Math.max(1,(charged?5.5:3.5)+bonus); width=Math.max(.75,(charged?2.5:1.8)+bonus*.5); damage=charged?35.2f:13; }
            case "spin_slash" -> { depth=Math.max(1,(charged?6:3.5)*WeaponTypeRegistry.getSpinRangeScale(weapon)+bonus); width=depth; damage=charged?30:10; }
            case "dash_rush" -> { depth=Math.max(1,4.8+bonus); width=.4; damage=13; }
            default -> { }
        }
        return new Attack(motion,depth,damage,timing.windup(),timing.recovery(),width);
    }
    static double weaponReach(LivingEntity entity) {
        ItemStack weapon=entity.getMainHandItem();
        return usesPlayerSkills(entity) && weapon.getItem() instanceof SwordItem ? attack(new CombatPolicy.Context(),weapon,0,false).reach() : 2.2;
    }
    static double estimateRetaliation(LivingEntity attacker, LivingEntity defender) {
        ItemStack weapon=attacker.getMainHandItem();
        var attribute=attacker.getAttribute(Attributes.ATTACK_DAMAGE);
        double damage=attribute==null?0:attribute.getValue();
        var charge=usesPlayerSkills(attacker)?chargedAttack(weapon):null;
        if(charge!=null) {
            double weaponDamage=weapon.getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_DAMAGE).stream()
                    .filter(m->m.getOperation()==AttributeModifier.Operation.ADDITION).mapToDouble(AttributeModifier::getAmount).sum();
            damage=Math.max(damage,charge.damage()+weaponDamage);
        }
        damage+=EnchantmentHelper.getDamageBonus(weapon,defender.getMobType());
        if(ElementalDamageUtils.hasElement(weapon)) {
            float base=(float)damage;
            damage+=ElementalDamageUtils.scaleElementBonusByLevel(base*.35f,base,ElementalDamageUtils.getElementLevel(weapon));
        }
        return damage;
    }
    private static boolean usesPlayerSkills(LivingEntity entity) {
        return entity instanceof net.minecraft.world.entity.player.Player
                || entity instanceof com.example.mawalife.entity.WanderingSwordsmanEntity;
    }

    private static String motionFor(ItemStack weapon, AttackSlot slot, String fallback) {
        var type=WeaponTypeRegistry.getTypeForItem(weapon);
        String configured=type==null?null:type.getDefaultMotion(slot);
        String motion=configured==null?fallback:configured;
        var registered=SkillRegistry.getById(motion);
        return registered!=null && registered.getCompatibleSlots().contains(slot)?motion:"none";
    }
}
