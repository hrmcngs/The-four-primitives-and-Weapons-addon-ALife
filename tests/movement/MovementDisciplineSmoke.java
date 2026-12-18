import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import com.example.mawalife.init.*;
import com.example.mawalife.entity.ai.*;

public final class MovementDisciplineSmoke {
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    public static String run(MinecraftServer server)throws Exception{
        var world=server.overworld();
        for(int x=-8;x<=8;x++)for(int z=-8;z<=8;z++)world.setBlock(new BlockPos(x,79,z),Blocks.STONE.defaultBlockState(),2);
        var mob=AddonEntities.WANDERING_SWORDSMAN.get().create(world);
        mob.moveTo(.5,80,.5,0,0);mob.setOnGround(true);
        mob.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(AddonItems.TANTO.get()));mob.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
        world.addFreshEntity(mob);
        var enemy=EntityType.ZOMBIE.create(world);enemy.setNoAi(true);enemy.setNoGravity(true);
        enemy.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);enemy.setHealth(1000);
        enemy.moveTo(.5,80,3.8,180,0);world.addFreshEntity(enemy);
        mob.hurt(world.damageSources().mobAttack(enemy),.01f);mob.setDeltaMovement(Vec3.ZERO);
        var start=mob.position();double maximum=0;long now=world.getGameTime();
        var data=(net.minecraft.world.level.storage.ServerLevelData)world.getLevelData();
        try{
            for(int tick=0;tick<160;tick++){
                data.setGameTime(now+tick);mob.tick();
                maximum=Math.max(maximum,mob.position().distanceTo(start));
            }
            check(enemy.getHealth()<1000,"Mob must actually attack the stationary target");
            check(maximum<1.75,"Avoid endless orbit against stationary target; movement="+maximum);
            var terrain=new CombatTerrain(mob);
            mob.moveTo(.5,80,.5,0,0);
            world.setBlock(new BlockPos(2,79,0),Blocks.MAGMA_BLOCK.defaultBlockState(),2);
            check(!terrain.canWalkTo(new Vec3(1.5,80,.5)),"Keep knockback margin from magma edge");
            mob.moveTo(2.5,80,.5,0,0);mob.setOnGround(true);
            check(terrain.inDanger(),"Recognize being pushed onto magma");
            var escape=terrain.choose(new Vec3(-1,80,.5),enemy,3,false);
            check(escape!=null && terrain.canWalkTo(escape),"Permit escape across the existing unsafe surface");
            for(int tick=160;tick<220;tick++){data.setGameTime(now+tick);mob.tick();}
            check(!terrain.inDanger(),"Actual AI must leave magma instead of continuing its attack");
            levelReset: {
                world.setBlock(new BlockPos(2,79,0),Blocks.STONE.defaultBlockState(),2);
                for(int x=-6;x<=-3;x++)for(int z=-3;z<=3;z++){
        for(int y=76;y<=79;y++)world.setBlock(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState(),2);
        world.setBlock(new BlockPos(x,75,z),Blocks.STONE.defaultBlockState(),2);
    }
    mob.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(AddonItems.KATANA.get()));
    mob.moveTo(-1.5,80,.5,-90,0);mob.setYHeadRot(-90);mob.setYBodyRot(-90);mob.setOnGround(true);mob.setDeltaMovement(Vec3.ZERO);
                mob.setHealth(12);enemy.moveTo(2.5,80,.5,90,0);
                enemy.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(40);
                mob.hurt(world.damageSources().mobAttack(enemy),.01f);mob.setDeltaMovement(Vec3.ZERO);
                for(int tick=220;tick<255;tick++){data.setGameTime(now+tick);mob.tick();check(mob.getY()>=79.9,"Retreat must not enter the cliff behind the actor");}
                double spacing=mob.distanceTo(enemy);
                check(spacing>3.5 && spacing<6.8,"Stop retreat at a useful distance instead of drifting away: "+spacing);
                check(mob.getTarget()==enemy,"Keep opponent after tactical retreat");
            check(mob.canSeeCombatTarget(enemy),"Face opponent after stopping retreat");
                float beforeCounterattack=enemy.getHealth();
                for(int tick=255;tick<655;tick++){
                    data.setGameTime(now+tick);mob.tick();
                    check(mob.getY()>=79.9,"Counterattack must still avoid the cliff");
                }
                check(enemy.getHealth()<beforeCounterattack,"Withdrawal must lead to an actual counterattack, not endless watching");
            }
            return "PASS actual AI attacks without orbit; max displacement="+maximum+"; magma margin, emergency escape and cliff-safe counterattack\nPASS\n";
        }finally{data.setGameTime(now);mob.discard();enemy.discard();}
    }
}
