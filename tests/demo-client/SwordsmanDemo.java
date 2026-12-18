import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import com.example.mawalife.entity.WanderingSwordsmanEntity;
import com.example.mawalife.init.*;
import the_four_primitives_and_weapons.damage.*;
import the_four_primitives_and_weapons.util.KatanaFittings;

/** Isolated client demo: real AI and rendering, automated fixture/camera, framebuffer-to-ffmpeg recording. */
public final class SwordsmanDemo {
    private static final int WIDTH=3840, HEIGHT=2160, FPS=60, SCENE_TICKS=360;
    private final Minecraft mc;
    private final Path output;
    private final List<UUID> actors=new ArrayList<>();
    private UUID swordsman;
    private int landedHits,hazardTicks;
    private double travelled;
    private Vec3 previousPosition;
    private int ticks,sceneTicks,scene=-1,stopAt=-1,frames;
    private boolean requested,prepared,recording; private final java.util.Set<String> shots=new java.util.HashSet<>();
    private long nextFrame;
    private Process encoder;
    private OutputStream encoderInput;
    private NativeImage resized;
    private final ByteBuffer rgba=ByteBuffer.allocate(WIDTH*HEIGHT*4).order(ByteOrder.LITTLE_ENDIAN);
    private final String[] titles={"01  斬撃と二刀流","02  障害物のある地形での戦闘","03  崖際での撤退"};
    private final String[] notes={"左右の刀で交互に攻撃","移動先の足場と障害物を確認","崖を避けて離脱し、再び接近して攻撃"};
    private SwordsmanDemo(Minecraft mc,String path){this.mc=mc;output=Path.of(path);}
    public static void install(Minecraft mc,String output){
        var demo=new SwordsmanDemo(mc,output);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL,false,TickEvent.ClientTickEvent.class,demo::tick);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST,false,TickEvent.RenderTickEvent.class,demo::render);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST,false,RenderGuiEvent.Post.class,demo::overlay);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST,false,net.minecraftforge.event.entity.living.LivingDamageEvent.class,demo::damage);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST,false,TickEvent.ServerTickEvent.class,demo::serverTick);
    }
    private void damage(net.minecraftforge.event.entity.living.LivingDamageEvent event){
        var attacker=event.getSource().getEntity();
        if(attacker!=null && attacker.getUUID().equals(swordsman))landedHits++;
    }
    private void serverTick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END || event.getServer()!=mc.getSingleplayerServer() || swordsman==null)return;
        var actor=event.getServer().overworld().getEntity(swordsman);
        if(actor==null)return;
        Vec3 position=actor.position();
        if(previousPosition!=null)travelled+=Math.hypot(position.x-previousPosition.x,position.z-previousPosition.z);
        previousPosition=position;
        if(actor.level().getBlockState(actor.blockPosition().below()).is(Blocks.MAGMA_BLOCK))hazardTicks++;
    }

    private void trace(String message){try{Files.writeString(output.resolveSibling("demo-trace.log"),message+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}catch(IOException e){throw new UncheckedIOException(e);}}
    private <T>T server(Function<ServerPlayer,T> action){
        try{
            var server=mc.getSingleplayerServer();var id=mc.player.getUUID();
            return server.submit(()->action.apply(Objects.requireNonNull(server.getPlayerList().getPlayer(id)))).get(15,TimeUnit.SECONDS);
        }catch(Exception e){throw new RuntimeException(e);}
    }
    private void aim(Vec3 point){
        var delta=point.subtract(mc.player.getEyePosition());
        float yaw=(float)(Math.toDegrees(Math.atan2(delta.z,delta.x))-90);
        float pitch=(float)-Math.toDegrees(Math.atan2(delta.y,Math.hypot(delta.x,delta.z)));
        mc.player.setYRot(yaw);mc.player.yRotO=yaw;mc.player.setXRot(pitch);mc.player.xRotO=pitch;
    }
    private ItemStack blade(Item item,ElementType element,int color){
        var stack=new ItemStack(item);ElementalDamageUtils.setElement(stack,element,1);
        ElementalDamageUtils.setElementKind(stack,ElementDamageKind.PHYSICAL);
        KatanaFittings.setTsuka(stack,color);KatanaFittings.setTsukaBase(stack,0xDFD4B6);
        KatanaFittings.setTsukaWrap(stack,"hineri");KatanaFittings.setTsubaStyle(stack,"mokko");
        return stack;
    }
    private Zombie enemy(ServerPlayer player,double x,double z,LivingEntity target,double damage){
        var mob=EntityType.ZOMBIE.create(player.serverLevel());
        mob.moveTo(x,65,z,180,0);mob.setPersistenceRequired();
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);mob.setHealth(500);
        mob.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(damage);
        mob.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
        mob.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_SWORD));
        player.serverLevel().addFreshEntity(mob);mob.setTarget(target);actors.add(mob.getUUID());return mob;
    }
    private void fixture(int stage){
        server(player->{
            var level=player.serverLevel();
            for(UUID id:actors){var entity=level.getEntity(id);if(entity!=null)entity.discard();}actors.clear();
            for(int x=-17;x<=17;x++)for(int z=-13;z<=13;z++){
                for(int y=60;y<64;y++)level.setBlock(new BlockPos(x,y,z),Blocks.STONE.defaultBlockState(),2);
                level.setBlock(new BlockPos(x,64,z),Blocks.GRASS_BLOCK.defaultBlockState(),2);
                for(int y=65;y<70;y++)level.setBlock(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState(),2);
            }
            level.setDayTime(1000);level.setWeatherParameters(0,0,false,false);
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,level.getServer());
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,level.getServer());
            level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false,level.getServer());
            player.setGameMode(GameType.SPECTATOR);player.getInventory().clearContent();
            landedHits=0;hazardTicks=0;travelled=0;previousPosition=null;
            var actor=AddonEntities.WANDERING_SWORDSMAN.get().create(level);
            actor.moveTo(stage==1?-6.5:stage==2?-1.5:-1.5,65,.5,-90,0);
            actor.setYHeadRot(-90);actor.setYBodyRot(-90);
            actor.getAttribute(Attributes.MAX_HEALTH).setBaseValue(stage==2?40:80);actor.setHealth(stage==2?12:80);
            actor.setPersistenceRequired();
            actor.setItemInHand(InteractionHand.MAIN_HAND,blade(stage==0?AddonItems.TANTO.get():AddonItems.KATANA.get(),ElementType.WIND,0x28465C));
            actor.setItemInHand(InteractionHand.OFF_HAND,stage==1?ItemStack.EMPTY:blade(AddonItems.TANTO.get(),ElementType.FIRE,0x8E3038));
            level.addFreshEntity(actor);actors.add(actor.getUUID());swordsman=actor.getUUID();
            if(stage==1){
                for(int z=-2;z<=2;z++)for(int y=65;y<=67;y++)level.setBlock(new BlockPos(0,y,z),Blocks.STONE_BRICKS.defaultBlockState(),2);
                for(int x=2;x<=4;x++)for(int z=-6;z<=-4;z++)for(int y=61;y<=64;y++)level.setBlock(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState(),2);
                for(int x=3;x<=4;x++)for(int z=3;z<=4;z++)level.setBlock(new BlockPos(x,64,z),Blocks.MAGMA_BLOCK.defaultBlockState(),2);
                for(int z=6;z<=8;z++)level.setBlock(new BlockPos(-3,65,z),Blocks.STONE_BRICKS.defaultBlockState(),2);
            }
            if(stage==2){
                for(int x=-6;x<=-3;x++)for(int z=-3;z<=3;z++)for(int y=61;y<=64;y++)level.setBlock(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState(),2);
            }
            var enemy=enemy(player,stage==1?6.5:2.5,.5,actor,stage==2?30:2);
            if(stage==2) enemy.setNoAi(true);
            actor.hurt(level.damageSources().mobAttack(enemy),.01f);actor.setDeltaMovement(Vec3.ZERO);
            if(stage==0)enemy(player,3,2,actor,1);
            double cx=stage==1?8:stage==2?6:5;
            double cy=stage==1?73:stage==2?72:69;
            double cz=stage==1?13:stage==2?10:9;
            player.connection.teleport(cx,cy,cz,150,25);
            return true;
        });
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.options.hideGui=false;
        trace("SCENE "+stage+" frame="+frames+" "+titles[stage]);
    }
    private void startRecording()throws IOException{
        mc.getWindow().setWidth(WIDTH);
        mc.getWindow().setHeight(HEIGHT);
        mc.resizeDisplay();
        trace("RENDER "+mc.getMainRenderTarget().width+"x"+mc.getMainRenderTarget().height+" requestedFPS="+FPS);
        var path=output.resolveSibling("swordsman-demo.mp4");
        encoder=new ProcessBuilder("/opt/homebrew/bin/ffmpeg","-y","-hide_banner","-loglevel","warning",
                "-f","rawvideo","-pixel_format","rgba","-video_size",WIDTH+"x"+HEIGHT,"-framerate",Integer.toString(FPS),"-i","pipe:0",
                "-an","-c:v","libx264","-preset","ultrafast","-threads","2","-crf","16","-pix_fmt","yuv420p","-movflags","+faststart",path.toString())
                .redirectError(output.resolveSibling("encoder.log").toFile()).start();
        encoderInput=new BufferedOutputStream(encoder.getOutputStream(),WIDTH*HEIGHT*4);
        resized=new NativeImage(WIDTH,HEIGHT,false);recording=true;nextFrame=System.nanoTime();trace("RECORD "+path);
    }
    private void overlay(RenderGuiEvent.Post event){
        if(!recording || scene<0)return;
        var gui=event.getGuiGraphics();
        gui.fill(8,8,330,48,0xA0000000);
        gui.drawString(mc.font,"Lispで動く放浪剣士",16,14,0xFFFFFF,true);
        gui.drawString(mc.font,titles[scene],16,27,0xF2DD99,true);
        gui.drawString(mc.font,notes[scene],16,39,0xDDDDDD,true);
    }
    private void render(TickEvent.RenderTickEvent event){
        if(event.phase!=TickEvent.Phase.END || !recording || mc.screen!=null || mc.level==null)return;
        long now=System.nanoTime();if(now<nextFrame)return;nextFrame=now+1000000000L/FPS;
        try(var full=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
            if(full.getWidth()!=WIDTH || full.getHeight()!=HEIGHT)
                throw new IOException("Expected native 4K framebuffer, got "+full.getWidth()+"x"+full.getHeight());
            // Screenshot already has the target resolution; avoid a redundant 4K resample.
            rgba.clear();rgba.asIntBuffer().put(full.getPixelsRGBA());
            encoderInput.write(rgba.array());frames++;
            if(sceneTicks>=100 && sceneTicks<=120 && shots.add("scene-"+scene)){full.writeToFile(output.resolveSibling("scene-"+scene+".png"));}
        }catch(Throwable e){finish(e);}
    }
    private void finish(Throwable error){
        if(stopAt>=0)return;recording=false;
        try{
            if(encoderInput!=null)encoderInput.close();
            if(encoder!=null && (!encoder.waitFor(30,TimeUnit.SECONDS)||encoder.exitValue()!=0))throw new IOException("Video encoder failed");
            if(resized!=null)resized.close();
            if(error!=null)throw new RuntimeException(error);
            Files.writeString(output,"PASS autonomous client recording; frames="+frames+"\nPASS\n");
        }catch(Throwable failure){try{var trace=new StringWriter();failure.printStackTrace(new PrintWriter(trace));Files.writeString(output,"FAIL\n"+trace);}catch(IOException ignored){}}
        stopAt=ticks+15;
    }
    private void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;ticks++;
        if(stopAt>=0){if(ticks>=stopAt)mc.stop();return;}
        try{
            if(ticks>8000)throw new IllegalStateException("Demo timed out");
            if(!requested){requested=true;
                mc.createWorldOpenFlows().createFreshLevel("swordsman_demo",new LevelSettings("Swordsman demo",GameType.CREATIVE,false,Difficulty.NORMAL,true,new GameRules(),WorldDataConfiguration.DEFAULT),
                        new WorldOptions(17,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());return;
            }
            if(mc.level==null||mc.player==null||mc.getSingleplayerServer()==null||mc.screen!=null)return;
            if(!prepared){prepared=true;scene=0;fixture(scene);sceneTicks=-60;return;}
            sceneTicks++;
            if(sceneTicks<0){aim(new Vec3(0,65.8,.5));return;}
            if(!recording && frames==0)startRecording();
            // Camera follows the action automatically; the combatants use their normal AI.
            Vec3 focus=server(player->{var actor=player.serverLevel().getEntity(swordsman);return actor==null?new Vec3(0,65.8,0):actor.position().add(0,1,0);});
            aim(scene==1?new Vec3(0,65.8,0):focus);
            if(sceneTicks%40==0) {
                trace("TRACK scene="+scene+" t="+sceneTicks+" frame="+frames+" actor="+focus);
                trace(server(p->{
                    var actor=(WanderingSwordsmanEntity)p.serverLevel().getEntity(swordsman);
                    return actor==null?"STATE missing":"STATE scene="+scene+" t="+sceneTicks+" alert="+actor.getAlertState()
                            +" target="+(actor.getTarget()!=null)+" distance="+(actor.getTarget()==null?0:actor.distanceTo(actor.getTarget()));
                }));
            }
            if(sceneTicks>=SCENE_TICKS){
                trace(server(p->"METRICS scene="+scene+" hits="+landedHits+" travel="+travelled+" magmaTicks="+hazardTicks));
                if(scene==2){finish(null);return;}
                scene++;fixture(scene);sceneTicks=0;
            }
        }catch(Throwable error){finish(error);}
    }
}
