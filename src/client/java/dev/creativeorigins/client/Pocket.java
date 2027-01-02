package dev.creativeorigins.client;

import dev.creativeorigins.client.mixin.ClientPacketListenerAccessor;
import com.mojang.serialization.Dynamic;
import dev.creativeorigins.client.mixin.DisconnectedScreenAccessor;
import dev.creativeorigins.client.mixin.MinecraftAccessor;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.PacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.WorldStem;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.SharedConstants;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.worldupdate.UpgradeProgress;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Parks the server session (world, player, game mode) and runs a real singleplayer world in its place.
 * The server connection stays open; its packets are applied to the parked world.
 */
public final class Pocket {
	private static final Logger LOG = LoggerFactory.getLogger("creativeorigins");
	/** The folder in creative_saves that is open, or was last. */
	private static String worldId = Saves.FIRST;
	private static final double BORDER = 500.0;
	private static final int MAX_CHUNK_RADIUS = 34;

	private record Session(ClientLevel level, LocalPlayer player, MultiPlayerGameMode gameMode, ClientPacketListener connection) {
	}

	/** Volatile: the pocket world's server thread reads it too. */
	private static volatile @Nullable Session parked;
	/** Server packets held back from the moment we decide to leave until the server world is restored. */
	private static final Deque<Packet<?>> held = new ArrayDeque<>();
	private static @Nullable String leaveReason;
	private static boolean leaving;
	private static boolean borderSet;
	private static int serverDepth;

	private Pocket() {
	}

	/** The player whose realm you're visiting, or null when the creative world is your own. */
	private static @Nullable String hostName;
	private static boolean arrived;
	private static long visitStarted;

	public static boolean isVisiting() {
		return parked != null && hostName != null;
	}

	public static @Nullable String hostName() {
		return isVisiting() ? hostName : null;
	}

	public static boolean isActive() {
		return parked != null;
	}

	/** True for the server's world while the creative one is showing. */
	public static boolean isParkedLevel(ClientLevel level) {
		Session session = parked;
		return session != null && session.level() == level;
	}

	/** When the creative world last put a message above the hotbar. */
	private static long ownMessageAt;

	/** The server rewrites that line every second, for the ruby counter; let your own messages be read first. */
	public static void overlayShown() {
		if (parked != null && !isHandlingServer()) {
			ownMessageAt = System.currentTimeMillis();
		}
	}

	public static boolean keepHud() {
		return leaving;
	}

	public static void toggle() {
		if (parked == null) {
			enter();
		} else {
			leave(null);
		}
	}

	public static void enter() {
		Minecraft mc = Minecraft.getInstance();
		if (!park(mc)) {
			return;
		}
		try {
			openWorld(mc);
		} catch (Exception e) {
			LOG.error("Could not open the pocket world", e);
		}
		if (mc.getSingleplayerServer() == null) {
			restore(mc);
			tell("Could not open the pocket world. See the game log.");
		}
	}

	/** Goes to another player's creative world, through the relay address their game was given. */
	static void visit(String host, String address) {
		Minecraft mc = Minecraft.getInstance();
		if (parked != null) {
			// Already in a creative world: come back first, then go.
			leave(null);
		}
		if (!park(mc)) {
			return;
		}
		hostName = host;
		arrived = false;
		visitStarted = System.currentTimeMillis();
		ServerAddress to = ServerAddress.parseString(address);
		ConnectScreen.startConnecting(new TitleScreen(), mc, to,
			new ServerData(host + "'s creative realm", address, ServerData.Type.OTHER), false, null);
	}

	/** Puts the server's world aside. False if now is not a time to leave it. */
	private static boolean park(Minecraft mc) {
		if (parked != null || mc.level == null || mc.player == null || mc.gameMode == null) {
			return false;
		}
		if (mc.hasSingleplayerServer()) {
			tell("The pocket world only opens while you're on a server.");
			return false;
		}
		if (!mc.player.onGround() || !mc.player.isAlive()) {
			tell("Stand on the ground first, so the server doesn't see you floating.");
			return false;
		}

		if (mc.player.containerMenu != mc.player.inventoryMenu) {
			mc.player.closeContainer();
		}
		mc.gui.setScreen(null);

		parked = new Session(mc.level, mc.player, mc.gameMode, mc.player.connection);
		borderSet = false;
		hostName = null;
		Wardrobe.reset();
		Wardrobe.closed();
		Enhanced.keep();
		// The view distance stays as it was: asking for less makes the server drop the players further off, and they
		// come back without their nametags.
		// With no player, vanilla sees no server connection, so loading a world leaves it (and its resource pack) alone.
		mc.level = null;
		mc.player = null;
		mc.gameMode = null;
		return true;
	}

