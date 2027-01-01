package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.Pocket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.Commands;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Clickable chat text, such as a teleport request's accept button, belongs to the server. */
@Mixin(Screen.class)
public class ScreenMixin {
	@Inject(method = "clickCommandAction", at = @At("HEAD"), cancellable = true)
	private static void creativeorigins$serverCommand(LocalPlayer player, String command, @Nullable Screen screenAfter, CallbackInfo ci) {
		if (dev.creativeorigins.client.Realm.command("/" + Commands.trimOptionalPrefix(command))) {
			Minecraft.getInstance().gui.setScreen(screenAfter);
			ci.cancel();
		} else if (Pocket.isActive() && player != Pocket.serverPlayer()) {
			Pocket.withServerWorld(() -> Pocket.serverPlayer().connection.sendUnattendedCommand(Commands.trimOptionalPrefix(command), screenAfter));
			ci.cancel();
		}
	}
}
