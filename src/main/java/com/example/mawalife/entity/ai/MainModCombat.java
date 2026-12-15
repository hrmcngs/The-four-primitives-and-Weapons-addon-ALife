package com.example.mawalife.entity.ai;

import com.example.mawalife.MawAlifeAddon;

import java.lang.reflect.Method;

import javax.annotation.Nullable;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import the_four_primitives_and_weapons.damage.ElementalDamageUtils;
import the_four_primitives_and_weapons.skill.PlayerSkillData.AttackSlot;
import the_four_primitives_and_weapons.skill.SkillRegistry;
import the_four_primitives_and_weapons.skill.WeaponTypeRegistry;

import static com.example.mawalife.entity.ai.CombatPolicy.Function.LEGACY_ATTACK;
import static com.example.mawalife.entity.ai.CombatPolicy.Function.LEGACY_HIT;
import static com.example.mawalife.entity.ai.CombatPolicy.flag;

/** Connects the swordsman to the main mod's weapon data and NPC attack rules. */
final class MainModCombat {
    private static final AttackRules RULES = AttackRules.find();
    private static final Method STAGGERED = findStaggerCheck();

    record Attack(double reach, float damage, int windup, int recovery,
                  double halfAngle, double halfWidth, @Nullable Object mainRule) {
        boolean hits(CombatPolicy.Context policy, double forward, double side, double radius) {
            if (mainRule != null) {
                return (Boolean) invoke(RULES.hits(), null, mainRule, forward, side, radius);
            }
            return policy.run(LEGACY_HIT, reach, halfAngle, halfWidth, forward, side, radius).test(0);
        }
    }

private MainModCombat() {}

private static String npcWeaponType(ItemStack weapon) {
    if (weapon.is(com.example.mawalife.init.AddonItems.ODACHI.get())) return "greatsword";
    var type = WeaponTypeRegistry.getTypeForItem(weapon);
    return type == null ? null : type.getId();
}


    static boolean usesMotion(ItemStack weapon, AttackSlot slot, String motion) {
        return weapon.getItem() instanceof SwordItem && motion.equals(motionFor(weapon, slot, motion));
    }

    static boolean isStaggered(LivingEntity entity) {
        return STAGGERED != null && (Boolean) invoke(STAGGERED, null, entity);
    }

    static Attack attack(CombatPolicy.Context policy, ItemStack weapon, int combo, boolean dash) {
        var type = WeaponTypeRegistry.getTypeForItem(weapon);
        if (RULES != null) {
            return RULES.attack(npcWeaponType(weapon), combo, false, dash);
        }

        // 7-test exposes motion data but predates EnemyAttackRules.
        AttackSlot slot = switch (Math.floorMod(combo, 3)) {
            case 0 -> AttackSlot.FIRST_HIT;
            case 1 -> AttackSlot.SECOND_HIT;
            default -> AttackSlot.THIRD_HIT;
        };
        String fallback = type != null && "katana".equals(type.getId()) && slot == AttackSlot.SECOND_HIT
                ? "thrust" : slot == AttackSlot.THIRD_HIT ? "horizontal_slash" : "upper_left_slash";
        String motion = dash ? "dash_rush" : motionFor(weapon, slot, fallback);
        policy.run(LEGACY_ATTACK, flag(dash), flag("thrust".equals(motion)), flag("slam_down".equals(motion)),
                flag("spin_slash".equals(motion) || "horizontal_slash".equals(motion)));
        return new Attack(policy.number(0), (float) policy.number(1), (int) policy.number(2), (int) policy.number(3),
                policy.number(4), policy.number(5), null);
    }

    @Nullable
    static Attack chargedAttack(ItemStack weapon) {
        var type = WeaponTypeRegistry.getTypeForItem(weapon);
        if (weapon.isEmpty() || (type == null && !(weapon.getItem() instanceof SwordItem))
                || "none".equals(motionFor(weapon, AttackSlot.CHARGED, "horizontal_slash"))) {
            return null;
        }
        if (RULES != null) {
            return RULES.attack(npcWeaponType(weapon), 0, true, false);
        }
        return new Attack(3.4, 16, 18, 24, 0, 0.65, null);
    }

