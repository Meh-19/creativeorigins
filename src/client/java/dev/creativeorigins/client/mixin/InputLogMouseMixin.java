package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.InputLog;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only reads the button; the click itself is untouched. */
@Mixin(MouseHandler.class)
public class InputLogMouseMixin {
	@Inject(method = "onButton", at = @At("HEAD"))
	private void creativeorigins$note(long window, MouseButtonInfo button, int action, CallbackInfo ci) {
		InputLog.mouse(button, action);
	}
}
