package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Soap;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Marks every layer of a soaped item, including those whose model has nothing to paint. */
@Mixin(ItemModelResolver.class)
public class SoapLayersMixin {
	@Inject(method = "appendItemLayers", at = @At("TAIL"))
	private void creativeorigins$soaped(ItemStackRenderState output, ItemStack item, ItemDisplayContext context, Level level,
		ItemOwner owner, int seed, CallbackInfo ci) {
		if (Soap.is(item)) {
			var state = (ItemStackAccessor) output;
			for (int i = 0; i < state.creativeorigins$count(); i++) {
				state.creativeorigins$layers()[i].tintLayers().add(Soap.TINT);
			}
		}
	}
}
