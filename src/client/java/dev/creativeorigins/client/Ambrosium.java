package dev.creativeorigins.client;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Ambrosium is an invisible light. Used on a block it leaves a dim one against that face, and up to three more added
 * to the same place each make it brighter. A gleaming dart leaves one too.
 */
final class Ambrosium {
	private static final int STEP = 4;
	private static final float[] PITCH = {1.587401F, 1.7817974F, 2.0F};

	private Ambrosium() {
	}

	static InteractionResult place(ItemStack stack, UseOnContext use) {
		BlockPlaceContext context = new BlockPlaceContext(use);
		Level level = context.getLevel();
		boolean added = add(level, use.getClickedPos()) || add(level, context.getClickedPos())
			|| context.canPlace() && light(level, context.getClickedPos());
		if (!added) {
			return InteractionResult.FAIL;
		}
		stack.consume(1, context.getPlayer());
		return InteractionResult.SUCCESS;
	}

	/** One more in a place that has some already; false if there is none there or it is full. */
	private static boolean add(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!state.is(Blocks.LIGHT) || state.getValue(LightBlock.LEVEL) >= LightBlock.MAX_LEVEL) {
			return false;
		}
		int more = Math.min(LightBlock.MAX_LEVEL, state.getValue(LightBlock.LEVEL) + STEP);
		if (level instanceof ServerLevel server) {
			server.setBlockAndUpdate(pos, state.setValue(LightBlock.LEVEL, more));
			server.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1.0F,
				PITCH[Math.min(PITCH.length - 1, Math.max(0, more / STEP - 2))]);
		}
		return true;
	}

	/** True if there is room for a light here, which the server then puts in. It can sit in water. */
	static boolean light(Level level, BlockPos pos) {
		BlockState there = level.getBlockState(pos);
		boolean water = there.is(Blocks.WATER) && there.getFluidState().isSource();
		if (!there.isAir() && !water || !level.getWorldBorder().isWithinBounds(pos)) {
			return false;
		}
		if (level instanceof ServerLevel server) {
			server.setBlockAndUpdate(pos, Blocks.LIGHT.defaultBlockState()
				.setValue(LightBlock.LEVEL, STEP).setValue(LightBlock.WATERLOGGED, water));
			server.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
		}
		return true;
	}
}