	/** What the game said when a visit ended, or nothing. A missing mod is named, as that is the usual cause. */
	private static String why(Minecraft mc, String host) {
		if (!(mc.gui.screen() instanceof DisconnectedScreen screen)) {
			return "";
		}
		String reason = ((DisconnectedScreenAccessor) screen).creativeorigins$details().reason().getString();
		LoggerFactory.getLogger("creativeorigins").warn("Visit to {} ended: {}", host, reason);
		int list = reason.indexOf("may be related:");
		if (reason.contains("registry entries") && list >= 0) {
			String mods = reason.substring(list + "may be related:".length()).strip().replaceAll("\\s*\n\\s*", ", ");
			return " " + host + " has mods you don't: " + mods + ". Install them too, or ask " + host + " to remove them.";
		}
		return " Reason: " + reason.replace('\n', ' ');
	}

	/** While visiting: notices the connection to the host failing or ending. */
	private static boolean visitOver(Minecraft mc) {
		var screen = mc.gui.screen();
		if (screen instanceof DisconnectedScreen || screen instanceof TitleScreen) {
			return true;
		}
		if (mc.level != null && mc.player != null) {
			arrived = true;
			return !mc.player.connection.getConnection().isConnected();
		}
		return arrived ? mc.level == null : System.currentTimeMillis() - visitStarted > 40_000;
	}

	private static void openWorld(Minecraft mc) throws Exception {
		Saves.prepare();
		worldId = Realm.world();
		if (Saves.hasWorld(worldId)) {
			openSavedWorld(mc);
			return;
		}
		// None there yet: a fresh superflat, made straight into the folder.
		LevelSettings settings = new LevelSettings(
			worldId,
			GameType.CREATIVE,
			new LevelSettings.DifficultySettings(Difficulty.NORMAL, false, false),
			true,
			WorldDataConfiguration.DEFAULT
		);
		var usual = mc.getLevelSource();
		((MinecraftAccessor) mc).creativeorigins$setLevelSource(Saves.source());
		try {
			mc.createWorldOpenFlows().createFreshLevel(
				worldId,
				settings,
				new WorldOptions(WorldOptions.randomSeed(), false, false),
				registries -> registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
				null
			);
		} finally {
			((MinecraftAccessor) mc).creativeorigins$setLevelSource(usual);
		}
		Saves.markMade(worldId);
	}

	/**
	 * Loads the saved world on this thread. WorldOpenFlows.openWorld() finishes on a later tick,
	 * which would leave the game with no world and no way to tell whether one is still coming.
	 * A world from an older version is backed up first, then brought up to date.
	 */
	private static void openSavedWorld(Minecraft mc) throws Exception {
		LevelStorageSource.LevelStorageAccess access = Saves.source().validateAndCreateAccess(worldId);
		try {
			Dynamic<?> saved = access.getUnfixedDataTag(false);
			int version = NbtUtils.getDataVersion(saved);
			if (version > SharedConstants.getCurrentVersion().dataVersion().version()) {
				throw new IllegalStateException(worldId + " was saved by a newer version of Minecraft");
			}
			if (version < SharedConstants.getCurrentVersion().dataVersion().version()) {
				access.makeWorldBackup();
				if (DataFixers.getFileFixer().requiresFileFixing(version)) {
					saved = DataFixers.getFileFixer().fix(access, saved, new UpgradeProgress());
					version = NbtUtils.getDataVersion(saved);
				}
			}
			Dynamic<?> current = DataFixTypes.LEVEL.updateToCurrentVersion(DataFixers.getDataFixer(), saved, version);
			PackRepository packs = ServerPacksSource.createPackRepository(access);
			WorldStem stem = mc.createWorldOpenFlows().loadWorldStem(access, current, false, packs);
			mc.doWorldLoad(access, packs, stem, Optional.empty(), false);
		} catch (Exception e) {
			access.safeClose();
			throw e;
		}
	}

