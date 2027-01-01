package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Recorder;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only reads which button the player clicked; the click itself is untouched. */
@Mixin(MultiPlayerGameMode.class)
public class RecorderClickMixin {
	@Inject(method = "handleContainerInput", at = @At("HEAD"))
	private void creativeorigins$noteClick(int containerId, int slotNum, int buttonNum, ContainerInput input, Player player, CallbackInfo ci) {
		Recorder.onMenuClick(slotNum);
	}
}
