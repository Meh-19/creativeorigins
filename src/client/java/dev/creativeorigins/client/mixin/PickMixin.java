package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Picker;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class PickMixin {
	@Inject(method = "pickBlockOrEntity", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$pick(CallbackInfo ci) {
		if (Picker.pick((Minecraft)(Object)this)) {
			ci.cancel();
		}
	}
}