	/** Opens another of your realms, from wherever you are. */
	static void open(String name) {
		Minecraft mc = Minecraft.getInstance();
		if (parked != null) {
			leave(null);
		}
		Realm.setWorld(name);
		enter();
	}

	static String worldId() {
		return worldId;
	}

	/** Closes the pocket world and puts the server world back. */
	public static void leave(@Nullable String reason) {
		Minecraft mc = Minecraft.getInstance();
		if (parked == null || leaving) {
			return;
		}
		if (ServerAccess.isServerMenuOpen()) {
			withServerWorld(() -> parked.player().closeContainer());
		}
		SharedInventory.leaving();
		leaving = true;
		try {
			// keepResourcePacks: the server's pack has to survive the trip.
			mc.disconnect(new GenericMessageScreen(Component.literal("Returning to the server...")), true);
			restore(mc);
			Realm.closed();
			Wardrobe.closed();
			Enhanced.keep();
		} finally {
			leaving = false;
		}
		if (reason != null) {
			tell("Back on the server: " + reason);
		}
		replayHeld();
	}

	private static void restore(Minecraft mc) {
		Session session = parked;
		parked = null;
		leaveReason = null;
		mc.level = session.level();
		mc.player = session.player();
		mc.gameMode = session.gameMode();
		((MinecraftAccessor) mc).creativeorigins$updateLevelInEngines(session.level());
		// Loading a world can point the pack replies at nowhere; the server still wants them.
		mc.getDownloadedPackSource().configureForServerControl(session.connection().getConnection(),
			net.minecraft.client.resources.server.ServerPackManager.PackPromptStatus.ALLOWED);
		mc.setCameraEntity(session.player());
		reannounceChunks(session);
		mc.options.setServerRenderDistance(((ClientPacketListenerAccessor) session.connection()).creativeorigins$serverChunkRadius());
		sendViewDistance(mc.options.renderDistance().get());
		mc.gui.setScreen(null);
	}

	/**
	 * Switching levels makes the renderer forget which chunks exist, and it only hears about chunks as they arrive.
	 * The server's chunks are still in memory, so report each of them again.
	 */
	private static void reannounceChunks(Session session) {
		ClientChunkCache chunks = session.level().getChunkSource();
		ChunkPos center = session.player().chunkPosition();
		for (int x = center.x() - MAX_CHUNK_RADIUS; x <= center.x() + MAX_CHUNK_RADIUS; x++) {
			for (int z = center.z() - MAX_CHUNK_RADIUS; z <= center.z() + MAX_CHUNK_RADIUS; z++) {
				LevelChunk chunk = chunks.getChunk(x, z, ChunkStatus.FULL, false);
				if (chunk == null) {
					continue;
				}
				chunks.addedLoadedChunks().add(chunk.getPos().pack());
				LevelChunkSection[] sections = chunk.getSections();
				for (int i = 0; i < sections.length; i++) {
					chunks.onSectionEmptinessChanged(x, chunk.getSectionYFromSectionIndex(i), z, sections[i].hasOnlyAir());
				}
			}
		}
	}

	private static void replayHeld() {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		while (!held.isEmpty() && connection != null) {
			@SuppressWarnings("unchecked")
			Packet<ClientGamePacketListener> packet = (Packet<ClientGamePacketListener>) held.poll();
			if (connection.shouldHandleMessage(packet)) {
				packet.handle(connection);
			}
		}
		held.clear();
	}

