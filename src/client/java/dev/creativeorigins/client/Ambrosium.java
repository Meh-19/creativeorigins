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

/** Ambrosium is an invisible light: used on a block, it leaves one against that face. A gleaming dart does the same. */
final class Ambrosium {
	private Ambrosium() {
	}

	static InteractionResult place(ItemStack stack, UseOnContext use) {
		BlockPlaceContext context = new BlockPlaceContext(use);
		if (!context.canPlace() || !light(context.getLevel(), context.getClickedPos())) {
			return InteractionResult.FAIL;
		}
		stack.consume(1, context.getPlayer());
		return InteractionResult.SUCCESS;
	}

	/** True if there is room for a light here, which the server then puts in. */
	static boolean light(Level level, BlockPos pos) {
		if (!level.getBlockState(pos).isAir() || !level.getWorldBorder().isWithinBounds(pos)) {
			return false;
		}
		if (level instanceof ServerLevel server) {
			server.setBlockAndUpdate(pos, Blocks.LIGHT.defaultBlockState());
			server.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
		}
		return true;
	}
}
