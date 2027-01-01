package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Pocket;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TripWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** String states carry the server's own models, so string is placed plain and does not join up with its neighbours. */
@Mixin(TripWireBlock.class)
abstract class TripWireMixin {
	@Inject(method = "getStateForPlacement", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$plain(BlockPlaceContext context, CallbackInfoReturnable<BlockState> info) {
		if (Pocket.isActive()) {
			info.setReturnValue(((Block)(Object)this).defaultBlockState());
		}
	}
}
