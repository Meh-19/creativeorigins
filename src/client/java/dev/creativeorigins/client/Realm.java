package dev.creativeorigins.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import dev.creativeorigins.client.update.Update;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.level.GameType;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Your creative world as a small realm other players with this mod can visit. Requests and answers travel as hidden
 * private messages on the server you are both on; the visit itself is a direct connection to the host's game.
 */
public final class Realm {
	private static final Logger LOG = LoggerFactory.getLogger("creativeorigins");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	/** Marks a private message as meant for the other player's mod. */
	private static final String MARK = "~co1 ";
	private static final long TIMEOUT = 120_000;
	static final int GREEN = 0x85CC16;
	static final int ORANGE = 0xF49E0B;
	static final int RED = 0xDC2625;

	private static final Pattern INCOMING = Pattern.compile("^[^:]*?\\b([A-Za-z0-9_]{3,16})[^:A-Za-z0-9_]{0,12} -> You: " + MARK + "(.*)$");
	private static final Pattern VANILLA = Pattern.compile("^([A-Za-z0-9_]{3,16}) whispers to you: " + MARK + "(.*)$");
	private static final Pattern OUTGOING = Pattern.compile("^(You -> [^:]*|You whisper to [^:]*): " + MARK + ".*$");

	enum Role {
		VISITOR, RESIDENT, TRUSTED
	}

	static final class Data {
		Map<String, Role> members = new LinkedHashMap<>();
		List<String> banned = new ArrayList<>();
		/** The port your game listens on while hosting. */
		int port = 25577;
		/** The folder in creative_saves that is your realm just now. */
		String world = Saves.FIRST;
		/** Other players' realms you're a member of. */
		List<String> joined = new ArrayList<>();
		/** Realms pinned to the front of the list: "save:folder" or "player:name". */
		List<String> pinned = new ArrayList<>();
		/** Whether the server's chat reaches you in a creative world, and yours reaches it. */
		boolean globalChat = true;
	}

	private enum Ask {
		/** You asked to go to their realm. */
		GO,
		/** You asked them to come to yours. */
		COME,
		/** You invited them to be a member of yours. */
		INVITE
	}

	private record Request(String name, Ask ask, KeyPair keys, @Nullable String theirKey, long at) {
		boolean fresh() {
			return System.currentTimeMillis() - this.at < TIMEOUT;
		}
	}

	/** A visitor waiting for your world to be ready. */
	private record Guest(String name, String theirKey, KeyPair keys, long at) {
	}

	private static Data data = new Data();
	/** Requests you sent, and requests sent to you, by lower-case name. */
	private static final Map<String, Request> sent = new LinkedHashMap<>();
	private static final Map<String, Request> received = new LinkedHashMap<>();
	private static final List<Guest> waiting = new ArrayList<>();
	/** Who may connect right now. Read by the server thread. */
	private static final Set<String> admitted = java.util.concurrent.ConcurrentHashMap.newKeySet();
	/** Everyone let in since your world opened, and the keys to reach them again. */
	private static final Map<String, Guest> guests = new LinkedHashMap<>();
	/** Visitors to fetch once the realm you're switching to is up, and which realm. */
	private static final List<Guest> movers = new ArrayList<>();
	private static @Nullable String switchTo;
	private static long switchAt;
	private static @Nullable KeyPair visitKeys;
	/** When to stop waiting for the relay to give your world an address. */
	private static long addressDeadline;

	private Realm() {
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("creativeorigins").resolve("realm.json");
	}

