package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.CustomBlocks;
import dev.creativeorigins.client.Furniture;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemStack.class)
abstract class CustomBlockUseMixin {
	@Inject(method = "useOn", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$placeOriginBlock(UseOnContext context, CallbackInfoReturnable<InteractionResult> info) {
		InteractionResult result = CustomBlocks.use((ItemStack)(Object)this, context);
		if (result == null) {
			result = dev.creativeorigins.client.Extras.use((ItemStack)(Object)this, context);
		}
		if (result == null) {
			result = Furniture.use((ItemStack)(Object)this, context);
		}
		if (result != null) {
			info.setReturnValue(result);
		}
	}
}
