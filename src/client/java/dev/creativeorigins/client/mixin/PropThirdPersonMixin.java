package dev.creativeorigins.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.creativeorigins.client.Wardrobe;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A prop shows in the offhand while nothing is held there. */
@Mixin(ArmedEntityRenderState.class)
public class PropThirdPersonMixin {
	@WrapOperation(method = "extractArmedEntityRenderState", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/LivingEntity;getItemHeldByArm(Lnet/minecraft/world/entity/HumanoidArm;)Lnet/minecraft/world/item/ItemStack;"))
	private static ItemStack creativeorigins$prop(LivingEntity entity, HumanoidArm arm, Operation<ItemStack> original) {
		ItemStack held = original.call(entity, arm);
		return entity instanceof Player && arm != entity.getMainArm() ? Wardrobe.offhand(entity, held) : held;
	}
}
