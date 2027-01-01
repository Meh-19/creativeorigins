package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Pocket;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class MinecraftMixin {
	/** "Save and Quit" inside the pocket world returns to the server instead. */
	@Inject(method = "disconnectFromWorld", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$quitMeansReturn(Component message, CallbackInfo ci) {
		if (Pocket.isActive()) {
			Pocket.leave(null);
			ci.cancel();
		}
	}
}
