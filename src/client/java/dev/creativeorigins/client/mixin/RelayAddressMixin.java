package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Relay;
import io.netty.channel.ChannelHandlerContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Listens to what e4mc's relay tells it. Does nothing when e4mc is not installed. */
@Pseudo
@Mixin(targets = "link.e4mc.QuiclimeSession$2$1", remap = false)
public class RelayAddressMixin {
	@Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Ljava/lang/Object;)V", at = @At("HEAD"), remap = false, require = 0)
	private void creativeorigins$heard(ChannelHandlerContext context, Object message, CallbackInfo info) {
		Relay.heard(message);
	}
}
