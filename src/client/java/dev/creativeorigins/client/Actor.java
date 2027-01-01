package dev.creativeorigins.client;

import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/** Who clicked, and on what: you at your own game, or a visitor whose click arrived over the network. */
record Actor(Player player, Level level, @Nullable HitResult hit, boolean local) {
	static Actor of(Minecraft mc) {
		return new Actor(mc.player, mc.level, mc.hitResult, true);
	}

	static Actor visitor(ServerPlayer player, @Nullable HitResult hit) {
		return new Actor(player, player.level(), hit, false);
	}

	/** Whether this server-side player is the one sitting at this computer. */
	static boolean isOwn(ServerPlayer player) {
		// By account name: you arrive in your own world before the game has its player object.
		return player.getGameProfile().name().equalsIgnoreCase(Minecraft.getInstance().getUser().getName());
	}

	/** Runs something as this player on the creative world's server. A visitor's click is already there. */
	void onServer(java.util.function.Consumer<ServerPlayer> action) {
		if (this.player instanceof ServerPlayer there) {
			action.accept(there);
			return;
		}
		var server = Minecraft.getInstance().getSingleplayerServer();
		if (server == null) {
			return;
		}
		var id = this.player.getUUID();
		server.execute(() -> {
			ServerPlayer there = server.getPlayerList().getPlayer(id);
			if (there != null) {
				action.accept(there);
			}
		});
	}
}
