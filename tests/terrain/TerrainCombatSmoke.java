import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import com.example.mawalife.entity.ai.CombatTerrain;
import com.example.mawalife.init.AddonEntities;

public final class TerrainCombatSmoke {
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    public static String run(MinecraftServer server) {
        var level = server.overworld();
        for (int x=12;x<=28;x++) for(int z=12;z<=28;z++) {
            for(int y=77;y<80;y++) level.setBlock(new BlockPos(x,y,z), Blocks.STONE.defaultBlockState(), 2);
            for(int y=80;y<84;y++) level.setBlock(new BlockPos(x,y,z), Blocks.AIR.defaultBlockState(), 2);
        }
        var mob = AddonEntities.WANDERING_SWORDSMAN.get().create(level);
        mob.moveTo(20.5,80,20.5,0,0);
        mob.setOnGround(true);
        var terrain = new CombatTerrain(mob);
        Vec3 desired = new Vec3(24.5,80,20.5);
        check(terrain.canBurst(new Vec3(1,0,0),2.5), "Flat burst works");
        var point = terrain.choose(desired,null,2.8,false);
        check(point != null && point.x>22, "Flat approach advances");
        var originalPath = mob.getNavigation().createPath(new BlockPos(24,80,20),0);
        check(originalPath != null && terrain.pathSafe(originalPath), "Validate vanilla path on flat ground");
        // An intact far bank must not hide a hole between start and landing.
        for(int y=77;y<80;y++) for(int z=19;z<=21;z++) level.setBlock(new BlockPos(22,y,z),Blocks.AIR.defaultBlockState(),2);
        check(!terrain.canBurst(new Vec3(1,0,0),3.5), "Reject gap despite safe landing bank");
        check(!terrain.pathSafe(originalPath), "Previously safe path invalidates when floor disappears");
        point = terrain.choose(desired,null,2.8,false);
        check(point != null && terrain.observe(mob.position(),point).supported(), "Choose safe side of gap");
        for(int y=77;y<80;y++) for(int z=19;z<=21;z++) level.setBlock(new BlockPos(22,y,z),Blocks.STONE.defaultBlockState(),2);
        level.setBlock(new BlockPos(22,79,20),Blocks.MAGMA_BLOCK.defaultBlockState(),2);
        check(!terrain.canBurst(new Vec3(1,0,0),2.5), "Reject magma en route");
        level.setBlock(new BlockPos(22,79,20),Blocks.STONE.defaultBlockState(),2);
        for(int z=18;z<=22;z++) for(int y=80;y<=82;y++) level.setBlock(new BlockPos(22,y,z),Blocks.STONE.defaultBlockState(),2);
        mob.moveTo(21.5,80,20.5,0,0);
        point = terrain.choose(desired,null,2.8,false);
        check(point != null && Math.abs(point.z-20.5)>.5 && terrain.observe(mob.position(),point).clear(), "Route around wall");
        for(int z=18;z<=22;z++) for(int y=80;y<=82;y++) level.setBlock(new BlockPos(22,y,z),Blocks.AIR.defaultBlockState(),2);
        for(int z=18;z<=22;z++) level.setBlock(new BlockPos(22,80,z),Blocks.STONE.defaultBlockState(),2);
        mob.moveTo(20.5,80,20.5,0,0);
        var step = terrain.observe(mob.position(),desired);
        check(step.supported() && step.clear() && step.rise()==1, "Measure traversable one-block step");
        check(!terrain.canBurst(new Vec3(1,0,0),2.5), "Do not dash into step");
        mob.discard();
        return "PASS terrain geometry: flat ground, intermediate gap, magma, wall detour, one-block step\nPASS\n";
    }
}
