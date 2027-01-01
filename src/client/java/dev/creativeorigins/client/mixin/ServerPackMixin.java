package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Pocket;
import net.minecraft.client.resources.server.DownloadedPackSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While the pocket world is open, only the server itself may remove its resource pack. */
@Mixin(DownloadedPackSource.class)
public class ServerPackMixin {
	@Inject(method = {"cleanupAfterDisconnect", "popAll"}, at = @At("HEAD"), cancellable = true)
	private void creativeorigins$keepPack(CallbackInfo ci) {
		if (Pocket.blocksPackRemoval()) {
			ci.cancel();
		}
	}
}
