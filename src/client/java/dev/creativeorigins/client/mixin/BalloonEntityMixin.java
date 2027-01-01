package dev.creativeorigins.client.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A balloon's fish is only there to hold the lead: it pushes nothing and cannot be clicked. */
@Mixin(LivingEntity.class)
public class BalloonEntityMixin {
	@Inject(method = {"isPickable", "isPushable"}, at = @At("HEAD"), cancellable = true)
	private void creativeorigins$ghost(CallbackInfoReturnable<Boolean> cir) {
		if (((Entity)(Object)this).getId() <= -2_000_000) {
			cir.setReturnValue(false);
		}
	}
}
