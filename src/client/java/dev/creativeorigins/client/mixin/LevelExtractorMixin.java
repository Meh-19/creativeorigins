package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Pocket;
import net.minecraft.client.SectionUpdateTracker;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The renderer is shared, so a block changing on the parked server must not reach it: it would mark the wrong world,
 * and crashes while no world is shown.
 */
@Mixin(value = LevelExtractor.class, priority = 1500)
public class LevelExtractorMixin {
	@Shadow private @Nullable SectionUpdateTracker sectionUpdateTracker;

	@Inject(method = "setSectionDirty(IIIZ)V", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$ignoreParkedWorld(int x, int y, int z, boolean playerChanged, CallbackInfo ci) {
		if (this.sectionUpdateTracker == null || Pocket.isHandlingServer()) {
			ci.cancel();
		}
	}
}
