package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Pocket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * ResourcePackCached treats loading the pocket world as joining somewhere without a server pack. It saves that, and
 * the next time the server moves the player to another world it takes the pack off. Keep it asleep in the pocket world.
 */
@Pseudo
@Mixin(targets = "dev.furq.resourcepackcached.utils.CachingUtils", remap = false)
public class PackCacheModMixin {
	@Inject(method = {"configurationFinished", "popAllLivePacks", "sweepIncomingPacks", "snapshotOnReload"},
		at = @At("HEAD"), cancellable = true, require = 0, remap = false)
	private static void creativeorigins$ignorePocketWorld(CallbackInfo ci) {
		if (Pocket.isActive()) {
			ci.cancel();
		}
	}
}
