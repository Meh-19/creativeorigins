package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.NoteBlocks;
import dev.creativeorigins.client.Pocket;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(NoteBlock.class)
abstract class NoteBlockMixin {
	@Inject(method = "getStateForPlacement", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$plain(BlockPlaceContext context, CallbackInfoReturnable<BlockState> info) {
		if (Pocket.isActive()) {
			info.setReturnValue(((Block)(Object)this).defaultBlockState());
		}
	}

	@Inject(method = "playNote", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$remembered(Entity source, BlockState state, Level level, BlockPos pos, CallbackInfo info) {
		if (Pocket.isActive()) {
			NoteBlocks.play(level, pos);
			info.cancel();
		}
	}
}
