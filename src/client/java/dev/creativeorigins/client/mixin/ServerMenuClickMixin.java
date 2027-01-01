package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Pocket;
import dev.creativeorigins.client.ServerAccess;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MultiPlayerGameMode.class)
public class ServerMenuClickMixin {
	@Inject(method = "handleContainerInput", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$click(int containerId, int slotNum, int buttonNum, ContainerInput input, Player player, CallbackInfo ci) {
		if (ServerAccess.forwardClick(this, containerId, () -> Pocket.serverGameMode()
			.handleContainerInput(containerId, slotNum, buttonNum, input, Pocket.serverPlayer()))) {
			ci.cancel();
		}
	}

	@Inject(method = "handleInventoryButtonClick", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$button(int containerId, int buttonId, CallbackInfo ci) {
		if (ServerAccess.forwardClick(this, containerId, () -> Pocket.serverGameMode().handleInventoryButtonClick(containerId, buttonId))) {
			ci.cancel();
		}
	}
}
