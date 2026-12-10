package com.example.mawalife.entity.ai;

import com.example.mawalife.MawAlifeAddon;

import java.lang.reflect.Method;

import javax.annotation.Nullable;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;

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

    static boolean usesMotion(ItemStack weapon, AttackSlot slot, String motion) {
        return weapon.getItem() instanceof SwordItem && motion.equals(motionFor(weapon, slot, motion));
    }

    static boolean isStaggered(LivingEntity entity) {
        return STAGGERED != null && (Boolean) invoke(STAGGERED, null, entity);
    }

    static Attack attack(CombatPolicy.Context policy, ItemStack weapon, int combo, boolean dash) {
        var type = WeaponTypeRegistry.getTypeForItem(weapon);
        if (RULES != null) {
            return RULES.attack(type == null ? null : type.getId(), combo, dash);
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

        Attack attack(String type, int combo, boolean dash) {
            Object rule = invoke(choose, null, type, combo, false, dash);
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
