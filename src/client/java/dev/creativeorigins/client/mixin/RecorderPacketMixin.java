package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Recorder;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class RecorderPacketMixin {
	@Inject(method = "handleSetEntityData", at = @At("TAIL"))
	private void creativeorigins$entityChanged(ClientboundSetEntityDataPacket packet, CallbackInfo ci) {
		Recorder.onEntityData(packet.id());
	}
}
