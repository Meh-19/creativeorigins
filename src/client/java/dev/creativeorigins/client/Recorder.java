package dev.creativeorigins.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.RegistryOps;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Writes down what the server has already sent this client: catalog menus, furniture entities and hitbox blocks.
 * It never clicks, moves or sends anything, and it stores names and data only, never textures or models.
 */
public final class Recorder {
	private static final Logger LOG = LoggerFactory.getLogger("creativeorigins");
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
	private static final int SCAN_CHUNK_RADIUS = 4;
	private static final int MAX_FRAMES = 60;
	/** Work is spread over ticks, because a showcase holds thousands of entities. */
	private static final int ENTITIES_PER_TICK = 60;
	private static final int CHUNKS_PER_TICK = 2;
	private static final double COSMETIC_RADIUS = 4.0;

	private static boolean recording;
	private static @Nullable Path folder;
	private static JsonObject catalog = new JsonObject();
	private static JsonObject world = new JsonObject();
	private static boolean dirty;
	private static final Deque<Entity> entityQueue = new ArrayDeque<>();
	private static final Deque<ChunkPos> chunkQueue = new ArrayDeque<>();
	/** Whatever stands, rides or floats by a mannequin, sampled often so balloon movement is caught. */
	private static final Set<Entity> cosmetics = new LinkedHashSet<>();
	private static final ExecutorService writer = new ThreadPoolExecutor(0, 1, 5, TimeUnit.SECONDS,
		new LinkedBlockingQueue<>(), task -> new Thread(task, "creativeorigins-save"));
	private static int ticks;
	/** Entities the server changed since the last tick: animation steps. */
	private static final Set<Integer> changed = new LinkedHashSet<>();
	private static final Map<String, String> lastState = new HashMap<>();
	/** Name of the menu button clicked last, which is usually the category of the page that opens. */
	private static @Nullable String lastClicked;
	/** A page must look the same twice in a row before it is saved, so half-filled menus are skipped. */
	private static @Nullable String pendingPage;

	private Recorder() {
	}

	public static void toggle() {
		if (recording) {
			stop();
		} else {
			start();
		}
	}

	public static void start() {
		Minecraft mc = Minecraft.getInstance();
		if (recording) {
			return;
		}
		// With no server and no singleplayer world, this is a replay being watched.
		if (mc.level == null || mc.hasSingleplayerServer() || Pocket.isActive()) {
			tell("Recording only works on a server or in a replay, outside the pocket world.");
			return;
		}
		folder = FabricLoader.getInstance().getConfigDir().resolve("creativeorigins/recordings/"
			+ (mc.getCurrentServer() == null ? "replay" : mc.getCurrentServer().ip.replaceAll("[^A-Za-z0-9._-]", "_")));
		try {
			Files.createDirectories(folder);
			catalog = read(folder.resolve("catalog.json"));
			// Not world.json: files of that name from 0.2.0 are hundreds of megabytes of terrain note blocks.
			world = read(folder.resolve("furniture.json"));
		} catch (Exception e) {
			// Never overwrite a recording that could not be read.
			LOG.error("Could not open the recording in {}", folder, e);
			tell("Could not read the existing recording, so nothing was started. See the game log.");
			return;
		}
		lastState.clear();
		changed.clear();
		lastClicked = null;
		entityQueue.clear();
		chunkQueue.clear();
		cosmetics.clear();
		recording = true;
		ticks = 0;
		InputLog.start();
		tell("Recording. Flip through /catalog or walk around the showcase. " + summary());
	}

	public static void stop() {
		if (!recording) {
			return;
		}
		recording = false;
		InputLog.stop();
		save();
		tell("Recording stopped. " + summary() + " Saved in " + folder);
	}

	public static void command(String arguments) {
		if (arguments.isEmpty()) {
			toggle();
		} else if (arguments.equals("keys")) {
			InputLog.toggle();
		} else if (arguments.equals("status")) {
			tell((recording ? "Recording. " : "Not recording. ") + summary());
		} else if (arguments.startsWith("mark ")) {
			mark(arguments.substring(5).trim());
		} else {
			tell("Use .rec (start or stop), .rec keys (only key presses), .rec status, or .rec mark <name> while looking at a block.");
		}
	}

