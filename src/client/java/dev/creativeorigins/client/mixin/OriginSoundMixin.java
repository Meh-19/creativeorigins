package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Pocket;
import java.util.Map;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The server's resource pack silences the vanilla wood sounds and ships them again under custom names, which the server
 * plays itself. The pocket world has no server to do that, so ask for the custom ones.
 */
@Mixin(SoundManager.class)
abstract class OriginSoundMixin {
	@Shadow
	@Final
	private Map<Identifier, WeighedSoundEvents> registry;

	@Inject(method = "getSoundEvent", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$packWood(Identifier location, CallbackInfoReturnable<WeighedSoundEvents> info) {
		String path = location.getPath();
		if (Pocket.isActive() && (path.startsWith("block.wood.") || path.startsWith("block.bamboo_wood."))) {
			WeighedSoundEvents own = this.registry.get(location.withPath("custom." + path));
			if (own != null) {
				info.setReturnValue(own);
			}
		}
	}
}
