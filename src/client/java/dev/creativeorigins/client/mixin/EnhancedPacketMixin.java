package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Pocket;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.slf4j.LoggerFactory;

/**
 * Origins Enhanced applies what the server tells it (back swags, nametags) to whichever world is showing. While that is
 * the creative one, run it against the server's world instead, or the server's entities never get it.
 */
@Pseudo
@Mixin(targets = "com.originrealms.enhanced.core.networking.NetworkHandler", remap = false)
public class EnhancedPacketMixin {
	@Inject(method = "handle", at = @At("HEAD"), cancellable = true, require = 0)
	private void creativeorigins$onServer(@Coerce Object packet, CallbackInfo ci) {
		if (!Pocket.isActive() || Pocket.isHandlingServer() || !Minecraft.getInstance().isSameThread()) {
			return;
		}
		ci.cancel();
		Pocket.withServerWorld(() -> {
			for (var method : this.getClass().getMethods()) {
				if (method.getName().equals("handle") && method.getParameterCount() == 1) {
					try {
						method.invoke(this, packet);
					} catch (ReflectiveOperationException e) {
						LoggerFactory.getLogger("creativeorigins").warn("Origins Enhanced could not take a server update", e);
					}
					return;
				}
			}
		});
	}
}
