package dev.creativeorigins.client;

import java.util.Set;
import net.minecraft.client.Minecraft;

/**
 * Inside the pocket world a slash command goes to whichever side should run it: operator commands, and those added by
 * mods such as WorldEdit, run in your world; everything else goes to the server. "./name" always means the server.
 */
public final class PocketCommands {
	/** Vanilla commands that only make sense with other players around. */
	private static final Set<String> SERVER = Set.of("help", "list", "me", "msg", "random", "teammsg", "tell", "tm", "trigger", "w", "seed");

	private PocketCommands() {
	}

	/** Whether the pocket world runs this command. Takes it without its leading slash. */
	public static boolean isLocal(String command) {
		var player = Minecraft.getInstance().player;
		if (player == null) {
			return false;
		}
		int space = command.indexOf(' ');
		String root = space < 0 ? command : command.substring(0, space);
		return !SERVER.contains(root) && player.connection.getCommands().getRoot().getChild(root) != null;
	}

	/** Whether Tab completion for this half-typed input should come from the pocket world. */
	public static boolean completesLocally(String input) {
		if (input.startsWith("./")) {
			return false;
		}
		if (input.startsWith(".")) {
			return false;
		}
		if (!input.startsWith("/")) {
			return false;
		}
		String command = input.substring(1);
		if (command.indexOf(' ') >= 0) {
			return isLocal(command);
		}
		var player = Minecraft.getInstance().player;
		if (command.isEmpty() || player == null) {
			return false;
		}
		// While the name is still being typed: the server's list, unless only the pocket world has a match.
		boolean onServer = Pocket.serverPlayer().connection.getCommands().getRoot().getChildren().stream()
			.anyMatch(node -> node.getName().startsWith(command));
		return !onServer && player.connection.getCommands().getRoot().getChildren().stream()
			.anyMatch(node -> node.getName().startsWith(command));
	}
}
