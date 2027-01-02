package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Pocket;
import dev.creativeorigins.client.Skins;
import net.minecraft.world.inventory.ItemCombinerMenuSlotDefinition;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeAccess;
import net.minecraft.world.item.crafting.RecipePropertySet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The smithing table also puts a skin token on a tool. */
@Mixin(SmithingMenu.class)
abstract class SmithingMenuMixin {
	@Inject(method = "createInputSlotDefinitions", at = @At("HEAD"), cancellable = true)
	private static void creativeorigins$skinSlots(RecipeAccess recipes, CallbackInfoReturnable<ItemCombinerMenuSlotDefinition> info) {
		RecipePropertySet template = recipes.propertySet(RecipePropertySet.SMITHING_TEMPLATE);
		RecipePropertySet base = recipes.propertySet(RecipePropertySet.SMITHING_BASE);
		RecipePropertySet addition = recipes.propertySet(RecipePropertySet.SMITHING_ADDITION);
		info.setReturnValue(new ItemCombinerMenuSlotDefinition.Builder()
			.withSlot(0, 8, 48, stack -> template.test(stack) || Pocket.isActive() && Skins.isToken(stack))
			.withSlot(1, 26, 48, stack -> base.test(stack) || Pocket.isActive() && Skins.isTool(stack))
			.withSlot(2, 44, 48, stack -> addition.test(stack) || Pocket.isActive() && Skins.isToken(stack))
			.withResultSlot(3, 98, 48)
			.build());
	}

	@Inject(method = "createResult", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$skin(CallbackInfo info) {
		if (!Pocket.isActive()) {
			return;
		}
		SmithingMenu menu = (SmithingMenu)(Object)this;
		ItemStack first = menu.getSlot(0).getItem();
		ItemStack tool = menu.getSlot(1).getItem();
		ItemStack last = menu.getSlot(2).getItem();
		ItemStack token = Skins.isToken(first) ? first : last;
		// One token and one tool; anything else is for the ordinary recipes.
		if (!Skins.isToken(token) || token != first && !first.isEmpty() || token != last && !last.isEmpty()) {
			return;
		}
		net.minecraft.world.entity.player.Player player = ((ItemCombinerMenuAccessor)this).creativeorigins$player();
		menu.getSlot(3).set(Skins.apply(tool, token, player.registryAccess()));
		info.cancel();
	}

	@Inject(method = "canMoveIntoInputSlots", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$shiftClick(ItemStack stack, CallbackInfoReturnable<Boolean> info) {
		if (Pocket.isActive() && Skins.isToken(stack)) {
			info.setReturnValue(true);
		}
	}
}
