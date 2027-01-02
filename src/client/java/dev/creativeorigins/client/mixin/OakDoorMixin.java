package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.CustomBlocks;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** An oak door put down beside redstone must not come out "powered", which is how a skyroot door looks. */
@Mixin({DoorBlock.class, TrapDoorBlock.class})
abstract class OakDoorMixin {
	@Inject(method = "getStateForPlacement", at = @At("RETURN"), cancellable = true)
	private void creativeorigins$stayOak(BlockPlaceContext context, CallbackInfoReturnable<BlockState> info) {
		BlockState state = info.getReturnValue();
		if (state != null && CustomBlocks.isOakDoor(state)) {
			info.setReturnValue(state.setValue(BlockStateProperties.POWERED, false));
		}
	}
}
