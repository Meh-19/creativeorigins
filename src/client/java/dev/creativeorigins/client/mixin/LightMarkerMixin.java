package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Extras;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Holding ambrosium shows where the lights are, as holding a light block does. */
@Mixin(ClientLevel.class)
abstract class LightMarkerMixin {
	@Inject(method = "getMarkerParticleTarget", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$ambrosium(CallbackInfoReturnable<Block> info) {
		if (Extras.holdingAmbrosium()) {
			info.setReturnValue(Blocks.LIGHT);
		}
	}
}
