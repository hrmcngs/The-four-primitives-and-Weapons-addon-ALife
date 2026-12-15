import java.util.HashSet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import com.example.mawalife.entity.*;
import com.example.mawalife.init.*;
import the_four_primitives_and_weapons.damage.ElementalDamageUtils;

public final class SwordsmanEquipmentSmoke {
    static void check(boolean v, String m) { if (!v) throw new AssertionError(m); }
    static final class Probe extends Zombie {
        ItemStack observed;
        boolean fail;
        Probe(ServerLevel level) { super(EntityType.ZOMBIE, level); }
        @Override public boolean hurt(DamageSource source, float amount) {
            observed = ((net.minecraft.world.entity.LivingEntity)source.getEntity()).getMainHandItem();
            if (fail) throw new IllegalStateException("probe");
            return false;
        }
    }
    public static String run(MinecraftServer server) {
        var level = server.overworld();
        for (var profile : SwordsmanLoadouts.PROFILES)
            check(profile.main() != SwordsmanLoadouts.Weapon.ODACHI && profile.off() != SwordsmanLoadouts.Weapon.ODACHI, "No odachi in spawn candidates");
        check("small_sword".equals(the_four_primitives_and_weapons.skill.WeaponTypeRegistry.getTypeForItem(new ItemStack(AddonItems.TANTO.get())).getId()), "Tanto uses existing small_sword type from main JSON");
        check("katana".equals(the_four_primitives_and_weapons.skill.WeaponTypeRegistry.getTypeForItem(new ItemStack(AddonItems.KATANA.get())).getId()), "Katana uses existing katana type from main JSON");
        check("katana".equals(the_four_primitives_and_weapons.skill.WeaponTypeRegistry.getTypeForItem(new ItemStack(AddonItems.ODACHI.get())).getId()), "Odachi remains in katana family");
        var pairs = new HashSet<String>();
        for (int i = 0; i < 256; i++) {
            var mob = AddonEntities.WANDERING_SWORDSMAN.get().create(level);
            var main = mob.getMainHandItem(); var off = mob.getOffhandItem();
            check(!main.isEmpty(), "Always a main weapon");
            check(!main.is(AddonItems.ODACHI.get()) && !off.is(AddonItems.ODACHI.get()), "No odachi in either hand");
            check(ElementalDamageUtils.hasElement(main) && (off.isEmpty() || ElementalDamageUtils.hasElement(off)), "Both weapons have elements");
            pairs.add(main.getItem().toString() + "/" + off.getItem());
            var saved = mob.saveWithoutId(new CompoundTag());
            var restored = AddonEntities.WANDERING_SWORDSMAN.get().create(level);
            restored.load(saved);
            check(ItemStack.matches(main, restored.getMainHandItem()) && ItemStack.matches(off, restored.getOffhandItem()), "Equipment persists");
            check(mob.getHairColorIndex() == restored.getHairColorIndex()
                    && mob.getEyeColorIndex() == restored.getEyeColorIndex()
                    && mob.getHairLength() == restored.getHairLength(), "Appearance persists");
            mob.discard(); restored.discard();
        }
        check(pairs.size() == 6, "All six active loadouts appear: " + pairs.size());
        var mob = AddonEntities.WANDERING_SWORDSMAN.get().create(level);
        mob.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AddonItems.KATANA.get()));
        mob.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(AddonItems.TANTO.get()));
        var main = mob.getMainHandItem(); var off = mob.getOffhandItem();
        var probe = new Probe(level);
        mob.strikeWithHand(probe, InteractionHand.OFF_HAND, 3);
        check(probe.observed == off, "Damage hooks see offhand weapon");
        check(mob.getMainHandItem() == main && mob.getOffhandItem() == off, "No inventory swaps");
        probe.fail = true;
        try { mob.strikeWithHand(probe, InteractionHand.OFF_HAND, 3); throw new AssertionError("Expected probe exception"); }
        catch (IllegalStateException expected) { check(expected.getMessage().equals("probe"), "Expected exception"); }
        check(mob.getMainHandItem() == main, "Attack context restores after errors");
        mob.discard(); probe.discard();
        return "PASS six loadouts, no odachi, both weapon elements, equipment/appearance persistence, offhand damage context\nPASS\n";
    }
}
