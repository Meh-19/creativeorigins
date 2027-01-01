package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Pocket;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {
	@Inject(method = "handleChatInput", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$route(String message, boolean addToRecent, CallbackInfo ci) {
		if (Pocket.handleChat(((ChatScreen) (Object) this).normalizeChatMessage(message), addToRecent)) {
			ci.cancel();
		}
	}
}
