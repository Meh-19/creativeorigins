package dev.creativeorigins.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

/** What the pocket world needs in order to keep using the server's menus. */
public final class ServerAccess {
	private ServerAccess() {
	}

	/** Whether the screen on display is a menu the server opened, such as /ah or /profile. */
	public static boolean isServerMenuOpen() {
		return Pocket.isActive() && Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?> screen
			&& screen.getMenu() == Pocket.serverPlayer().containerMenu;
	}

	/** Runs a click on a server menu against the server's player. True if it was one. */
	public static boolean forwardClick(Object gameMode, int containerId, Runnable click) {
		if (!isServerMenuOpen() || gameMode == Pocket.serverGameMode() || Pocket.serverPlayer().containerMenu.containerId != containerId) {
			return false;
		}
		Pocket.withServerWorld(click);
		return true;
	}

	/** Closing a server menu has to tell the server, not the pocket world. */
	public static boolean forwardClose(Object player) {
		if (!isServerMenuOpen() || player == Pocket.serverPlayer()) {
			return false;
		}
		Pocket.withServerWorld(() -> Pocket.serverPlayer().closeContainer());
		return true;
	}
}
