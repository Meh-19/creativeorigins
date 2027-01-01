package dev.creativeorigins.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.creativeorigins.client.Pocket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** A sign the server asked the player to type on, as some search boxes do, has to answer the server. */
@Mixin(AbstractSignEditScreen.class)
public class ServerSignMixin {
	@Shadow @Final protected SignBlockEntity sign;

	@WrapMethod(method = "tick")
	private void creativeorigins$tick(Operation<Void> original) {
		if (Pocket.isActive() && this.sign.getLevel() != Minecraft.getInstance().level) {
			Pocket.withServerWorld(() -> original.call());
		} else {
			original.call();
		}
	}

	@WrapMethod(method = "removed")
	private void creativeorigins$removed(Operation<Void> original) {
		if (Pocket.isActive() && this.sign.getLevel() != Minecraft.getInstance().level) {
			Pocket.withServerWorld(() -> original.call());
		} else {
			original.call();
		}
	}
}
