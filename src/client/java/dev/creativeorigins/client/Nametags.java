package dev.creativeorigins.client;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The server's nametags in the creative world: the rank badge and coloured name it lists you under, and for a few
 * seconds after someone speaks, the start of what they said above it.
 */
public final class Nametags {
	private static final Pattern SPOKEN = Pattern.compile("^[^A-Za-z0-9_:]*([A-Za-z0-9_]{3,16}): (.+)$");
	/** How long the server leaves a message up, and how much of it it shows. */
	private static final long SHOWN = 3_100;
	private static final int LENGTH = 16;
	private static final String BUBBLE = "\ua294";

	private record Line(String text, long at) {
	}

	private static final Map<String, Line> said = new HashMap<>();

	private Nametags() {
	}

	static void register() {
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!overlay) {
				heard(message.getString());
			}
		});
		ClientReceiveMessageEvents.CHAT.register((message, signed, sender, type, time) -> heard(message.getString()));
	}

	private static void heard(String line) {
		Matcher match = SPOKEN.matcher(line);
		if (match.matches() && info(match.group(1)) != null) {
			String text = match.group(2);
			said.put(match.group(1).toLowerCase(Locale.ROOT),
				new Line(text.length() > LENGTH ? text.substring(0, LENGTH) + "..." : text, System.currentTimeMillis()));
		}
	}

	/** The player as the real server lists them, even while the creative world is showing. */
	private static @Nullable PlayerInfo info(String name) {
		Minecraft mc = Minecraft.getInstance();
		ClientPacketListener connection = Pocket.isActive() ? Pocket.serverPlayer().connection : mc.getConnection();
		return connection == null ? null : connection.getPlayerInfoIgnoreCase(name);
	}

	/** Their name with its rank, or null to leave it plain. */
	public static @Nullable Component name(String player) {
		PlayerInfo info = info(player);
		return info == null ? null : info.getTabListDisplayName();
	}

	/** What they just said, or null. */
	public static @Nullable Component speech(String player) {
		Line line = said.get(player.toLowerCase(Locale.ROOT));
		if (line == null || System.currentTimeMillis() - line.at > SHOWN) {
			return null;
		}
		return Component.literal(BUBBLE + " ").withColor(0xFFFFFF).append(Component.literal(line.text).withColor(0xA7AEBA));
	}
}
