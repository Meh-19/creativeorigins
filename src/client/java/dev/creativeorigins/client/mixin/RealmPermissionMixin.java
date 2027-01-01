package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Pocket;
import dev.creativeorigins.client.Realm;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.players.NameAndId;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A visitor's commands come from their role in your realm and nothing else. */
@Mixin(IntegratedServer.class)
public class RealmPermissionMixin {
	@Inject(method = "getProfilePermissions", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$byRole(NameAndId player, CallbackInfoReturnable<LevelBasedPermissionSet> info) {
		if (Pocket.isActive()) {
			LevelBasedPermissionSet level = Realm.permissions(player.name());
			if (level != null) {
				info.setReturnValue(level);
			}
		}
	}
}
