package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Pocket;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.network.PacketProcessor$ListenerAndPacket")
public class ListenerAndPacketMixin {
	@Shadow @Final private PacketListener listener;
	@Shadow @Final private Packet<?> packet;

	@Inject(method = "handle", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$routeToParkedWorld(CallbackInfo ci) {
		if (Pocket.intercept(this.listener, this.packet)) {
			ci.cancel();
		}
	}
}
