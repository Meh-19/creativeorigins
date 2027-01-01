package dev.creativeorigins.client;

import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

/**
 * Origins Enhanced draws back swag only while it believes it's connected to Origin Realms, and it stops believing that
 * whenever any world closes, the creative one included, though the server is still there. Once it has been true of a
 * server connection it is kept true for as long as that connection is yours. Nothing here if it is not installed.
 */
public final class Enhanced {
	/** The server connection Origins Enhanced was last seen to be connected over. */
	private static @Nullable Object seen;

	private Enhanced() {
	}

	/** Each tick, and around every trip to a creative world. */
	public static void keep() {
		Object server = Pocket.isActive() ? Pocket.serverPlayer().connection : Minecraft.getInstance().getConnection();
		if (server == null) {
			return;
		}
		try {
			Class<?> type = Class.forName("com.originrealms.enhanced.core.networking.NetworkHandler");
			Object handler = type.getField("INSTANCE").get(null);
			if ((Boolean)type.getMethod("isHandshakeComplete").invoke(handler)) {
				seen = server;
			} else if (server == seen) {
				type.getMethod("setHandshakeComplete", boolean.class).invoke(handler, true);
				LoggerFactory.getLogger("creativeorigins").info("Reminded Origins Enhanced that it is still on the server");
			}
		} catch (ReflectiveOperationException e) {
			// Not installed, or a version that works differently.
		}
	}
}
