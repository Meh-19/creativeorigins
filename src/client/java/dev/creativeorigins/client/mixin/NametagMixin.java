package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Nametags;
import dev.creativeorigins.client.Pocket;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** In the creative world, names carry the server's ranks, with what was just said above them. */
@Mixin(AvatarRenderer.class)
public class NametagMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
	private void creativeorigins$rank(Avatar avatar, AvatarRenderState state, float partial, CallbackInfo ci) {
		if (state.nameTag == null || !Pocket.isActive() || !(avatar instanceof Player player)) {
			return;
		}
		String name = player.getGameProfile().name();
		Component ranked = Nametags.name(name);
		if (ranked != null) {
			state.nameTag = ranked;
		}
		Component speech = Nametags.speech(name);
		if (speech != null) {
			// The line under a name is drawn first, so the name moves there and the message takes its place above.
			state.scoreText = state.nameTag;
			state.nameTag = speech;
		}
	}
}