	static void register() {
		try {
			if (Files.exists(file())) {
				Data read = GSON.fromJson(Files.readString(file(), StandardCharsets.UTF_8), Data.class);
				if (read != null) {
					data = read;
				}
			}
		} catch (IOException | RuntimeException e) {
			LOG.warn("Could not read realm.json", e);
		}
		Relay.relayOnly();
		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
			if (overlay) {
				return true;
			}
			if (signal(message.getString())) {
				return false;
			}
			// Read even from hidden lines, so creative chat knows how each player's name is written.
			if (!Pocket.isActive() || Pocket.isHandlingServer()) {
				CreativeChat.learn(message);
			}
			return !hidden(message.getString());
		});
		// Vanilla servers send private messages as player chat.
		ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) -> {
			if (signal(message.getString())) {
				return false;
			}
			if (globalChat() || !Pocket.isActive()) {
				return true;
			}
			if (Pocket.isHandlingServer()) {
				return false;
			}
			if (sender == null) {
				return true;
			}
			show(CreativeChat.line(sender.name(), signed == null ? message : signed.decoratedContent()));
			return false;
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> joined(handler.player, server));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> left(handler.player));
	}

	private static void save() {
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(data), StandardCharsets.UTF_8);
		} catch (IOException e) {
			LOG.warn("Could not save realm.json", e);
		}
	}

	private static String key(String name) {
		return name.toLowerCase(Locale.ROOT);
	}

	private static String me() {
		return Minecraft.getInstance().getUser().getName();
	}

	/** Your role in the realm you're visiting, as its host last said. */
	private static volatile Role visitingAs = Role.VISITOR;

	static void told(String role) {
		String host = Pocket.hostName();
		if (role.startsWith("CHAT ")) {
			// "CHAT off name" when somebody changes it, "CHAT off" to say how it stands as you arrive.
			String[] parts = role.split(" ");
			boolean on = parts[1].equals("on");
			boolean changed = parts.length > 2 || on != globalChat();
			visitingChat = on;
			if (changed) {
				warnChat(on, parts.length > 2 ? parts[2] : null);
			}
			return;
		}
		if (role.equals("MOVE")) {
			// The host is changing worlds: expect a fresh address from them.
			if (host != null && visitKeys != null) {
				sent.put(key(host), new Request(host, Ask.GO, visitKeys, null, System.currentTimeMillis()));
				say(ORANGE, host + " is moving to another realm; following...");
			}
			return;
		}
		if (host != null) {
			join(host, !role.equals("VISITOR"));
		}
		try {
			visitingAs = Role.valueOf(role);
		} catch (IllegalArgumentException e) {
			visitingAs = Role.VISITOR;
		}
	}

	static Role visitingAs() {
		return visitingAs;
	}

	// ---- your realms

	static String world() {
		// Whatever was chosen may have been taken out of the folder since.
		if (!Saves.exists(data.world) && !Saves.list().isEmpty()) {
			data.world = Saves.list().getFirst();
		}
		return data.world;
	}

	static void setWorld(String name) {
		data.world = name;
		save();
	}

	static List<String> joined() {
		return new ArrayList<>(data.joined);
	}

	static boolean pinned(String key) {
		return data.pinned.contains(key);
	}

	static void togglePin(String key) {
		if (!data.pinned.remove(key)) {
			data.pinned.add(key);
		}
		save();
	}

	private static void join(String host, boolean member) {
		boolean changed = data.joined.removeIf(host::equalsIgnoreCase);
		if (member) {
			data.joined.add(host);
		}
		if (member || changed) {
			save();
		}
	}

	/** Goes to one of your own realms, taking your visitors along. */
	static void goTo(String name) {
		Minecraft mc = Minecraft.getInstance();
		if (!Saves.exists(name)) {
			say(RED, "There's no realm called " + name + " in creative_saves");
			return;
		}
		boolean home = Pocket.isActive() && !Pocket.isVisiting();
		if (home && name.equals(Pocket.worldId())) {
			say(ORANGE, "You're already in " + name);
			return;
		}
		List<Guest> follow = home ? new ArrayList<>(guests.values()) : List.of();
		IntegratedServer server = mc.getSingleplayerServer();
		if (follow.isEmpty() || server == null) {
			Pocket.open(name);
			return;
		}
		// Their games have to hear that you're moving before the old world closes.
		List<String> here = present();
		server.execute(() -> server.getPlayerList().getPlayers().stream().filter(p -> !Actor.isOwn(p))
			.forEach(p -> Net.tell(p, "MOVE")));
		movers.clear();
		follow.stream().filter(g -> here.stream().anyMatch(g.name()::equalsIgnoreCase)).forEach(movers::add);
		switchTo = name;
		switchAt = System.currentTimeMillis() + 500;
		say(ORANGE, "Moving everyone to " + name + "...");
	}

	// ---- global chat

	private static long ranAt;

	/** While visiting, the realm's setting as its host last said; your own comes back when you leave. */
	private static volatile @Nullable Boolean visitingChat;

	static boolean globalChat() {
		Boolean shared = visitingChat;
		return shared != null && Pocket.isVisiting() ? shared : data.globalChat;
	}

	/** You ran a server command: let its answer through even with global chat off. */
	static void ran() {
		ranAt = System.currentTimeMillis();
	}

	static boolean isMessaging(String command) {
		return command.matches("(?i)(msg|w|tell|r|reply|dm|me|teammsg|tm|message|whisper|pm)( .*)?");
	}

	/** The setting belongs to the realm: whoever in it changes it, it changes for everyone there. */
	static void setGlobalChat(boolean on, String by) {
		if (Pocket.isVisiting()) {
			// The host decides and tells everyone, you included.
			Net.globalChat(on);
			return;
		}
		data.globalChat = on;
		save();
		warnChat(on, by);
		IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
		if (server != null && Pocket.isActive()) {
			String told = "CHAT " + (on ? "on " : "off ") + by;
			server.execute(() -> server.getPlayerList().getPlayers().stream().filter(p -> !Actor.isOwn(p))
				.forEach(p -> Net.tell(p, told)));
		}
	}

	private static void warnChat(boolean on, @Nullable String by) {
		String who = by == null ? "" : by.equalsIgnoreCase(me()) ? " (by you)" : " (by " + by + ")";
		say(ORANGE, on ? "Global chat is now ON" + who + ": you can see and talk to players on the server"
			: "Global chat is now OFF" + who + ": only the players in this creative realm see what you type, and the server's chat is hidden");
	}

	/** With global chat off, whether this line is somebody on the server talking. */
	private static boolean hidden(String line) {
		if (globalChat() || !Pocket.isActive() || !Pocket.isHandlingServer()) {
			return false;
		}
		if (line.contains(" -> You: ") || line.startsWith("You -> ") || line.contains(" whispers to you: ")) {
			return true;
		}
		int colon = line.indexOf(": ");
		if (colon < 0) {
			return false;
		}
		String before = line.substring(0, colon);
		var online = Pocket.serverPlayer().connection.getOnlinePlayers();
		boolean named = online.stream().anyMatch(info -> before.contains(info.getProfile().name()));
		// An answer to a command you just ran may well name a player.
		return named && System.currentTimeMillis() - ranAt > 1_500;
	}

	// ---- what the menu shows

	static Role role(String name) {
		return data.members.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase(name)).map(Map.Entry::getValue)
			.findFirst().orElse(Role.VISITOR);
	}

	static List<String> members() {
		return new ArrayList<>(data.members.keySet());
	}

	static List<String> banned() {
		return new ArrayList<>(data.banned);
	}

	static boolean isBanned(String name) {
		return data.banned.stream().anyMatch(name::equalsIgnoreCase);
	}

	/** Everyone in the world you're looking at, yourself included. */
	static List<String> present() {
		var connection = Minecraft.getInstance().player == null ? null : Minecraft.getInstance().player.connection;
		if (!Pocket.isActive() || connection == null) {
			return List.of();
		}
		return connection.getOnlinePlayers().stream().map(info -> info.getProfile().name()).toList();
	}

	// ---- commands

	/** Handles one of the realm's commands, typed or clicked. Takes it with its slash. */
	public static boolean command(String message) {
		String[] words = message.strip().split("\\s+");
		if (words.length < 2 || !words[0].startsWith("/")) {
			return false;
		}
		String root = words[0].substring(1).toLowerCase(Locale.ROOT);
		String second = words[1].toLowerCase(Locale.ROOT);
		boolean creative = second.equals("creative");
		String name = words.length > 2 ? words[2] : null;
		Minecraft mc = Minecraft.getInstance();
		switch (root) {
			case "tpa", "tpahere" -> {
				if (!creative) {
					return false;
				}
				if (name == null) {
					say(RED, "Use /" + root + " creative <player>");
				} else if (root.equals("tpa")) {
					ask(name, Ask.GO, "A");
				} else {
					ask(name, Ask.COME, "H");
				}
				return true;
			}
			case "tpaccept", "tpdeny" -> {
				// "/tpaccept creative name", or "/tpaccept name" when it is this mod's request that is waiting.
				String who = creative ? name : words[1];
				Request request = who == null ? latest() : received.get(key(who));
				if (!creative && (request == null || !request.fresh())) {
					return false;
				}
				answer(who, root.equals("tpaccept"));
				return true;
			}
			case "creative" -> {
				if (second.equals("realms")) {
					// "/creative realms" opens the list; with a name it goes straight there.
					String which = message.strip().split("\\s+", 3).length > 2 ? message.strip().split("\\s+", 3)[2] : null;
					if (which == null) {
						mc.schedule(() -> mc.gui.setScreen(new RealmsScreen()));
					} else {
						mc.schedule(() -> goTo(which));
					}
					return true;
				}
				if (second.equals("update")) {
					boolean later = words.length > 2 && words[2].equalsIgnoreCase("later");
					mc.schedule(() -> Update.start(later));
					return true;
				}
				if (!second.equals("realm")) {
					return false;
				}
				realm(words.length > 2 ? words[2].toLowerCase(Locale.ROOT) : "", words.length > 3 ? words[3] : null);
				return true;
			}
			case "op", "deop" -> {
				// Only while you're hosting, and only for someone in your realm; otherwise the command is left alone.
				if (!Pocket.isActive() || Pocket.isVisiting() || present().stream().noneMatch(words[1]::equalsIgnoreCase)) {
					return false;
				}
				setRole(words[1], root.equals("op") ? Role.TRUSTED : Role.RESIDENT);
				return true;
			}
			default -> {
				return false;
			}
		}
	}

	/** Says yes or no to a request: the named player's, or the latest one. */
	private static void answer(@Nullable String who, boolean yes) {
		Request request = who == null ? latest() : received.get(key(who));
		if (request == null || !request.fresh()) {
			say(RED, "There's no request to answer. Ask them to send it again.");
		} else if (yes) {
			accept(request);
		} else {
			received.remove(key(request.name()));
			send(request.name(), "D");
			say(ORANGE, "Declined " + request.name() + "'s request");
		}
	}

	private static void help() {
		say(GREEN, "Creative realms (you both need this mod and to be on the same server):");
		say(ORANGE, "/creative realm tp - go into your own realm");
		say(ORANGE, "/creative realm tpa <player> - ask to visit theirs");
		say(ORANGE, "/creative realm tpahere <player> - ask them to visit yours");
		say(ORANGE, "/creative realm tpaccept or tpdeny - answer a request (or click ACCEPT)");
		say(ORANGE, "/creative realms - your realms and friends' realms");
		say(ORANGE, "/creative realm invite, members, kick, ban, unban, reset, globalchat");
	}

	/** Takes you into your own realm first if you aren't in it, then carries on. */
	private static void atHome(Runnable then) {
		if (open()) {
			then.run();
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		mc.schedule(() -> {
			if (Pocket.isVisiting()) {
				Pocket.leave(null);
			}
			if (!Pocket.isActive()) {
				Pocket.enter();
			}
			if (open()) {
				then.run();
			}
		});
	}

	private static void realm(String what, @Nullable String name) {
		Minecraft mc = Minecraft.getInstance();
		switch (what) {
			case "tpa", "tpahere" -> {
				if (name == null) {
					say(RED, "Use /creative realm " + what + " <player>");
				} else if (what.equals("tpa")) {
					ask(name, Ask.GO, "V");
				} else {
					ask(name, Ask.COME, "H");
				}
			}
			case "tpaccept", "tpdeny" -> answer(name, what.equals("tpaccept"));
			case "", "help" -> help();
			case "tp" -> {
				if (name == null || name.equalsIgnoreCase(me())) {
					if (Pocket.isVisiting()) {
						mc.schedule(() -> {
							Pocket.leave(null);
							Pocket.enter();
						});
					} else if (Pocket.isActive()) {
						say(ORANGE, "You're already in your creative realm");
					} else {
						mc.schedule(Pocket::enter);
					}
				} else {
					ask(name, Ask.GO, "V");
				}
			}
			case "reset" -> {
				if (Pocket.isVisiting()) {
					say(RED, "Go back to your own realm first: /creative realm tp");
				} else if (!"confirm".equalsIgnoreCase(name)) {
					say(ORANGE, "This replaces all of " + world() + " with a new superflat (a backup is kept). Type /creative realm reset confirm");
				} else {
					mc.schedule(Pocket::reset);
				}
			}
			case "globalchat" -> {
				if (name == null || !name.equalsIgnoreCase("on") && !name.equalsIgnoreCase("off")) {
					say(RED, "Use /creative realm globalchat on or off");
				} else {
					setGlobalChat(name.equalsIgnoreCase("on"), me());
				}
			}
			case "members" -> mc.schedule(() -> mc.gui.setScreen(new RealmScreen()));
			case "invite", "kick", "ban", "unban" -> {
				if (name == null) {
					say(RED, "Use /creative realm " + what + " <player>");
				} else if (what.equals("invite")) {
					ask(name, Ask.INVITE, "I");
				} else if (what.equals("kick")) {
					kick(name);
				} else if (what.equals("ban")) {
					ban(name);
				} else {
					unban(name);
				}
			}
			default -> help();
		}
	}

	private static void ask(String name, Ask ask, String type) {
		if (Update.needed()) {
			remindUpdate();
			return;
		}
		if (name.equalsIgnoreCase(me()) || !name.matches("[A-Za-z0-9_]{3,16}")) {
			say(RED, "Name another player");
			return;
		}
		if (ask != Ask.GO) {
			if (!Relay.installed()) {
				say(RED, "Hosting needs the e4mc mod; visiting doesn't");
				return;
			}
			if (isBanned(name)) {
				say(RED, name + " is banned from your creative realm; unban them first");
				return;
			}
		}
		if (!onServer(name)) {
			offline(name, ask);
			return;
		}
		if (ask != Ask.GO && !open()) {
			// They are coming to yours, so you need to be in it.
			atHome(() -> ask(name, ask, type));
			return;
		}
		KeyPair keys = Link.keys();
		sent.put(key(name), new Request(name, ask, keys, null, System.currentTimeMillis()));
		send(name, type + " " + Link.publicKey(keys));
		say(GREEN, (ask == Ask.INVITE ? "Invitation sent to " : "Teleport request sent to ") + name + "! Waiting for them to accept.");
	}

	static void offline(String name, Ask ask) {
		say(RED, name + " is offline, you cannot " + (ask == Ask.INVITE ? "invite them!" : "visit their creative realm!"));
	}

	private static @Nullable Request latest() {
		Request last = null;
		for (Request request : received.values()) {
			if (last == null || request.at() > last.at()) {
				last = request;
			}
		}
		return last;
	}

	private static void accept(Request request) {
		if (Update.needed()) {
			remindUpdate();
			return;
		}
		if (request.ask() == Ask.GO && (!Relay.installed())) {
			say(RED, "Hosting needs the e4mc mod; visiting doesn't");
			return;
		}
		received.remove(key(request.name()));
		if (request.ask() == Ask.GO) {
			// They want to come to yours.
			atHome(() -> host(request.name(), request.theirKey(), Link.keys()));
		} else {
			// They want you in theirs: send your key, and they send back where they are.
			if (request.ask() == Ask.INVITE) {
				join(request.name(), true);
			}
			KeyPair keys = Link.keys();
			sent.put(key(request.name()), new Request(request.name(), Ask.GO, keys, null, System.currentTimeMillis()));
			send(request.name(), "K " + Link.publicKey(keys));
			say(GREEN, "Accepted " + request.name() + "'s " + (request.ask() == Ask.INVITE ? "invitation" : "request") + "!");
		}
	}

	// ---- the hidden messages

	private static volatile long quietUntil;

	/** Whether this sound is the server's private-message ping for one of the mod's own messages. */
	public static boolean isHiddenPing(net.minecraft.resources.Identifier sound, float pitch) {
		return System.currentTimeMillis() < quietUntil && sound.toString().equals("minecraft:entity.item.pickup") && Math.abs(pitch - 0.5F) < 0.05F;
	}

	/** True if this line of chat was meant for the mod, and so should not be shown. */
	private static boolean signal(String line) {
		if (!line.contains(MARK)) {
			return false;
		}
		// While you're in a creative world, only the server you came from can speak for other players.
		if (Pocket.isActive() && !Pocket.isHandlingServer()) {
			return false;
		}
		if (OUTGOING.matcher(line).matches()) {
			return true;
		}
		Matcher match = INCOMING.matcher(line);
		if (!match.matches()) {
			match = VANILLA.matcher(line);
			if (!match.matches()) {
				return false;
			}
		}
		// The ping for it comes right behind.
		quietUntil = System.currentTimeMillis() + 300;
		String name = match.group(1);
		String[] parts = match.group(2).strip().split(" ");
		Minecraft.getInstance().schedule(() -> {
			try {
				receive(name, parts);
			} catch (RuntimeException e) {
				LOG.warn("Ignored a malformed realm message from {}", name, e);
			}
		});
		return true;
	}

	private static void receive(String name, String[] parts) {
		String type = parts[0];
		switch (type) {
			case "A", "V", "H", "I" -> {
				if (isBanned(name)) {
					send(name, "B");
					return;
				}
				Ask ask = type.equals("H") ? Ask.COME : type.equals("I") ? Ask.INVITE : Ask.GO;
				Request request = new Request(name, ask, Link.keys(), parts[1], System.currentTimeMillis());
				// A member visiting while you're in your realm needs no one to let them in.
				if (type.equals("V") && open() && role(name) != Role.VISITOR) {
					accept(request);
					return;
				}
				received.put(key(name), request);
				MutableComponent line = text(ORANGE, switch (type) {
					case "A" -> name + " would like to teleport to your creative realm! ";
					case "V" -> name + " would like to visit your creative realm! ";
					case "H" -> name + " is requesting you teleport to their creative realm! ";
					default -> name + " has invited you to their creative realm! ";
				});
				line.append(Component.literal("[ACCEPT]").withStyle(style -> style.withColor(GREEN)
					.withClickEvent(new ClickEvent.RunCommand("/tpaccept creative " + name))
					.withHoverEvent(new HoverEvent.ShowText(Component.literal("/tpaccept creative " + name)))));
				line.append(Component.literal(" [DENY]").withStyle(style -> style.withColor(RED)
					.withClickEvent(new ClickEvent.RunCommand("/tpdeny creative " + name))
					.withHoverEvent(new HoverEvent.ShowText(Component.literal("/tpdeny creative " + name)))));
				show(line);
				if (ask == Ask.GO && !open()) {
					say(ORANGE, "Accepting takes you into your creative realm.");
				}
			}
			case "K" -> {
				Request request = sent.get(key(name));
				if (request == null || !request.fresh() || request.ask() == Ask.GO) {
					return;
				}
				sent.remove(key(name));
				if (request.ask() == Ask.INVITE) {
					if (role(name) == Role.VISITOR) {
						data.members.put(name, Role.RESIDENT);
						save();
					}
					say(GREEN, name + " has accepted your invitation!");
				} else {
					say(GREEN, name + " has accepted your teleport request!");
				}
				atHome(() -> host(name, parts[1], request.keys()));
			}
			case "C" -> {
				// Only ever in answer to something you asked for, so nobody can pull you anywhere.
				Request request = sent.get(key(name));
				if (request == null || !request.fresh() || request.ask() != Ask.GO) {
					return;
				}
				sent.remove(key(name));
				visitingAs = Role.VISITOR;
				visit(name, request.keys(), parts[1], parts[2]);
			}
			case "D" -> {
				if (sent.remove(key(name)) != null) {
					say(RED, name + " declined your request.");
				}
			}
			case "O" -> {
				if (sent.remove(key(name)) != null) {
					say(RED, name + "'s creative realm isn't online!");
				}
			}
			case "B" -> {
				join(name, false);
				if (sent.remove(key(name)) != null) {
					say(RED, "You're banned from " + name + "'s creative realm!");
				}
			}
			case "R" -> {
				join(name, false);
				if (name.equalsIgnoreCase(Pocket.hostName())) {
					Pocket.leave("you were removed from " + name + "'s creative realm.");
				}
			}
			default -> {
			}
		}
	}

	static boolean onServer(String name) {
		var player = Pocket.isActive() ? Pocket.serverPlayer() : Minecraft.getInstance().player;
		return player != null && player.connection.getOnlinePlayers().stream().anyMatch(i -> i.getProfile().name().equalsIgnoreCase(name));
	}

	/** Sends a command to the server you're really on, even from inside a creative world. */
	private static void toServer(String command) {
		if (Pocket.isActive()) {
			Pocket.withServerWorld(() -> Pocket.serverPlayer().connection.sendCommand(command));
		} else if (Minecraft.getInstance().player != null) {
			Minecraft.getInstance().player.connection.sendCommand(command);
		}
	}

	private static void send(String name, String body) {
		toServer("msg " + name + " " + MARK + body);
	}

	// ---- visiting

	private static void visit(String name, KeyPair keys, String theirKey, String sealed) {
		final String address;
		try {
			address = Link.open(keys, theirKey, sealed);
		} catch (java.security.GeneralSecurityException | IllegalArgumentException e) {
			say(RED, "Could not read " + name + "'s answer; try again");
			return;
		}
		// Only ever through the relay: anything else would show the host your IP address.
		if (!Relay.isRelayAddress(address) || !Relay.relayOnly()) {
			say(RED, "Didn't connect to " + name + ": that wasn't a relay connection");
			return;
		}
		say(GREEN, "Teleporting to " + name + "'s creative realm...");
		visitKeys = keys;
		Pocket.visit(name, address);
	}

	// ---- hosting

	/** Nobody is let in unless you are in your creative world yourself; nothing ever takes you there. */
	private static boolean open() {
		return Pocket.isActive() && !Pocket.isVisiting();
	}

	private static void host(String name, String theirKey, KeyPair keys) {
		if (Pocket.isVisiting()) {
			say(RED, "Leave this realm before letting people into yours");
			return;
		}
		if (!Relay.installed() || !Relay.relayOnly()) {
			say(RED, "Hosting needs the e4mc mod; visiting doesn't");
			return;
		}
		if (!Pocket.isActive()) {
			send(name, "O");
			say(ORANGE, name + " tried to join, but your creative realm is closed");
			return;
		}
		addressDeadline = System.currentTimeMillis() + 30_000;
		waiting.add(new Guest(name, theirKey, keys, System.currentTimeMillis()));
	}

	/** Each tick: once your world is up, open it and tell whoever is waiting where it is. */
	static void tick(Minecraft mc) {
		if (switchTo != null && System.currentTimeMillis() >= switchAt) {
			String name = switchTo;
			switchTo = null;
			List<Guest> follow = new ArrayList<>(movers);
			movers.clear();
			Pocket.open(name);
			if (Pocket.isActive() && !follow.isEmpty()) {
				addressDeadline = System.currentTimeMillis() + 30_000;
				waiting.addAll(follow);
			}
			return;
		}
		sent.values().removeIf(request -> {
			if (request.fresh()) {
				return false;
			}
			say(ORANGE, request.name() + " didn't answer. Check they have CreativeOrigins and are on this server, then try again.");
			return true;
		});
		if (waiting.isEmpty()) {
			return;
		}
		if (!Pocket.isActive() || Pocket.isVisiting()) {
			waiting.clear();
			return;
		}
		IntegratedServer server = mc.getSingleplayerServer();
		if (server == null || !server.isReady() || mc.player == null || mc.level == null) {
			return;
		}
		if (!server.isPublished()) {
			Relay.relayOnly();
			Relay.forget();
			addressDeadline = System.currentTimeMillis() + 30_000;
			if (!server.publishServer(MinecraftServer.MultiplayerScope.LAN, false, data.port)) {
				say(RED, "Couldn't open your realm on port " + data.port + ". Change \"port\" in config/creativeorigins/realm.json.");
				waiting.clear();
				return;
			}
		}
		String address = Relay.address();
		if (address == null) {
			if (System.currentTimeMillis() > addressDeadline) {
				say(RED, "The relay didn't give your realm an address; try again in a moment");
				waiting.clear();
				// Closing it makes the next try ask the relay afresh.
				server.execute(server::unpublishServer);
			}
			return;
		}
		for (Guest guest : waiting) {
			admitted.add(key(guest.name()));
			guests.put(key(guest.name()), guest);
			try {
				send(guest.name(), "C " + Link.publicKey(guest.keys()) + " " + Link.seal(guest.keys(), guest.theirKey(), address));
				say(GREEN, "Teleporting " + guest.name() + " to your creative realm!");
			} catch (java.security.GeneralSecurityException | IllegalArgumentException e) {
				say(RED, "Couldn't answer " + guest.name());
			}
		}
		waiting.clear();
	}

	/** The creative world has closed. */
	static void closed() {
		visitingChat = null;
		admitted.clear();
		waiting.clear();
		guests.clear();
		Relay.forget();
	}

	/** Why this player may not connect, or null to let them in. Runs on the server thread. */
	public static @Nullable Component refusal(String name) {
		if (name.equalsIgnoreCase(me())) {
			return null;
		}
		if (isBanned(name)) {
			return Component.literal("You're banned from this creative realm");
		}
		return admitted.contains(key(name)) ? null : Component.literal("Ask " + me() + " for a teleport first");
	}

	/** Whether this is someone you have just said yes to. */
	static boolean expects(String name) {
		return admitted.contains(key(name));
	}

	/** What a visitor may run, or null for yourself, which the game decides as usual. */
	public static net.minecraft.server.permissions.@Nullable LevelBasedPermissionSet permissions(String name) {
		if (name.equalsIgnoreCase(me())) {
			return null;
		}
		return role(name) == Role.TRUSTED ? net.minecraft.server.permissions.LevelBasedPermissionSet.GAMEMASTER
			: net.minecraft.server.permissions.LevelBasedPermissionSet.ALL;
	}

	private static void joined(ServerPlayer player, MinecraftServer server) {
		if (!Pocket.isActive() || Pocket.isVisiting() || Actor.isOwn(player)) {
			return;
		}
		String name = player.getGameProfile().name();
		server.execute(() -> {
			apply(player);
			server.getPlayerList().getPlayers().stream().filter(Actor::isOwn).findFirst()
				.ifPresent(owner -> player.teleportTo(owner.level(), owner.getX(), owner.getY(), owner.getZ(), Set.of(), owner.getYRot(), 0.0F, true));
		});
		Minecraft.getInstance().schedule(() -> say(ORANGE, name + " has joined your creative realm!"));
	}

	private static void left(ServerPlayer player) {
		if (Pocket.isActive() && !Pocket.isVisiting() && !Actor.isOwn(player)) {
			String name = player.getGameProfile().name();
			Minecraft.getInstance().schedule(() -> say(ORANGE, name + " has left your creative realm."));
		}
	}

	/** Gives a visitor the game mode and commands their role allows. Runs on the server thread. */
	private static void apply(ServerPlayer player) {
		var players = player.level().getServer().getPlayerList();
		NameAndId id = new NameAndId(player.getGameProfile());
		Role role = role(id.name());
		// Tells their game which commands they have now.
		players.sendPlayerPermissionLevel(player);
		Net.tell(player, role.name());
		Net.tell(player, "CHAT " + (data.globalChat ? "on" : "off"));
		player.setGameMode(role == Role.VISITOR ? GameType.ADVENTURE : GameType.CREATIVE);
	}

	/** Runs something on a visitor, if they're in your world now. */
	private static void onVisitor(String name, java.util.function.Consumer<ServerPlayer> action) {
		IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
		if (server == null || !Pocket.isActive() || Pocket.isVisiting()) {
			return;
		}
		server.execute(() -> server.getPlayerList().getPlayers().stream()
			.filter(p -> p.getGameProfile().name().equalsIgnoreCase(name) && !Actor.isOwn(p)).findFirst().ifPresent(action));
	}

	static void setRole(String name, Role role) {
		if (name.equalsIgnoreCase(me()) || isBanned(name)) {
			return;
		}
		data.members.keySet().removeIf(name::equalsIgnoreCase);
		if (role != Role.VISITOR) {
			data.members.put(name, role);
		}
		save();
		onVisitor(name, Realm::apply);
		say(GREEN, "Modified member's role!");
	}

	private static void remove(String name) {
		admitted.remove(key(name));
		data.members.keySet().removeIf(name::equalsIgnoreCase);
		received.remove(key(name));
		sent.remove(key(name));
		onVisitor(name, player -> player.connection.disconnect(Component.literal("You were removed from this creative realm")));
	}

	static void kick(String name) {
		if (name.equalsIgnoreCase(me())) {
			return;
		}
		boolean here = present().stream().anyMatch(name::equalsIgnoreCase);
		if (!here && data.members.keySet().stream().noneMatch(name::equalsIgnoreCase)) {
			say(RED, name + " isn't in your creative realm");
			return;
		}
		// Told even if they aren't in it, so your realm leaves their list; only while they're on the server to hear.
		if (here || onServer(name)) {
			send(name, "R");
		}
		remove(name);
		save();
		say(GREEN, name + " has been removed from your Realm!");
	}

	static void ban(String name) {
		if (name.equalsIgnoreCase(me()) || isBanned(name)) {
			return;
		}
		if (present().stream().anyMatch(name::equalsIgnoreCase) || onServer(name)) {
			send(name, "R");
		}
		remove(name);
		data.banned.add(name);
		save();
		say(GREEN, name + " has been banned from your Realm!");
	}

	static void unban(String name) {
		if (data.banned.removeIf(name::equalsIgnoreCase)) {
			save();
			say(GREEN, name + " has been unbanned from your Realm!");
		}
	}

	// ---- chat, in the server's own style

	/** The server's "!" badge, in the colour of the line that follows it. */
	private static MutableComponent text(int colour, String message) {
		String badge = colour == RED ? "\ua45c" : colour == ORANGE ? "\ua45f" : "\ua460";
		return Component.literal("\uf821" + badge + "\uf801").withStyle(style -> style.withColor(0xFFFFFF))
			.append(tinted(" " + message, colour));
	}

	/** The message in its colour, except the pack's badge pictures, which have colours of their own. */
	private static MutableComponent tinted(String message, int colour) {
		MutableComponent line = Component.empty();
		int start = 0;
		while (start < message.length()) {
			boolean picture = picture(message.charAt(start));
			int end = start + 1;
			while (end < message.length() && picture(message.charAt(end)) == picture) {
				end++;
			}
			int shade = picture ? 0xFFFFFF : colour;
			line.append(Component.literal(message.substring(start, end)).withStyle(style -> style.withColor(shade)));
			start = end;
		}
		return line;
	}

	private static boolean picture(char c) {
		return c >= '\ua000' && c <= '\uf8ff';
	}

	private static void show(Component line) {
		Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(line);
	}

	static void say(int colour, String message) {
		show(text(colour, message));
	}

	/** For the updater: a line in the mod's style. */
	public static void say(String message, boolean trouble) {
		say(trouble ? RED : ORANGE, message);
	}

	/** While out of date: says so, with the buttons that update. */
	public static void remindUpdate() {
		if (!Update.needed() || Minecraft.getInstance().player == null) {
			return;
		}
		MutableComponent line;
		if (Update.waitingForQuit()) {
			line = text(ORANGE, "The CreativeOrigins update installs when you close the game; you can join or host after that. ");
			line.append(button("[CLOSE NOW]", "/creative update", "Closes the game now. Press Play again afterwards."));
		} else {
			line = text(ORANGE, "CreativeOrigins needs updating before you can join or host other players: ");
			line.append(button("[UPDATE NOW]", "/creative update", "Downloads it and closes the game. Press Play again afterwards."));
			line.append(Component.literal(" "));
			line.append(button("[UPDATE LATER]", "/creative update later", "Downloads it now and installs it when you close the game yourself."));
		}
		show(line);
	}

	private static MutableComponent button(String label, String command, String hint) {
		return Component.literal(label).withStyle(style -> style.withColor(GREEN)
			.withClickEvent(new ClickEvent.RunCommand(command))
			.withHoverEvent(new HoverEvent.ShowText(Component.literal(hint))));
	}
}
