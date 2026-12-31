package com.example.mawalife.block;

import com.example.mawalife.init.AddonParticles;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * 夜だけ苔が光る石材。昼は元の苔むした石材と同じ見た目になる。
 *
 * 切り替えはランダムティックに任せるので、日暮れから少しずつ灯り、夜明けに少しずつ消える。
 */
public class NightMossBlock extends Block {

    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    public static final int LIGHT = 8;
    private static final int MAX_WATER_DEPTH = 6;

    public NightMossBlock(Block base) {
        super(Properties.copy(base).randomTicks().lightLevel(state -> state.getValue(LIT) ? LIGHT : 0));
        registerDefaultState(stateDefinition.any().setValue(LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT);
    }

    @Override
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(LIT) != level.isNight()) level.setBlock(pos, state.setValue(LIT, level.isNight()), UPDATE_CLIENTS);
    }

    /** 光っている間、ホタルが湧く。水底の石からは水辺に多く、ほかの石の周りにはまれに現れる */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(LIT)) return;
        BlockPos.MutableBlockPos surface = pos.above().mutable();
        while (level.getFluidState(surface).is(FluidTags.WATER) && surface.getY() < pos.getY() + MAX_WATER_DEPTH) surface.move(0, 1, 0);
        boolean waterside = surface.getY() > pos.getY() + 1;
        if (random.nextInt(waterside ? 8 : 40) != 0) return;
        int reach = waterside ? 5 : 2;
        // 低い所に多く、ときどき高い所にも湧く。
        int height = (int) (random.nextDouble() * random.nextDouble() * 8);
        BlockPos at = surface.offset(random.nextInt(reach * 2 + 1) - reach, height, random.nextInt(reach * 2 + 1) - reach);
        if (!level.isEmptyBlock(at) || level.isRainingAt(at)) return;
        level.addParticle(AddonParticles.FIREFLY.get(),
                at.getX() + random.nextDouble(), at.getY() + 0.3 + random.nextDouble() * 0.7, at.getZ() + random.nextDouble(), 0, 0, 0);
    }
}
