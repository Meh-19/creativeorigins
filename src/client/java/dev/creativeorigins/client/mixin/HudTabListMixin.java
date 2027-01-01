package dev.creativeorigins.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.creativeorigins.client.Pocket;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;

/** Tab shows the server's players. */
@Mixin(Hud.class)
public class HudTabListMixin {
	@WrapMethod(method = "extractTabList")
	private void creativeorigins$serverPlayers(GuiGraphicsExtractor graphics, DeltaTracker delta, Operation<Void> original) {
		if (Pocket.isActive()) {
			Pocket.withServerWorld(() -> original.call(graphics, delta));
		} else {
			original.call(graphics, delta);
		}
	}
}
