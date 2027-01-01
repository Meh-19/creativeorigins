package dev.creativeorigins.client;

import it.unimi.dsi.fastutil.objects.Object2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Lets someone visit without the host's content mods. The game refuses a visitor who lacks anything the host has
 * registered, so the host leaves out of that list whatever the visitor doesn't have. A visitor's game says what it
 * has by listening on one channel per mod; nothing is ever sent on them.
 */
public final class SharedContent {
	private static final Logger LOG = LoggerFactory.getLogger("creativeorigins");
	private static final String PREFIX = "has/";

	private record Has(CustomPacketPayload.Type<Has> type) implements CustomPacketPayload {
	}

	private SharedContent() {
	}

	static void register() {
		// Once every mod has registered its content.
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
			Set<String> mods = new TreeSet<>();
			for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
				registry.keySet().forEach(id -> mods.add(id.getNamespace()));
			}
			mods.remove(Identifier.DEFAULT_NAMESPACE);
			for (String mod : mods) {
				CustomPacketPayload.Type<Has> type = new CustomPacketPayload.Type<>(channel(mod));
				StreamCodec<FriendlyByteBuf, Has> codec = StreamCodec.unit(new Has(type));
				PayloadTypeRegistry.clientboundConfiguration().register(type, codec);
				ClientConfigurationNetworking.registerGlobalReceiver(type, (payload, context) -> { });
			}
		});
	}

	private static Identifier channel(String mod) {
		return Identifier.fromNamespaceAndPath("creativeorigins", PREFIX + mod);
	}

	/** The list of registered content to send this player: for your visitors, only what their game also has. */
	public static Map<Identifier, Object2IntMap<Identifier>> forPlayer(ServerConfigurationPacketListenerImpl player,
			Map<Identifier, Object2IntMap<Identifier>> all) {
		String name = player.getOwner().name();
		// Only for someone you said yes to, and only if their game says what it has.
		if (all == null || !Realm.expects(name) || !ServerConfigurationNetworking.canSend(player, channel("creativeorigins"))) {
			return all;
		}
		Set<String> left = new TreeSet<>();
		Map<Identifier, Object2IntMap<Identifier>> shared = new LinkedHashMap<>();
		all.forEach((registry, entries) -> {
			Object2IntMap<Identifier> kept = new Object2IntLinkedOpenHashMap<>();
			for (Object2IntMap.Entry<Identifier> entry : entries.object2IntEntrySet()) {
				String mod = entry.getKey().getNamespace();
				if (mod.equals(Identifier.DEFAULT_NAMESPACE) || ServerConfigurationNetworking.canSend(player, channel(mod))) {
					kept.put(entry.getKey(), entry.getIntValue());
				} else {
					left.add(mod);
				}
			}
			shared.put(registry, kept);
		});
		if (!left.isEmpty()) {
			String mods = String.join(", ", left);
			LOG.info("{} is visiting without: {}", name, mods);
			Minecraft client = Minecraft.getInstance();
			client.execute(() -> client.gui.hud.getChat().addClientSystemMessage(Component.literal("[CreativeOrigins] " + name
					+ " doesn't have " + mods + ". Don't place or hold anything from it while they're here, or they may be disconnected.")));
		}
		return shared;
	}
}