	public static void tick() {
		Minecraft mc = Minecraft.getInstance();
		if (parked == null) {
			return;
		}
		var network = parked.connection().getConnection();
		if (!network.isConnected()) {
			leave("the server connection closed.");
			network.handleDisconnection();
			return;
		}
		if (leaveReason != null) {
			leave(leaveReason);
			return;
		}
		if (isVisiting() && visitOver(mc)) {
			String host = hostName;
			leave((arrived ? "you left " : "you couldn't join ") + host + "'s creative realm." + why(mc, host));
			return;
		}
		withServerWorld(() -> {
			network.tick();
			network.send(ServerboundClientTickEndPacket.INSTANCE);
		});
		if (!borderSet && mc.getSingleplayerServer() != null && mc.player != null) {
			borderSet = true;
			setBorder(mc.getSingleplayerServer(), Saves.made(worldId), mc.player.getUUID());
		}
	}

	private static void setBorder(MinecraftServer server, boolean superflat, java.util.UUID owner) {
		server.execute(() -> {
			// A dropped-in world may remember another game mode for you.
			var you = server.getPlayerList().getPlayer(owner);
			if (you != null) {
				you.setGameMode(GameType.CREATIVE);
			}
			for (ServerLevel level : server.getAllLevels()) {
				// The border belongs to the superflat; a dropped-in map keeps its own.
				if (superflat) {
					level.getWorldBorder().setCenter(0.0, 0.0);
					level.getWorldBorder().setSize(BORDER);
				}
				// Nothing spawns by itself; eggs, /summon and spawners still work.
				for (var rule : java.util.List.of(GameRules.SPAWN_MOBS, GameRules.SPAWN_PHANTOMS, GameRules.SPAWN_PATROLS,
					GameRules.SPAWN_WANDERING_TRADERS, GameRules.SPAWN_WARDENS)) {
					level.getGameRules().set(rule, false, server);
				}
			}
		});
	}

	/** Returns true when the mod has dealt with the packet and vanilla must not. */
	public static boolean intercept(PacketListener listener, Packet<?> packet) {
		Session session = parked;
		if (session == null || listener != session.connection()) {
			return false;
		}
		if (leaveReason != null) {
			held.add(packet);
			return true;
		}
		String reason = reasonToLeave(session, packet);
		if (reason != null) {
			leaveReason = reason;
			held.add(packet);
			return true;
		}
		if (session.connection().shouldHandleMessage(packet)) {
			withServerWorld(() -> apply(session, packet));
		}
		return true;
	}

	@SuppressWarnings("unchecked")
	private static void apply(Session session, Packet<?> packet) {
		if (packet instanceof ClientboundBundlePacket bundle) {
			for (var sub : bundle.subPackets()) {
				apply(session, sub);
			}
		} else if (isForYou(session, packet)) {
			hear(packet);
		} else if (!isPresentationOnly(packet)) {
			if (packet instanceof ClientboundSetActionBarTextPacket && System.currentTimeMillis() - ownMessageAt < 2000) {
				return;
			}
			((Packet<PacketListener>) packet).handle(session.connection());
		}
	}

	private static @Nullable String reasonToLeave(Session session, Packet<?> packet) {
		if (packet instanceof ClientboundBundlePacket bundle) {
			for (var sub : bundle.subPackets()) {
				String reason = reasonToLeave(session, sub);
				if (reason != null) {
					return reason;
				}
			}
			return null;
		}
		if (packet instanceof ClientboundRespawnPacket) {
			return "you changed worlds or respawned.";
		}
		if (packet instanceof ClientboundStartConfigurationPacket) {
			return "you're being moved to another server.";
		}
		if (packet instanceof ClientboundPlayerCombatKillPacket) {
			return "you died.";
		}
		// Not SetHealth: the synced entity data lowers the player's health before that packet arrives.
		if (packet instanceof ClientboundDamageEventPacket damage && damage.entityId() == session.player().getId()) {
			return "you took damage.";
		}
		if (packet instanceof ClientboundResourcePackPushPacket) {
			return "the server sent a resource pack.";
		}
		if (packet instanceof ClientboundTransferPacket || packet instanceof ClientboundDisconnectPacket) {
			return "the server is disconnecting you.";
		}
		return null;
	}

