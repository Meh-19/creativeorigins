package dev.creativeorigins.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.creativeorigins.client.Pocket;
import dev.creativeorigins.client.ServerAccess;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(MerchantScreen.class)
public class ServerMerchantMixin {
	@WrapMethod(method = "postButtonClick")
	private void creativeorigins$toServer(Operation<Void> original) {
		if (ServerAccess.isServerMenuOpen()) {
			Pocket.withServerWorld(() -> original.call());
		} else {
			original.call();
		}
	}
}
