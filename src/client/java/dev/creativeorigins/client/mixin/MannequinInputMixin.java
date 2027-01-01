package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.MannequinInput;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Clicks on a mannequin go to the mannequin rather than to the barrier blocks behind it. */
@Mixin(Minecraft.class)
public class MannequinInputMixin {
	@Shadow private int rightClickDelay;

	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$use(CallbackInfo ci) {
		if (MannequinInput.use()) {
			this.rightClickDelay = 4;
			ci.cancel();
		}
	}

	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$attack(CallbackInfoReturnable<Boolean> cir) {
		if (MannequinInput.attack()) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$holdAttack(boolean down, CallbackInfo ci) {
		if (down && MannequinInput.aiming()) {
			ci.cancel();
		}
	}
}
