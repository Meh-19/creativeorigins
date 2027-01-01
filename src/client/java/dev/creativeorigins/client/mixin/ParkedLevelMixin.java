package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Pocket;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The server's world keeps receiving block changes while you are in the creative one. None of them may reach the
 * renderer. Stopping them here, in the world itself, also covers renderers such as Sodium that replace the methods
 * further down.
 */
@Mixin(ClientLevel.class)
public class ParkedLevelMixin {
	@Inject(method = {"sendBlockUpdated", "setBlocksDirty", "setSectionDirtyWithNeighbors", "setSectionRangeDirty"},
		at = @At("HEAD"), cancellable = true)
	private void creativeorigins$notWhileParked(CallbackInfo ci) {
		if (Pocket.isParkedLevel((ClientLevel)(Object)this)) {
			ci.cancel();
		}
	}
}
