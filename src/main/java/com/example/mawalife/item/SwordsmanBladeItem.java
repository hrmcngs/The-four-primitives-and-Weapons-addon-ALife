package com.example.mawalife.item;

import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.Ingredient;

/** Equipment variants share the fitting system; actual length is defined by each model. */
public final class SwordsmanBladeItem extends SwordItem {
    private static final Tier IRON = new Tier() {
        public int getUses() { return 250; }
        public float getSpeed() { return 6; }
        public float getAttackDamageBonus() { return 2; }
        public int getLevel() { return 2; }
        public int getEnchantmentValue() { return 14; }
        public Ingredient getRepairIngredient() { return Ingredient.of(Items.IRON_INGOT); }
    };
    public SwordsmanBladeItem(int bonus, float speed) { super(IRON, bonus, speed, new Item.Properties()); }
}
