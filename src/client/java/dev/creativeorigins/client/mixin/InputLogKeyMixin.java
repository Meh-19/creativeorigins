package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.InputLog;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only reads the key; the press itself is untouched. */
@Mixin(KeyboardHandler.class)
public class InputLogKeyMixin {
	@Inject(method = "keyPress", at = @At("HEAD"))
	private void creativeorigins$note(long window, int action, KeyEvent event, CallbackInfo ci) {
		InputLog.key(action, event);
	}
}
