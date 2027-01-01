package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.ServerAccess;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
public class LocalPlayerMixin {
	@Inject(method = "closeContainer", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$close(CallbackInfo ci) {
		if (ServerAccess.forwardClose(this)) {
			ci.cancel();
		}
	}
}
