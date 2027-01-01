package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Wardrobe;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A worn cosmetic cannot be taken out of its slot. */
@Mixin(Slot.class)
public abstract class WornSlotMixin {
	@Shadow
	public abstract ItemStack getItem();

	@Inject(method = "mayPickup", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$locked(Player player, CallbackInfoReturnable<Boolean> cir) {
		if (Wardrobe.isWorn(this.getItem())) {
			cir.setReturnValue(false);
		}
	}
}
