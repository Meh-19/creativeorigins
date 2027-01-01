package dev.creativeorigins.client;

import java.lang.reflect.Field;
import java.util.Locale;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The e4mc mod, which gives a hosted world a temporary web address and carries all of a visitor's traffic through its
 * own relay, so neither player learns the other's IP address. Only the host needs it.
 */
public final class Relay {
	private static final Logger LOG = LoggerFactory.getLogger("creativeorigins");
	/** Addresses the relay hands out. Nothing else is ever connected to. */
	private static final String SUFFIX = ".e4mc.link";

	private static volatile @Nullable String address;

	private Relay() {
	}

	static boolean installed() {
		return FabricLoader.getInstance().isModLoaded("e4mc");
	}

	static boolean isRelayAddress(String text) {
		return text.length() < 100 && text.toLowerCase(Locale.ROOT).matches("[a-z0-9-]+(\\.[a-z0-9-]+)*") && text.endsWith(SUFFIX);
	}

	/** A message from the relay. The one that matters gives the hosted world its address. */
	public static void heard(Object message) {
		if (!message.getClass().getName().endsWith("$DomainAssignmentCompleteMessageClientbound")) {
			return;
		}
		try {
			Field domain = message.getClass().getDeclaredField("domain");
			domain.setAccessible(true);
			address = (String) domain.get(message);
		} catch (ReflectiveOperationException | RuntimeException e) {
			LOG.warn("Could not read the relay address", e);
		}
	}

	static @Nullable String address() {
		return address;
	}

	static void forget() {
		address = null;
	}

	/**
	 * e4mc can also link two players directly ("Dialtone"), which would show each the other's IP address. Turns that
	 * off for this run of the game, without changing e4mc's settings file. False if it could not be done.
	 */
	static boolean relayOnly() {
		if (!installed()) {
			return true;
		}
		try {
			Class<?> config = Class.forName("link.e4mc.Config");
			Object settings = config.getField("INSTANCE").get(null);
			set(config.getField("dialtoneHostEnabled"), settings, false);
			set(config.getField("dialtonePlayerEnabled"), settings, false);
			// The address is worth keeping off a stream.
			set(config.getField("hideDomainInChat"), settings, true);
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			LOG.warn("Could not turn off e4mc's direct connections", e);
			return false;
		}
	}

	private static void set(Field field, Object settings, boolean value) throws ReflectiveOperationException {
		Object tracked = field.get(settings);
		Class<?> type = Class.forName("folk.sisby.kaleido.lib.quiltconfig.api.values.TrackedValue");
		type.getMethod("setValue", Object.class, boolean.class).invoke(tracked, value, false);
	}
}
