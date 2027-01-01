package dev.creativeorigins.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.creativeorigins.client.Pocket;
import dev.creativeorigins.client.ServerAccess;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(AnvilScreen.class)
public class ServerAnvilMixin {
	@WrapMethod(method = "onNameChanged")
	private void creativeorigins$toServer(String name, Operation<Void> original) {
		if (ServerAccess.isServerMenuOpen()) {
			Pocket.withServerWorld(() -> original.call(name));
		} else {
			original.call(name);
		}
	}
}