	private static String summary() {
		long mannequins = section(world, "entities").entrySet().stream()
			.filter(e -> e.getValue().getAsJsonObject().get("type").getAsString().equals("minecraft:mannequin")).count();
		return section(catalog, "items").size() + " catalog items, " + section(world, "entities").size() + " entities (" + mannequins
			+ " mannequins), " + section(world, "blocks").size() + " hitbox blocks, " + section(world, "states").size() + " block looks.";
	}

	public static void onEntityData(int entityId) {
		if (recording && !Pocket.isActive()) {
			changed.add(entityId);
		}
	}

	public static void onMenuClick(int slot) {
		Minecraft mc = Minecraft.getInstance();
		if (!recording || mc.player == null || slot < 0 || slot >= mc.player.containerMenu.slots.size()) {
			return;
		}
		ItemStack stack = mc.player.containerMenu.getSlot(slot).getItem();
		if (!stack.isEmpty()) {
			lastClicked = stack.getHoverName().getString();
		}
	}

	public static void tick() {
		Minecraft mc = Minecraft.getInstance();
		if (!recording) {
			return;
		}
		if (mc.level == null || mc.player == null) {
			stop();
			return;
		}
		if (Pocket.isActive()) {
			changed.clear();
			return;
		}
		try {
			ticks++;
			for (int id : changed) {
				Entity entity = mc.level.getEntity(id);
				if (entity != null && (isFurniturePart(entity) || cosmetics.contains(entity))) {
					record(mc.level, entity);
				}
			}
			changed.clear();
			if (ticks % 10 == 0 && mc.gui.screen() instanceof AbstractContainerScreen<?> screen
				&& !(screen instanceof InventoryScreen) && !(screen instanceof CreativeModeInventoryScreen)) {
				recordMenu(mc, screen);
			}
			scan(mc);
			if (ticks % 2 == 0) {
				cosmetics.removeIf(Entity::isRemoved);
				cosmetics.forEach(entity -> record(mc.level, entity));
			}
			// Saving copies the whole recording on the game thread, which stutters once it is large.
			if (ticks % 12000 == 0) {
				save();
			}
		} catch (Exception e) {
			LOG.error("Recording failed", e);
			recording = false;
			tell("Recording stopped because of an error. See the game log.");
		}
	}

	private static void recordMenu(Minecraft mc, AbstractContainerScreen<?> screen) {
		RegistryOps<JsonElement> ops = mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
		JsonArray slots = new JsonArray();
		int added = 0;
		for (Slot slot : screen.getMenu().slots) {
			ItemStack stack = slot.getItem();
			if (slot.container == mc.player.getInventory() || stack.isEmpty()) {
				continue;
			}
			JsonElement data = ItemStack.CODEC.encodeStart(ops, stack.copyWithCount(1)).resultOrPartial(LOG::warn).orElse(null);
			if (data == null) {
				continue;
			}
			String key = data.toString();
			if (!section(catalog, "items").has(key)) {
				JsonObject item = new JsonObject();
				item.addProperty("name", stack.getHoverName().getString());
				item.add("data", data);
				section(catalog, "items").add(key, item);
				added++;
			}
			JsonObject entry = new JsonObject();
			entry.addProperty("slot", slot.index);
			entry.addProperty("item", key);
			slots.add(entry);
		}
		if (slots.isEmpty()) {
			return;
		}
		JsonObject page = new JsonObject();
		page.add("title", ComponentSerialization.CODEC.encodeStart(ops, screen.getTitle()).resultOrPartial(LOG::warn).orElse(null));
		page.addProperty("openedBy", lastClicked);
		page.add("slots", slots);
		String key = screen.getTitle().getString() + "|" + Integer.toHexString(slots.toString().hashCode());
		if (!key.equals(pendingPage)) {
			pendingPage = key;
			return;
		}
		if (!section(catalog, "pages").has(key)) {
			section(catalog, "pages").add(key, page);
			dirty = true;
			tell("Saved a menu page (" + slots.size() + " items, " + added + " new).");
		}
	}