	/**
	 * A sound the server plays to you and about you, such as the ping of a private message: sent for your own player or
	 * right where you stand, and not the noise of blocks or creatures around you.
	 */
	private static boolean isForYou(Session session, Packet<?> packet) {
		var you = session.player();
		if (packet instanceof ClientboundSoundEntityPacket sound) {
			return sound.getId() == you.getId() && personal(sound.getSource());
		}
		return packet instanceof ClientboundSoundPacket sound && personal(sound.getSource())
			&& you.position().distanceToSqr(sound.getX(), sound.getY(), sound.getZ()) < 1.0;
	}

	private static boolean personal(net.minecraft.sounds.SoundSource source) {
		return switch (source) {
			case BLOCKS, HOSTILE, NEUTRAL, WEATHER, AMBIENT, RECORDS, MUSIC -> false;
			default -> true;
		};
	}

	/** Played in your ears, since the place it was aimed at is in the other world. */
	private static void hear(Packet<?> packet) {
		var sounds = Minecraft.getInstance().getSoundManager();
		if (packet instanceof ClientboundSoundEntityPacket sound) {
			sounds.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(sound.getSound().value(), sound.getPitch(), sound.getVolume()));
		} else if (packet instanceof ClientboundSoundPacket sound) {
			sounds.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(sound.getSound().value(), sound.getPitch(), sound.getVolume()));
		}
	}

	/** Effects and overlays that would otherwise show up inside the pocket world. */
	private static boolean isPresentationOnly(Packet<?> packet) {
		return packet instanceof ClientboundSoundPacket
			|| packet instanceof ClientboundSoundEntityPacket
			|| packet instanceof ClientboundStopSoundPacket
			|| packet instanceof ClientboundLevelParticlesPacket
			|| packet instanceof ClientboundLevelEventPacket
			|| packet instanceof ClientboundExplodePacket
			|| packet instanceof ClientboundSetTitleTextPacket
			|| packet instanceof ClientboundSetSubtitleTextPacket
			|| packet instanceof ClientboundMountScreenOpenPacket
			|| packet instanceof ClientboundBlockDestructionPacket;
	}

	public static LocalPlayer serverPlayer() {
		return parked.player();
	}

	public static MultiPlayerGameMode serverGameMode() {
		return parked.gameMode();
	}

	/** True while server code is running against the parked world. */
	public static boolean isHandlingServer() {
		return serverDepth > 0 && Minecraft.getInstance().isSameThread();
	}

	public static boolean blocksPackRemoval() {
		if (parked == null || isHandlingServer()) {
			return false;
		}
		LOG.info("Kept the server resource pack; something tried to remove it from here", new Throwable("caller"));
		return true;
	}

	/** Runs vanilla server-connection code with the server's world and player in place. */
	public static void withServerWorld(Runnable action) {
		Minecraft mc = Minecraft.getInstance();
		Session session = parked;
		ClientLevel level = mc.level;
		LocalPlayer player = mc.player;
		MultiPlayerGameMode gameMode = mc.gameMode;
		mc.level = session.level();
		mc.player = session.player();
		mc.gameMode = session.gameMode();
		try {
			serverDepth++;
			action.run();
		} finally {
			serverDepth--;
			mc.level = level;
			mc.player = player;
			mc.gameMode = gameMode;
		}
	}

	/** "/x" and plain text go to the server; ".x" runs a command in the pocket world. */
	/** Lets Tab offer the mod's own commands beside the server's. */
	public static void addRealmCommand() {
		var connection = Minecraft.getInstance().getConnection();
		if (connection == null) {
			return;
		}
		addCommands(connection.getCommands().getRoot());
		if (parked != null) {
			addCommands(parked.connection().getCommands().getRoot());
		}
	}

	private static <S> void addCommands(com.mojang.brigadier.tree.CommandNode<S> root) {
		addCreative(root.getChild("tpa"), false);
		addCreative(root.getChild("tpahere"), false);
		addCreative(root.getChild("tpaccept"), true);
		addCreative(root.getChild("tpdeny"), true);
		if (root.getChild("creative") == null) {
			com.mojang.brigadier.tree.LiteralCommandNode<S> creative = Pocket.<S>literal("creative").build();
			var realm = Pocket.<S>literal("realm");
			for (String action : new String[] {"tp", "tpa", "tpahere", "tpaccept", "tpdeny", "help", "invite", "members", "kick", "ban", "unban", "reset", "globalchat"}) {
				var node = Pocket.<S>literal(action).executes(context -> 0);
				if (action.equals("reset")) {
					node.then(Pocket.<S>literal("confirm").executes(context -> 0));
				} else if (action.equals("globalchat")) {
					node.then(Pocket.<S>literal("on").executes(context -> 0));
					node.then(Pocket.<S>literal("off").executes(context -> 0));
				} else if (!action.equals("members") && !action.equals("help")) {
					node.then(Pocket.<S>argument("player", Pocket::playerNames));
				}
				realm.then(node);
			}
			creative.addChild(realm.build());
			creative.addChild(Pocket.<S>literal("realms").executes(context -> 0).build());
			creative.addChild(Pocket.<S>literal("update").executes(context -> 0).build());
			root.addChild(creative);
		}
		if (parked != null) {
			var cosmetics = root.getChild("cosmetics");
			if (cosmetics == null) {
				cosmetics = Pocket.<S>literal("cosmetics").executes(context -> 0).build();
				root.addChild(cosmetics);
			}
			if (cosmetics.getChild("equip") == null) {
				var equip = Pocket.<S>literal("equip").executes(context -> 0).then(
					com.mojang.brigadier.builder.RequiredArgumentBuilder.<S, String>argument("cosmetic",
						com.mojang.brigadier.arguments.StringArgumentType.greedyString())
						.suggests((context, builder) -> suggest(CosmeticCommands.ids(), builder)).executes(context -> 0));
				cosmetics.addChild(equip.build());
				for (String action : new String[] {"clear", "paint"}) {
					var node = Pocket.<S>literal(action).executes(context -> 0);
					for (String slot : CosmeticCommands.SLOTS) {
						node.then(Pocket.<S>literal(slot).executes(context -> 0));
					}
					cosmetics.addChild(node.build());
				}
				cosmetics.addChild(Pocket.<S>literal("lead").executes(context -> 0).build());
			}
		}
	}

	private static <S> void addCreative(com.mojang.brigadier.tree.@Nullable CommandNode<S> root, boolean optionalName) {
		if (root == null || root.getChild("creative") != null) {
			return;
		}
		var creative = Pocket.<S>literal("creative").then(Pocket.<S>argument("player", Pocket::playerNames));
		if (optionalName) {
			creative.executes(context -> 0);
		}
		root.addChild(creative.build());
	}

	private static <S> com.mojang.brigadier.builder.LiteralArgumentBuilder<S> literal(String name) {
		return com.mojang.brigadier.builder.LiteralArgumentBuilder.<S>literal(name);
	}

	private static <S> com.mojang.brigadier.builder.RequiredArgumentBuilder<S, String> argument(String name,
			java.util.function.Supplier<java.util.Collection<String>> offers) {
		return com.mojang.brigadier.builder.RequiredArgumentBuilder.<S, String>argument(name,
			com.mojang.brigadier.arguments.StringArgumentType.word())
			.suggests((context, builder) -> suggest(offers.get(), builder)).executes(context -> 0);
	}

	/** Who is on the server with you. */
	private static java.util.Collection<String> playerNames() {
		ClientPacketListener connection = parked != null ? parked.connection() : Minecraft.getInstance().getConnection();
		if (connection == null) {
			return java.util.List.of();
		}
		String me = Minecraft.getInstance().getUser().getName();
		return connection.getOnlinePlayers().stream().map(info -> info.getProfile().name())
			.filter(name -> name.matches("[A-Za-z0-9_]{3,16}") && !name.equalsIgnoreCase(me)).sorted().toList();
	}

	private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggest(
			java.util.Collection<String> offers, com.mojang.brigadier.suggestion.SuggestionsBuilder builder) {
		String typed = builder.getRemainingLowerCase();
		offers.stream().filter(offer -> {
			String lower = offer.toLowerCase(java.util.Locale.ROOT);
			return lower.startsWith(typed) || lower.substring(lower.indexOf(':') + 1).startsWith(typed);
		}).forEach(builder::suggest);
		return builder.buildFuture();
	}

	/** Backs the creative world up, deletes it and opens a fresh flat one. */
	static void reset() {
		Minecraft mc = Minecraft.getInstance();
		if (parked != null) {
			leave(null);
		}
		try {
			Saves.prepare();
			worldId = Realm.world();
			if (Saves.hasWorld(worldId)) {
				try (var access = Saves.source().createAccess(worldId)) {
					access.makeWorldBackup();
					access.deleteLevel();
				}
				// Keeps its place, so that the same realm is made anew and no other world takes over.
				Saves.markMade(worldId);
			}
		} catch (Exception e) {
			LOG.error("Could not reset the creative world", e);
			tell("Could not reset your realm. See the game log.");
			return;
		}
		NoteBlocks.forget();
		enter();
		Realm.say(Realm.GREEN, worldId + (Saves.hasWorld(worldId) ? " is a fresh superflat again." : " will be a fresh superflat when you next go in.")
			+ " The old one is in your backups folder.");
	}

	public static boolean handleChat(String message, boolean addToRecent) {
		Minecraft mc = Minecraft.getInstance();
		if (message.equals(".rec") || message.startsWith(".rec ")) {
			if (addToRecent) {
				mc.gui.hud.getChat().addRecentChat(message);
			}
			Recorder.command(message.substring(4).trim());
			return true;
		}
		// The mod's own additions to the server's commands: the creative realm.
		if (Realm.command(message)) {
			if (addToRecent) {
				mc.gui.hud.getChat().addRecentChat(message);
			}
			return true;
		}
		if (parked != null && CosmeticCommands.command(message)) {
			if (addToRecent) {
				mc.gui.hud.getChat().addRecentChat(message);
			}
			return true;
		}
		if (parked == null) {
			if (message.equals(".pocket")) {
				mc.schedule(Pocket::enter);
				return true;
			}
			return false;
		}
		if (message.isEmpty()) {
			return true;
		}
		// /give originrealms:... means "to me" when no player is named.
		String targeted = message.replaceFirst("^([/.])give originrealms:", "$1give @s originrealms:");
		if (!targeted.equals(message)) {
			return handleChat(targeted, addToRecent);
		}
		if (addToRecent) {
			mc.gui.hud.getChat().addRecentChat(message);
		}
		if (message.equals(".pocket")) {
			mc.schedule(() -> leave(null));
		} else if (message.startsWith(".") && message.length() > 1 && Character.isLetter(message.charAt(1))) {
			if (mc.player != null) {
				mc.player.connection.sendCommand(message.substring(1));
			}
		} else if (message.startsWith("/") && !message.split(" ")[0].equalsIgnoreCase("/cosmetics")
			&& PocketCommands.isLocal(message.substring(1))) {
			// /cosmetics on its own is the server's wardrobe; this mod's additions to it were taken care of above.
			if (mc.player != null) {
				mc.player.connection.sendCommand(message.substring(1));
			}
		} else if (message.startsWith("/") || message.startsWith("./")) {
			String command = message.substring(message.indexOf('/') + 1);
			if (!Realm.globalChat() && Realm.isMessaging(command)) {
				Realm.say(Realm.ORANGE, "Global chat is off. Turn it on to message players on the server: /creative realm globalchat on");
				return true;
			}
			Realm.ran();
			withServerWorld(() -> parked.connection().sendCommand(command));
		} else if (!Realm.globalChat()) {
			// Only the people in this creative world hear you.
			if (mc.player != null) {
				mc.player.connection.sendChat(message);
			}
		} else {
			withServerWorld(() -> parked.connection().sendChat(message));
		}
		return true;
	}

	private static void sendViewDistance(int distance) {
		ClientInformation info = Minecraft.getInstance().options.buildPlayerInformation();
		ClientPacketListener connection = parked != null ? parked.connection() : Minecraft.getInstance().getConnection();
		if (connection != null) {
			connection.send(new ServerboundClientInformationPacket(new ClientInformation(info.language(), distance, info.chatVisibility(),
				info.chatColors(), info.modelCustomisation(), info.mainHand(), info.textFilteringEnabled(), info.allowsListing(), info.particleStatus())));
		}
	}

	private static void tell(String message) {
		Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(Component.literal("[CreativeOrigins] " + message));
	}
}
