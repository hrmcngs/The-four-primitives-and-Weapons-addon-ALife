package com.example.mawalife.entity.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.*;
import net.minecraft.world.level.pathfinder.*;

/** Keep vanilla pathfinding, but allow genuinely protected contact surfaces for this individual. */
public final class SwordsmanNavigation extends GroundPathNavigation {
    public SwordsmanNavigation(Mob mob,Level level){super(mob,level);}
    @Override protected PathFinder createPathFinder(int maximum) {
        nodeEvaluator=new WalkNodeEvaluator(){
            private TerrainHazards hazards;
            @Override public BlockPathTypes getBlockPathType(BlockGetter world,int x,int y,int z,Mob entity){
                BlockPathTypes original=super.getBlockPathType(world,x,y,z,entity);
                String name=original.name();
                if(!name.contains("DAMAGE")&&!name.contains("DANGER")&&!name.contains("POWDER_SNOW"))return original;
                if(hazards==null)hazards=new TerrainHazards(entity);
                var feet=new BlockPos(x,y,z);
                var below=feet.below();
                var body=hazards.inspect(world,feet,world.getBlockState(feet));
                var floor=hazards.inspect(world,below,world.getBlockState(below));
                boolean actualHazard=!body.kind().equals("safe")||!floor.kind().equals("safe");
                return actualHazard&&!body.dangerous()&&!floor.dangerous()?BlockPathTypes.WALKABLE:original;
            }
        };
        nodeEvaluator.setCanPassDoors(true);
        return new PathFinder(nodeEvaluator,maximum);
    }
}
