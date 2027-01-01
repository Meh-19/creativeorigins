package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Realm;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The server pings you for every private message, the mod's hidden ones too. Those pings are not played. */
@Mixin(ClientPacketListener.class)
public class PingMixin {
	@Inject(method = "handleSoundEvent", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$noGhostPing(ClientboundSoundPacket packet, CallbackInfo info) {
		if (Realm.isHiddenPing(packet.getSound().value().location(), packet.getPitch())) {
			info.cancel();
		}
	}
}