	private static boolean isFurniturePart(Entity entity) {
		return entity instanceof Display || entity instanceof Interaction || entity instanceof ArmorStand || entity instanceof Mannequin;
	}

	/** Works through a little of the surroundings each tick, and starts over once everything has been visited. */
	private static void scan(Minecraft mc) {
		ClientLevel level = mc.level;
		if (entityQueue.isEmpty() && ticks % 20 == 1) {
			for (Entity entity : level.entitiesForRendering()) {
				if (isFurniturePart(entity)) {
					entityQueue.add(entity);
				}
			}
		}
		for (int i = 0; i < ENTITIES_PER_TICK && !entityQueue.isEmpty(); i++) {
			Entity entity = entityQueue.poll();
			if (entity.isRemoved() || entity.level() != level) {
				continue;
			}
			record(level, entity);
			if (entity instanceof Mannequin) {
				// Other players are left out on purpose.
				cosmetics.addAll(level.getEntities(entity, entity.getBoundingBox().inflate(COSMETIC_RADIUS), other -> !(other instanceof Player)));
			}
		}
		if (chunkQueue.isEmpty() && ticks % 40 == 1) {
			ChunkPos center = mc.player.chunkPosition();
			for (int x = -SCAN_CHUNK_RADIUS; x <= SCAN_CHUNK_RADIUS; x++) {
				for (int z = -SCAN_CHUNK_RADIUS; z <= SCAN_CHUNK_RADIUS; z++) {
					chunkQueue.add(new ChunkPos(center.x() + x, center.z() + z));
				}
			}
		}
		for (int i = 0; i < CHUNKS_PER_TICK && !chunkQueue.isEmpty(); i++) {
			ChunkPos pos = chunkQueue.poll();
			LevelChunk chunk = level.getChunkSource().getChunk(pos.x(), pos.z(), ChunkStatus.FULL, false);
			if (chunk != null) {
				scan(level, chunk);
			}
		}
	}

	private static void scan(ClientLevel level, LevelChunk chunk) {
		LevelChunkSection[] sections = chunk.getSections();
		for (int i = 0; i < sections.length; i++) {
			LevelChunkSection section = sections[i];
			if (section.hasOnlyAir() || !section.maybeHas(Recorder::isWatched)) {
				continue;
			}
			int baseY = chunk.getSectionYFromSectionIndex(i) << 4;
			for (int x = 0; x < 16; x++) {
				for (int y = 0; y < 16; y++) {
					for (int z = 0; z < 16; z++) {
						BlockState state = section.getBlockState(x, y, z);
						if (isWatched(state)) {
							put(level, new BlockPos(chunk.getPos().getMinBlockX() + x, baseY + y, chunk.getPos().getMinBlockZ() + z), state);
						}
					}
				}
			}
		}
	}

	/** Invisible hitbox blocks, and the vanilla blocks servers commonly restyle into custom ones. */
	private static boolean isWatched(BlockState state) {
		return isHitbox(state.getBlock()) || isRestyled(state.getBlock());
	}

	private static boolean isHitbox(Block block) {
		return block == Blocks.BARRIER || block == Blocks.LIGHT || block == Blocks.STRUCTURE_VOID || block == Blocks.TRIPWIRE;
	}

	private static boolean isRestyled(Block block) {
		return block == Blocks.NOTE_BLOCK || block == Blocks.BROWN_MUSHROOM_BLOCK || block == Blocks.RED_MUSHROOM_BLOCK
			|| block == Blocks.MUSHROOM_STEM || block == Blocks.CHORUS_PLANT;
	}

	private static String dimension(ClientLevel level) {
		return level.dimension().identifier().toString();
	}

	private static void put(ClientLevel level, BlockPos pos, BlockState state) {
		String where = dimension(level) + " " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
		// Restyled blocks can be a whole map's terrain: keep each look once. Hitboxes matter by position.
		boolean look = isRestyled(state.getBlock());
		JsonObject into = section(world, look ? "states" : "blocks");
		String key = look ? state.toString() : where;
		if (!into.has(key)) {
			into.addProperty(key, look ? where : state.toString());
			dirty = true;
		}
	}

