package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Pocket;
import dev.creativeorigins.client.Realm;
import java.net.SocketAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** While your creative world is open to friends, only those you said yes to get in. */
@Mixin(PlayerList.class)
public class RealmLoginMixin {
	@Inject(method = "canPlayerLogin", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$onlyGuests(SocketAddress address, NameAndId player, CallbackInfoReturnable<Component> info) {
		if (Pocket.isActive()) {
			Component refusal = Realm.refusal(player.name());
			if (refusal != null) {
				info.setReturnValue(refusal);
			}
		}
	}
}
