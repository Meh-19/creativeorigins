package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Pocket;
import net.minecraft.client.resources.server.ServerPackManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Some mods, ResourcePackCached among them, take server packs off one by one when a world loads. Loading the pocket
 * world must not do that; the server is still connected and still wants its pack.
 */
@Mixin(ServerPackManager.class)
public class ServerPackManagerMixin {
	@Inject(method = {"popPack", "popAll"}, at = @At("HEAD"), cancellable = true)
	private void creativeorigins$keepPack(CallbackInfo ci) {
		if (Pocket.blocksPackRemoval()) {
			ci.cancel();
		}
	}
}
