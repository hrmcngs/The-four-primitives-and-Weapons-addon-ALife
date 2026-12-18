import java.util.*;
import com.mojang.authlib.GameProfile;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import com.example.mawalife.entity.WanderingSwordsmanEntity;
import com.example.mawalife.entity.ai.*;
import com.example.mawalife.init.*;
import the_four_primitives_and_weapons.skill.MotionExecutor;

public final class PlayerMotionSmoke {
    static void check(boolean v,String message){if(!v)throw new AssertionError(message);}
    static final class Observer extends FakePlayer {
        final List<ClientboundLevelParticlesPacket> dust=new ArrayList<>();
        Observer(ServerLevel level) {
            super(level,new GameProfile(UUID.randomUUID(),"MotionObserver"));
            connection=new ServerGamePacketListenerImpl(level.getServer(),new Connection(PacketFlow.SERVERBOUND){
                @Override public void send(Packet<?> packet, net.minecraft.network.PacketSendListener listener) { send(packet); }
                @Override public void send(Packet<?> packet) {
                    if(packet instanceof ClientboundLevelParticlesPacket p && p.getParticle() instanceof DustParticleOptions) dust.add(p);
                }
            },this);
        }
    }
    static void set(Object obj,String name,Object value)throws Exception{
        var field=obj.getClass().getDeclaredField(name);field.setAccessible(true);field.set(obj,value);
    }
    static void begin(SwordsmanCombatGoal goal,LivingEntity target,MainModCombat.Attack attack,ItemStack stack,long now)throws Exception{
        set(goal,"attackWeapon",stack.copy());set(goal,"attackHand",InteractionHand.MAIN_HAND);
        var method=goal.getClass().getDeclaredMethod("beginStrike",LivingEntity.class,MainModCombat.Attack.class,long.class,boolean.class,int.class);
        method.setAccessible(true);method.invoke(goal,target,attack,now,false,0);
        set(goal,"strikeDirection",new Vec3(0,0,1));
    }
    static void finish(SwordsmanCombatGoal goal,LivingEntity target,long now)throws Exception{
        var method=goal.getClass().getDeclaredMethod("finishStrike",LivingEntity.class,long.class);method.setAccessible(true);method.invoke(goal,target,now);
    }
    static LivingEntity victim(ServerLevel level,double x,double z){
        var zombie=EntityType.ZOMBIE.create(level);zombie.setNoAi(true);zombie.setNoGravity(true);
        zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);zombie.setHealth(1000);
        zombie.moveTo(x,80,z,0,0);level.addFreshEntity(zombie);return zombie;
    }
    public static String run(MinecraftServer server)throws Exception{
        var level=server.overworld();
        var mob=AddonEntities.WANDERING_SWORDSMAN.get().create(level);mob.moveTo(20.5,80,20.5,0,0);
        mob.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(AddonItems.KATANA.get()));mob.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
        var player=new Observer(level);player.moveTo(20.5,80,20.5,0,0);
        player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(AddonItems.KATANA.get()));
        level.players().add(player);
        try {
            var context=new CombatPolicy.Context();
            String[] expected={"upper_left_slash","upper_right_slash","horizontal_slash"};
            for(int i=0;i<3;i++) check(MainModCombat.attack(context,mob.getMainHandItem(),i,false).motion().equals(expected[i]),"Player default combo "+i);
            var targets=List.of(victim(level,20.5,23.5),victim(level,23.3,21.5),victim(level,20.5,18.5),victim(level,20.5,26));
            var attack=MainModCombat.attack(context,mob.getMainHandItem(),0,false);
            boolean[] expectedHits=new boolean[targets.size()];
            for(int i=0;i<targets.size();i++)expectedHits[i]=attack.hits(mob,InteractionHand.MAIN_HAND,new Vec3(0,0,1),targets.get(i));
            MotionExecutor.executeMotion("upper_left_slash",player,0,1);
            for(int i=0;i<targets.size();i++)check((targets.get(i).getHealth()<1000)==expectedHits[i],"Match actual player hitbox "+i);
            var playerDust=List.copyOf(player.dust);check(playerDust.size()==3,"Actual player slash has three fan clusters: "+playerDust.size()+" "+playerDust.stream().map(p->p.getX()+","+p.getY()+","+p.getZ()).toList());
            for(var target:targets){target.setHealth(1000);target.invulnerableTime=0;}
            var goal=new SwordsmanCombatGoal(mob);long now=level.getGameTime();
            begin(goal,targets.get(0),attack,mob.getMainHandItem(),now);player.dust.clear();finish(goal,targets.get(0),now);
            for(int i=0;i<targets.size();i++)check((targets.get(i).getHealth()<1000)==expectedHits[i],"Mob applies same area hits "+i);
            check(player.dust.size()==playerDust.size(),"Same fan cluster count");
            for(int i=0;i<playerDust.size();i++){
                var a=playerDust.get(i);var b=player.dust.get(i);
                check(Math.abs(a.getX()-b.getX())<1e-6 && Math.abs(a.getY()-b.getY())<1e-6 && Math.abs(a.getZ()-b.getZ())<1e-6,"Same player fan coordinates "+i);
            }
            check(targets.get(1).getHealth()<1000,"Side enemy is hit by broad player slash");
            // Off-hand trails use the same mirrored player context and the shorter weapon's range.
            player.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(AddonItems.TANTO.get()));
            mob.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(AddonItems.TANTO.get()));
            player.dust.clear();
            var snapshot=the_four_primitives_and_weapons.skill.AttackHandContext.create(player,InteractionHand.OFF_HAND,new HashSet<>());
            snapshot.run(()->MotionExecutor.executeMotion("upper_left_slash",player,0,1));
            var offDust=List.copyOf(player.dust);
            player.dust.clear();
            var offAttack=MainModCombat.attack(context,mob.getOffhandItem(),0,false);
            SwordsmanMotionEffects.emit(mob,mob.getOffhandItem(),InteractionHand.OFF_HAND,new Vec3(0,0,1),offAttack);
            check(offDust.size()==3 && player.dust.size()==3,"Offhand fan count matches player");
            for(int i=0;i<3;i++){
                var a=offDust.get(i);var b=player.dust.get(i);
                check(Math.abs(a.getX()-b.getX())<1e-6 && Math.abs(a.getY()-b.getY())<1e-6 && Math.abs(a.getZ()-b.getZ())<1e-6,"Same offhand mirrored coordinates "+i);
            }
            player.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
            mob.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
            var chargeMethod=MainModCombat.class.getDeclaredMethod("chargedAttack",ItemStack.class);chargeMethod.setAccessible(true);
            var spin=(MainModCombat.Attack)chargeMethod.invoke(null,mob.getMainHandItem());check(spin.motion().equals("spin_slash"),"Player default charge is spin");
            for(var target:targets){target.setHealth(1000);target.invulnerableTime=0;}
            begin(goal,targets.get(0),spin,mob.getMainHandItem(),now);finish(goal,targets.get(0),now);
            check(targets.get(2).getHealth()==1000,"Spin does not hit behind before sweeping there");
            for(int tick=1;tick<4;tick++) finish(goal,targets.get(0),now+tick);
            float backHealth=targets.get(2).getHealth();check(backHealth<1000,"Spin reaches rear after sweeping half turn");
            for(int tick=4;tick<16;tick++)finish(goal,targets.get(0),now+tick);
            check(targets.get(2).getHealth()==backHealth,"Spin hits each victim once");
            for(var target:targets)target.discard();mob.discard();
            return "PASS player defaults, actual player-vs-mob area hits and fan packets, timed spin arc, no repeated spin hits\nPASS\n";
        }finally{level.players().remove(player);}
    }
}
