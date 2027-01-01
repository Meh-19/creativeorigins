package dev.creativeorigins.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.creativeorigins.client.Enhanced;
import dev.creativeorigins.client.Pocket;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/** Origins Enhanced's command keys (navigator, gestures, spawn) are meant for the server, wherever you are standing. */
@Pseudo
@Mixin(targets = "com.originrealms.enhanced.core.feature.KeyBindingFeature", remap = false)
public class EnhancedKeyMixin {
	@WrapMethod(method = "lambda$registerCommandMacro$0", require = 0, remap = false)
	private static void creativeorigins$toServer(String command, Minecraft mc, Operation<Void> original) {
		if (Pocket.isActive()) {
			Enhanced.keep();
			Pocket.withServerWorld(() -> original.call(command, mc));
		} else {
			original.call(command, mc);
		}
	}
}
