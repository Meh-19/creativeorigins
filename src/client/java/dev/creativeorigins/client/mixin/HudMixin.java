package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Pocket;
import java.util.Optional;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public class HudMixin {
	@Inject(method = "setOverlayMessage", at = @At("HEAD"))
	private void creativeorigins$holdOwnMessage(CallbackInfo ci) {
		Pocket.overlayShown();
	}

	@Shadow
	private Component overlayMessageString;

	/** In creative there is no hunger bar, so the server's ruby counter takes its place. */
	@Inject(method = "extractOverlayMessage", at = @At("HEAD"))
	private void creativeorigins$lowerRubies(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) {
		this.creativeorigins$lowered = Pocket.isActive() && this.creativeorigins$isRubyCounter()
			&& Minecraft.getInstance().gameMode != null && !Minecraft.getInstance().gameMode.canHurtPlayer();
		if (this.creativeorigins$lowered) {
			graphics.pose().pushMatrix();
			// With no locator bar above the hotbar there is room to sit lower still.
			var connection = Minecraft.getInstance().getConnection();
			boolean locator = connection != null && connection.getWaypointManager().hasWaypoints();
			graphics.pose().translate(0, locator ? 10 : 17);
		}
	}

	@Inject(method = "extractOverlayMessage", at = @At("RETURN"))
	private void creativeorigins$restorePose(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) {
		if (this.creativeorigins$lowered) {
			graphics.pose().popMatrix();
		}
	}

	@Unique
	private boolean creativeorigins$lowered;

	@Unique
	private boolean creativeorigins$isRubyCounter() {
		return this.overlayMessageString != null && this.overlayMessageString.visit(
			(style, text) -> String.valueOf(style.getFont()).contains("ruby_counter") ? Optional.of(true) : Optional.empty(),
			Style.EMPTY).isPresent();
	}

	/** Leaving the pocket world must not wipe the server's chat history. */
	@Inject(method = "onDisconnected", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$keepHud(CallbackInfo ci) {
		if (Pocket.keepHud()) {
			ci.cancel();
		}
	}
}