	/** Stores an entity, adding a frame each time the server's version of it differs from the last one seen. */
	private static void record(ClientLevel level, Entity entity) {
		var output = net.minecraft.world.level.storage.TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		entity.saveWithoutId(output);
		CompoundTag tag = output.buildResult();
		// These count up on their own and would look like animation.
		tag.remove("Air");
		tag.remove("Fire");
		tag.remove("Motion");
		tag.remove("OnGround");
		tag.remove("fall_distance");
		if (entity.getVehicle() != null) {
			tag.putString("riding", entity.getVehicle().getUUID().toString());
		}
		String state = tag.toString();
		String id = dimension(level) + " " + entity.getUUID();
		if (state.equals(lastState.put(id, state))) {
			return;
		}
		JsonObject stored = section(world, "entities").getAsJsonObject(id);
		if (stored == null) {
			stored = new JsonObject();
			stored.addProperty("type", BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
			stored.add("frames", new JsonArray());
			section(world, "entities").add(id, stored);
		}
		JsonArray frames = stored.getAsJsonArray("frames");
		if (!frames.isEmpty() && frames.get(frames.size() - 1).getAsJsonObject().get("data").getAsString().equals(state)) {
			return;
		}
		if (frames.size() < MAX_FRAMES) {
			JsonObject frame = new JsonObject();
			frame.addProperty("tick", level.getGameTime());
			frame.addProperty("data", state);
			frames.add(frame);
			dirty = true;
		}
	}

	/** Names the block you're looking at, with every furniture part within three blocks of it. */
	public static void mark(String name) {
		Minecraft mc = Minecraft.getInstance();
		if (!recording) {
			tell("Start recording first.");
			return;
		}
		if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
			tell("Look at a block to mark it.");
			return;
		}
		BlockPos pos = hit.getBlockPos();
		JsonObject mark = new JsonObject();
		mark.addProperty("name", name.isEmpty() ? null : name);
		mark.addProperty("dimension", dimension(mc.level));
		mark.addProperty("x", pos.getX());
		mark.addProperty("y", pos.getY());
		mark.addProperty("z", pos.getZ());
		mark.addProperty("block", mc.level.getBlockState(pos).toString());
		mark.addProperty("playerYaw", mc.player.getYRot());
		JsonArray parts = new JsonArray();
		for (Entity entity : mc.level.entitiesForRendering()) {
			if (isFurniturePart(entity) && entity.blockPosition().closerThan(pos, 3.5)) {
				record(mc.level, entity);
				parts.add(entity.getUUID().toString());
			}
		}
		mark.add("entities", parts);
		put(mc.level, pos, mc.level.getBlockState(pos));
		section(world, "marks").add(dimension(mc.level) + " " + pos.toShortString(), mark);
		dirty = true;
		tell("Marked " + (name.isEmpty() ? "this block" : name) + " with " + parts.size() + " furniture entities.");
	}

	private static JsonObject section(JsonObject root, String name) {
		JsonObject section = root.getAsJsonObject(name);
		if (section == null) {
			section = new JsonObject();
			root.add(name, section);
		}
		return section;
	}

	private static JsonObject read(Path file) throws IOException {
		return Files.exists(file) ? JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject() : new JsonObject();
	}

	/** Copies on the game thread, then turns the copy into text and writes it elsewhere. */
	private static void save() {
		if (!dirty || folder == null) {
			return;
		}
		dirty = false;
		Path into = folder;
		JsonObject catalogCopy = catalog.deepCopy();
		JsonObject worldCopy = world.deepCopy();
		writer.execute(() -> {
			try {
				write(into.resolve("catalog.json"), catalogCopy);
				write(into.resolve("furniture.json"), worldCopy);
			} catch (IOException e) {
				LOG.error("Could not save the recording", e);
				Minecraft.getInstance().execute(() -> tell("Could not save the recording. See the game log."));
			}
		});
	}

	/** Writes beside the file and then swaps it in, so a crash mid-write can't destroy the recording. */
	private static void write(Path file, JsonObject json) throws IOException {
		Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(temporary, GSON.toJson(json), StandardCharsets.UTF_8);
		Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}

	private static void tell(String message) {
		Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(Component.literal("[Recorder] " + message));
	}
}
