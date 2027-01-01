package dev.creativeorigins.client.mixin;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps e4mc's "Local game hosted on domain" line out of chat: the mod passes the address on by itself. */
@Pseudo
@Mixin(targets = "link.e4mc.Mirror", remap = false)
public class RelayMessageMixin {
	@Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;)V", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private static void creativeorigins$hideAddress(Component message, CallbackInfo info) {
		if (message.getContents() instanceof TranslatableContents words
				&& words.getKey().equals("text.e4mc_minecraft.domainAssigned")) {
			info.cancel();
		}
	}
}
