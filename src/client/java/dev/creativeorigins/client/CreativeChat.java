package dev.creativeorigins.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.scores.PlayerTeam;

/**
 * Chat inside a creative realm while global chat is off, written as the server writes it (rank and all) with the pack's
 * shout picture in front, so it can't be taken for the server's chat.
 */
final class CreativeChat {
	private static final String SHOUT = "\ua47b";
	/** The badge on an advertisement, which is not how its writer's ordinary lines start. */
	private static final char AD = '\ua47c';
	/** The colour the server gives a name after each rank badge. */
	private static final Map<Character, Integer> RANKS = Map.of(
		'\ua461', 0xA7AEBA, // player
		'\ua407', 0xE9B308, // VIP
		'\ua406', 0x85CC16, // Pro
		'\ua405', 0x0EA6E9, // MVP
		'\ua404', 0xEB4899, // Elite
		'\ua40d', 0x5053FF, // Ultra
		'\ua40e', 0xF97216, // Mythic
		'\ua403', 0x13B8A7, // Creator
		'\ua465', 0x8B5CF6, // Mod
		'\ua45b', 0xEA323C); // Team

	private record Run(String text, Style style) {
	}

	/** How each player's last line on the server started, up to where what they said begins. */
	private static final Map<String, List<Run>> starts = new HashMap<>();

	private CreativeChat() {
	}

	/** Reads the formatting off a line the server sent, if it is a player talking. */
	static void learn(Component line) {
		var connection = Pocket.isActive() ? Pocket.serverPlayer().connection : Minecraft.getInstance().getConnection();
		String text = line.getString();
		int colon = text.indexOf(": ");
		if (connection == null || colon < 0 || text.contains(" -> ") || text.contains("whisper") || text.indexOf(AD) >= 0) {
			return;
		}
		String before = text.substring(0, colon);
		for (var info : connection.getOnlinePlayers()) {
			String name = info.getProfile().name();
			if (before.endsWith(name)) {
				starts.put(name, cut(line, colon + 2));
				return;
			}
		}
	}

	/** The first so many characters of a line, each piece with its style. */
	private static List<Run> cut(Component line, int length) {
		List<Run> runs = new ArrayList<>();
		int[] left = {length};
		line.visit((style, text) -> {
			int take = Math.min(left[0], text.length());
			if (take > 0) {
				runs.add(new Run(text.substring(0, take), style));
				left[0] -= take;
			}
			return Optional.empty();
		}, Style.EMPTY);
		return runs;
	}

	static Component line(String name, Component said) {
		MutableComponent line = Component.empty().append(Component.literal(SHOUT + " ").withColor(0xFFFFFF));
		List<Run> start = starts.get(name);
		if (start == null) {
			// Not heard on the server yet: their name as the server's player list writes it.
			var info = Pocket.serverPlayer().connection.getPlayerInfo(name);
			Component shown = info == null ? Component.literal(name)
				: info.getTabListDisplayName() != null ? info.getTabListDisplayName()
				: PlayerTeam.formatNameForTeam(info.getTeam(), Component.literal(name));
			start = new ArrayList<>(cut(shown, Integer.MAX_VALUE));
			start.add(new Run(": ", Style.EMPTY));
		}
		Integer rank = null;
		for (Run run : start) {
			for (int i = 0; i < run.text().length() && rank == null; i++) {
				rank = RANKS.get(run.text().charAt(i));
			}
		}
		for (Run run : start) {
			// The name takes its rank's colour, whatever the line it was read from gave it.
			Style style = rank != null && run.text().contains(name) ? run.style().withColor(rank) : run.style();
			line.append(Component.literal(run.text()).withStyle(style));
		}
		return line.append(said);
	}
}
