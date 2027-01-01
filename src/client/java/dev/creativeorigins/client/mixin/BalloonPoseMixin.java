package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Balloons;
import net.minecraft.client.renderer.entity.ArmorStandRenderer;
import net.minecraft.client.renderer.entity.state.ArmorStandRenderState;
import net.minecraft.core.Rotations;
import net.minecraft.world.entity.decoration.ArmorStand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A balloon's pieces turn smoothly between ticks, where an armor stand's pose would jump. */
@Mixin(ArmorStandRenderer.class)
public class BalloonPoseMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/decoration/ArmorStand;Lnet/minecraft/client/renderer/entity/state/ArmorStandRenderState;F)V",
		at = @At("TAIL"))
	private void creativeorigins$smooth(ArmorStand stand, ArmorStandRenderState state, float partial, CallbackInfo ci) {
		Rotations pose = Balloons.pose(stand.getId(), partial);
		if (pose != null) {
			state.headPose = pose;
			state.leftArmPose = pose;
			state.rightArmPose = pose;
		}
	}
}