    static double weaponReach(LivingEntity entity) {
        ItemStack weapon = entity.getMainHandItem();
        var type = WeaponTypeRegistry.getTypeForItem(weapon);
        if (RULES != null && (type != null || weapon.getItem() instanceof SwordItem)) {
            return RULES.attack(npcWeaponType(weapon), 0, false, false).reach();
        }
        return entity instanceof net.minecraft.world.entity.player.Player ? 3.0 : 2.2;
    }

    static double estimateRetaliation(LivingEntity attacker, LivingEntity defender) {
        ItemStack weapon = attacker.getMainHandItem();
        var attackDamage = attacker.getAttribute(Attributes.ATTACK_DAMAGE);
        double damage = attackDamage == null ? 0 : attackDamage.getValue();
        var type = WeaponTypeRegistry.getTypeForItem(weapon);
        if (type != null || weapon.getItem() instanceof SwordItem) {
            String weaponType = npcWeaponType(weapon);
            float skillDamage = RULES == null ? 16 : RULES.attack(weaponType, 0, true, false).damage();
            double weaponDamage = weapon.getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_DAMAGE)
                    .stream().filter(modifier -> modifier.getOperation() == AttributeModifier.Operation.ADDITION)
                    .mapToDouble(AttributeModifier::getAmount).sum();
            damage = Math.max(damage, skillDamage + weaponDamage);
        }
        damage += EnchantmentHelper.getDamageBonus(weapon, defender.getMobType());
        // Damage-handling hooks apply effects to the world, so use a separate estimate here.
        if (ElementalDamageUtils.hasElement(weapon)) {
            float base = (float) damage;
            damage += ElementalDamageUtils.scaleElementBonusByLevel(
                    base * 0.35f, base, ElementalDamageUtils.getElementLevel(weapon));
        }
        return damage;
    }

    private static String motionFor(ItemStack weapon, AttackSlot slot, String fallback) {
        var type = WeaponTypeRegistry.getTypeForItem(weapon);
        String configured = type == null ? null : type.getDefaultMotion(slot);
        String motion = configured == null ? fallback : configured;
        var registered = SkillRegistry.getById(motion);
        return registered != null && registered.getCompatibleSlots().contains(slot) ? motion : "none";
    }

    @Nullable
    private static Method findStaggerCheck() {
        try {
            return Class.forName("the_four_primitives_and_weapons.events.PostureCombatHandler")
                    .getMethod("isStaggered", LivingEntity.class);
        } catch (ClassNotFoundException ignored) {
            return null;
        } catch (NoSuchMethodException error) {
            MawAlifeAddon.LOGGER.warn("Main mod posture API is unavailable", error);
            return null;
        }
    }

    private record AttackRules(Method choose, Method hits, Method reach, Method damage,
                               Method windup, Method recovery) {
        @Nullable
        static AttackRules find() {
            try {
                Class<?> rules = Class.forName("the_four_primitives_and_weapons.ai.EnemyAttackRules");
                Method choose = rules.getMethod("choose", String.class, int.class, boolean.class, boolean.class);
                Class<?> attack = choose.getReturnType();
                return new AttackRules(choose, rules.getMethod("hits", attack, double.class, double.class, double.class),
                        attack.getMethod("reach"), attack.getMethod("damage"),
                        attack.getMethod("windup"), attack.getMethod("recovery"));
            } catch (ClassNotFoundException ignored) {
                return null;
            } catch (NoSuchMethodException error) {
                MawAlifeAddon.LOGGER.warn("Main mod NPC attack rules are unavailable", error);
                return null;
            }
        }

        Attack attack(String type, int combo, boolean charged, boolean dash) {
            Object rule = invoke(choose, null, type, combo, charged, dash);
            return new Attack((Double) invoke(reach, rule), (Float) invoke(damage, rule),
                    (Integer) invoke(windup, rule), (Integer) invoke(recovery, rule), 0, 0, rule);
        }
    }

    private static Object invoke(Method method, @Nullable Object instance, Object... arguments) {
        try {
            return method.invoke(instance, arguments);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Unable to call main mod combat API " + method.getName(), error);
        }
    }
}
