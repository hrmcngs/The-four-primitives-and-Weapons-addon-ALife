package com.example.mawalife.entity;

import com.example.mawalife.init.AddonItems;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import the_four_primitives_and_weapons.damage.*;
import the_four_primitives_and_weapons.util.KatanaFittings;

public final class SwordsmanEquipment {
    private static final ElementType[] ELEMENTS = java.util.Arrays.stream(ElementType.values())
            .filter(e -> e != ElementType.NONE).toArray(ElementType[]::new);
    private static final int[] COLORS = {0x242424, 0xE8DFCC, 0x8E3038, 0x28465C, 0x35604B, 0x674675, 0x93653B, 0xB99C62};
    private SwordsmanEquipment() {}
    public static ItemStack create(SwordsmanLoadouts.Weapon kind, RandomSource random) {
        if (kind == null) return ItemStack.EMPTY;
        var item = switch (kind) {
            case TANTO -> AddonItems.TANTO;
            case KATANA -> AddonItems.KATANA;
            case ODACHI -> AddonItems.ODACHI;
        };
        var stack = new ItemStack(item.get());
        ElementalDamageUtils.setElement(stack, ELEMENTS[random.nextInt(ELEMENTS.length)], 1);
        var kinds = ElementDamageKind.values();
        ElementalDamageUtils.setElementKind(stack, kinds[random.nextInt(kinds.length)]);
        KatanaFittings.setTsukaWrap(stack, KatanaFittings.WRAPS[random.nextInt(KatanaFittings.WRAPS.length)]);
        KatanaFittings.setTsubaStyle(stack, KatanaFittings.TSUBAS[random.nextInt(KatanaFittings.TSUBAS.length)]);
        KatanaFittings.setTsuka(stack, color(random));
        KatanaFittings.setTsukaBase(stack, color(random));
        KatanaFittings.setTsuba(stack, color(random));
        KatanaFittings.setKashira(stack, color(random));
        KatanaFittings.setFuchi(stack, color(random));
        KatanaFittings.setHabaki(stack, color(random));
        return stack;
    }
    private static int color(RandomSource random) { return COLORS[random.nextInt(COLORS.length)]; }
    public static boolean canDualWield(ItemStack main, ItemStack off) {
        return main.getItem() instanceof net.minecraft.world.item.SwordItem
                && off.getItem() instanceof net.minecraft.world.item.SwordItem
                && !(main.is(AddonItems.ODACHI.get()) && off.is(AddonItems.ODACHI.get()));
    }
}
