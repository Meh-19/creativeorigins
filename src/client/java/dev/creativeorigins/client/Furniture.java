package dev.creativeorigins.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.math.Transformation;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

/**
 * Origin Realms' furniture: item displays with barrier and interaction hitboxes, set up the way they stood in the
 * recorded showcase. Every entity of one piece shares a tag, so hitting any part takes the whole piece away.
 */
public final class Furniture {
	private static final String GROUP = "cof:";
	static final String CELL = "cob:";
	private static final String ANIMATION = "coa:";
	static final String KIND = "cok:";
	private static JsonObject all;

	private Furniture() {
	}

	private static synchronized JsonObject all() {
		if (all == null) {
			all = new JsonObject();
			try (Reader reader = new InputStreamReader(Furniture.class.getResourceAsStream("/assets/creativeorigins/furniture.json"),
				StandardCharsets.UTF_8)) {
				all = JsonParser.parseReader(reader).getAsJsonObject();
			} catch (IOException e) {
				LoggerFactory.getLogger("creativeorigins").error("Could not load the furniture list", e);
			}
		}
		return all;
	}

	static List<String> stringStates() {
		List<String> states = new ArrayList<>();
		for (var item : all().entrySet()) {
			for (var mount : item.getValue().getAsJsonObject().entrySet()) {
				for (String key : new String[] {"b", "bd"}) {
					JsonArray cells = mount.getValue().getAsJsonObject().getAsJsonArray(key);
					for (JsonElement cell : cells == null ? new JsonArray() : cells) {
						String state = cell.getAsJsonArray().get(3).getAsString();
						if (state.startsWith("minecraft:tripwire")) {
							states.add(state);
						}
					}
				}
			}
		}
		return states;
	}

	static void register() {
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (level instanceof ServerLevel server) {
				String cell = CELL + pos.getX() + "," + pos.getY() + "," + pos.getZ();
				for (Entity entity : server.getEntities((Entity)null, new AABB(pos).inflate(8), e -> e.entityTags().contains(cell))) {
					remove(server, entity);
				}
			}
		});
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!(entity instanceof Interaction) || group(entity) == null || !Pocket.isActive() || !player.mayBuild()) {
				return InteractionResult.PASS;
			}
			if (level instanceof ServerLevel server) {
				if (Cosmetics.isPaintbrush(player.getMainHandItem())) {
					copyColour(player, server, entity);
				} else {
					remove(server, entity);
				}
			}
			return InteractionResult.SUCCESS;
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
			entity instanceof Interaction && group(entity) != null ? use(player, level, hand, entity) : InteractionResult.PASS);
		// Right click a seat to sit on it; sneak to build against it instead.
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			BlockPos pos = hit.getBlockPos();
			if (!Pocket.isActive() || hand != InteractionHand.MAIN_HAND || player.isSecondaryUseActive() || player.isPassenger()
				|| Cosmetics.isPaintbrush(player.getMainHandItem()) || !level.getBlockState(pos).is(Blocks.BARRIER)) {
				return InteractionResult.PASS;
			}
			Double height;
			if (level instanceof ServerLevel server) {
				String cell = CELL + pos.getX() + "," + pos.getY() + "," + pos.getZ();
				List<Entity> found = server.getEntities((Entity)null, new AABB(pos).inflate(8), e -> e.entityTags().contains(cell));
				height = found.isEmpty() ? null : seat(found.getFirst());
				if (height != null) {
					Seats.sit(server, player, pos.getX() + 0.5, pos.getY() + 0.5 + height, pos.getZ() + 0.5);
					return InteractionResult.SUCCESS;
				}
			}
			return InteractionResult.PASS;
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!Pocket.isActive() || !player.mayBuild() || !Cosmetics.isPaintbrush(player.getItemInHand(hand)) || !level.getBlockState(hit.getBlockPos()).is(Blocks.BARRIER)) {
				return InteractionResult.PASS;
			}
			if (level instanceof ServerLevel server) {
				BlockPos pos = hit.getBlockPos();
				String cell = CELL + pos.getX() + "," + pos.getY() + "," + pos.getZ();
				List<Entity> found = server.getEntities((Entity)null, new AABB(pos).inflate(8), e -> e.entityTags().contains(cell));
				if (!found.isEmpty()) {
					paint(player, level, hand, found.getFirst());
				}
			}
			return InteractionResult.SUCCESS;
		});
		ServerTickEvents.END_LEVEL_TICK.register(Furniture::animate);
	}

	private static InteractionResult use(Player player, Level level, InteractionHand hand, Entity part) {
		if (!Pocket.isActive()) {
			return InteractionResult.PASS;
		}
		if (!Cosmetics.isPaintbrush(player.getItemInHand(hand)) && hand == InteractionHand.MAIN_HAND && !player.isSecondaryUseActive()
			&& level instanceof ServerLevel server) {
			for (Entity piece : pieces(server, part)) {
				Double height = seat(piece);
				if (height != null) {
					Seats.sit(server, player, part.getX(), piece.getY() + height, part.getZ());
					return InteractionResult.SUCCESS;
				}
			}
		}
		return player.mayBuild() ? paint(player, level, hand, part) : InteractionResult.PASS;
	}

	/** The seat height of the piece this entity belongs to, or null if it is not for sitting on. */
	private static @Nullable Double seat(Entity part) {
		return part.entityTags().stream().filter(tag -> tag.startsWith(KIND)).findFirst()
			.map(tag -> Seats.height(tag.substring(KIND.length()))).orElse(null);
	}

	private static @Nullable String group(Entity entity) {
		return entity.entityTags().stream().filter(tag -> tag.startsWith(GROUP)).findFirst().orElse(null);
	}

	private static List<Entity> pieces(ServerLevel level, Entity part) {
		String group = group(part);
		return group == null ? List.of()
			: level.getEntities((Entity)null, part.getBoundingBox().inflate(10), e -> e.entityTags().contains(group));
	}

	private static void remove(ServerLevel level, Entity part) {
		for (Entity piece : new ArrayList<>(pieces(level, part))) {
			for (String tag : piece.entityTags()) {
				if (tag.startsWith(CELL)) {
					String[] at = tag.substring(CELL.length()).split(",");
					level.setBlock(new BlockPos(Integer.parseInt(at[0]), Integer.parseInt(at[1]), Integer.parseInt(at[2])),
						Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				}
			}
			sound(level, piece.blockPosition(), piece.entityTags().contains(KIND + "atm_machine") ? "atm_machine" : "", false);
			piece.discard();
		}
	}

	private static void copyColour(Player player, ServerLevel level, Entity part) {
		for (Entity piece : pieces(level, part)) {
			if (piece instanceof Display.ItemDisplay display) {
				Integer colour = Cosmetics.color(display.getSlot(0).get());
				if (colour != null) {
					player.setItemInHand(InteractionHand.MAIN_HAND, Cosmetics.painted(player.getMainHandItem(), colour));
					return;
				}
			}
		}
	}

	/** The item for the piece this entity is part of, in the colour it has been painted. */
	static ItemStack picked(ServerLevel level, @Nullable Entity part) {
		if (part == null) {
			return ItemStack.EMPTY;
		}
		List<Entity> pieces = pieces(level, part);
		for (Entity piece : pieces) {
			String id = piece.entityTags().stream().filter(tag -> tag.startsWith(KIND)).findFirst().orElse(null);
			if (id == null) {
				continue;
			}
			ItemStack stack = Catalog.stack(level.registryAccess(), Catalog.NAMESPACE + ":" + id.substring(KIND.length()));
			for (Entity other : pieces) {
				if (other instanceof Display.ItemDisplay display && !stack.isEmpty()) {
					Integer colour = Cosmetics.color(display.getSlot(0).get());
					if (colour != null && Cosmetics.isPaintable(stack)) {
						return Cosmetics.painted(stack, colour);
					}
				}
			}
			return stack;
		}
		return ItemStack.EMPTY;
	}

	/** The item for the piece that owns the barrier or light at this spot, or empty. */
	static ItemStack picked(ServerLevel level, BlockPos pos) {
		String cell = CELL + pos.getX() + "," + pos.getY() + "," + pos.getZ();
		List<Entity> found = level.getEntities((Entity)null, new AABB(pos).inflate(8), e -> e.entityTags().contains(cell));
		if (found.isEmpty()) {
			return ItemStack.EMPTY;
		}
		// Echo Glass is one display with no piece around it.
		if (found.getFirst().entityTags().contains(KIND + EchoGlass.ID)) {
			return Catalog.stack(level.registryAccess(), Catalog.NAMESPACE + ":" + EchoGlass.ID);
		}
		return picked(level, found.getFirst());
	}

	private static InteractionResult paint(Player player, Level level, InteractionHand hand, Entity part) {
		if (!Pocket.isActive() || !Cosmetics.isPaintbrush(player.getItemInHand(hand))) {
			return InteractionResult.PASS;
		}
		Integer colour = Cosmetics.color(player.getItemInHand(hand));
		if (colour != null && level instanceof ServerLevel server) {
			for (Entity piece : pieces(server, part)) {
				if (piece instanceof Display.ItemDisplay display && Cosmetics.isPaintable(display.getSlot(0).get())) {
					display.getSlot(0).set(Cosmetics.painted(display.getSlot(0).get(), colour));
				}
			}
		}
		return InteractionResult.SUCCESS;
	}

	/** Places the piece of furniture the held item stands for; null if it is not furniture. */
	public static @Nullable InteractionResult use(ItemStack stack, UseOnContext use) {
		if (!Pocket.isActive()) {
			return null;
		}
		String id = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getStringOr("creativeorigins_id", "");
		id = id.substring(id.indexOf(':') + 1);
		JsonObject mounts = all().getAsJsonObject(id);
		Player player = use.getPlayer();
		if (mounts == null || player == null) {
			return null;
		}
		BlockPlaceContext context = new BlockPlaceContext(use);
		Direction face = context.getClickedFace();
		String mount = face == Direction.UP ? "floor" : face == Direction.DOWN ? "ceiling" : "wall";
		if (!context.canPlace()) {
			return InteractionResult.FAIL;
		}
		if (!(context.getLevel() instanceof ServerLevel level)) {
			return InteractionResult.SUCCESS;
		}
		// Turned about the upright axis, so that the front looks out of the wall or back at the player.
		float wanted = face.getAxis().isHorizontal() ? -face.toYRot() : 180.0F - player.getYRot();
		// The ATM only stands square to the blocks; everything else also goes in at an angle.
		int snap = id.equals("atm_machine") ? 90 : 45;
		int turn = Math.floorMod(Math.round(wanted / snap) * snap, 360);
		// Some pieces have their own model for a wall or ceiling; the server lets every piece go anywhere.
		String variant = mounts.has(mount) ? mount : mounts.has("main") ? "main" : mounts.size() > 0 ? mounts.keySet().iterator().next() : mount;
		JsonObject setup = mounts.getAsJsonObject(variant);
		BlockPos anchor = setup == null ? context.getClickedPos() : settle(context.getClickedPos(), face, setup, turn);
		return place(level, player, anchor, stack, id, variant, setup, turn, false) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
	}

	static Map<String, List<String>> variants() {
		Map<String, List<String>> variants = new java.util.TreeMap<>();
		all().entrySet().forEach(e -> variants.put(e.getKey(), List.copyOf(e.getValue().getAsJsonObject().keySet())));
		return variants;
	}

	/** How many blocks wide and deep a piece is, for spacing the showcase. */
	static int[] footprint(String id, String variant) {
		JsonObject setup = all().getAsJsonObject(id).getAsJsonObject(variant);
		if (setup == null || !setup.has("box") || setup.get("box").isJsonNull()) {
			return new int[] {3, 3};
		}
		JsonArray box = setup.getAsJsonArray("box");
		return new int[] {
			(int)Math.ceil(2 * Math.max(Math.abs(box.get(0).getAsFloat()), Math.abs(box.get(3).getAsFloat()))),
			(int)Math.ceil(2 * Math.max(Math.abs(box.get(2).getAsFloat()), Math.abs(box.get(5).getAsFloat())))
		};
	}

	/** Places one particular variant against a face, for the showcase. */
	static void show(ServerLevel level, Player player, BlockPos pos, Direction face, ItemStack held, String id, String variant) {
		JsonObject setup = all().getAsJsonObject(id).getAsJsonObject(variant);
		int turn = face.getAxis().isHorizontal() ? Math.floorMod(Math.round(-face.toYRot()), 360) : 0;
		place(level, player, settle(pos, face, setup, turn), held, id, variant, setup, turn, true);
	}

	/**
	 * A piece can reach below, above or behind the block it is anchored to. Move the anchor so that it rests on the face
	 * that was clicked.
	 */
	private static BlockPos settle(BlockPos pos, Direction face, JsonObject setup, int turn) {
		if (!setup.has("box") || setup.get("box").isJsonNull()) {
			return pos;
		}
		JsonArray box = setup.getAsJsonArray("box");
		if (face == Direction.UP || face == Direction.DOWN) {
			int cells = 0;
			JsonArray barriers = setup.has("b") ? setup.getAsJsonArray("b") : setup.getAsJsonArray("bd");
			for (JsonElement cell : barriers == null ? new JsonArray() : barriers) {
				int y = cell.getAsJsonArray().get(1).getAsInt();
				cells = Math.max(cells, face == Direction.UP ? -y : y);
			}
			float reach = face == Direction.UP ? -0.5F - box.get(1).getAsFloat() : box.get(4).getAsFloat() - 0.5F;
			return pos.relative(face, Math.max(cells, Math.max(0, Math.round(reach))));
		}
		float behind = 0.0F;
		for (int corner = 0; corner < 4; corner++) {
			Vector3f at = turned(turn, box.get((corner & 1) == 0 ? 0 : 3).getAsFloat(), 0.0F, box.get((corner & 2) == 0 ? 2 : 5).getAsFloat());
			behind = Math.max(behind, -(at.x * face.getStepX() + at.z * face.getStepZ()));
		}
		return pos.relative(face, Math.max(0, Math.round(behind - 0.5F)));
	}

	private static boolean place(ServerLevel level, Player player, BlockPos anchor, ItemStack held, String id, String mount,
		@Nullable JsonObject setup, int turn, boolean crowded) {
		List<BlockPos> cells = new ArrayList<>();
		List<BlockState> states = new ArrayList<>();
		if (setup != null) {
			boolean diagonal = turn % 90 == 45;
			JsonArray list = setup.getAsJsonArray(diagonal ? "bd" : "b");
			int by = diagonal ? turn - 45 : turn;
			if (list == null) {
				list = setup.getAsJsonArray(diagonal ? "b" : "bd");
				by = diagonal ? turn : turn - 45;
			}
			for (JsonElement element : list == null ? new JsonArray() : list) {
				JsonArray cell = element.getAsJsonArray();
				Vector3f offset = turned(by, cell.get(0).getAsFloat(), cell.get(1).getAsFloat(), cell.get(2).getAsFloat());
				BlockPos at = anchor.offset(Math.round(offset.x), Math.round(offset.y), Math.round(offset.z));
				if (cells.contains(at)) {
					continue;
				}
				if (!level.getBlockState(at).canBeReplaced() || !level.getWorldBorder().isWithinBounds(at)
					|| !level.isUnobstructed(Blocks.BARRIER.defaultBlockState(), at, net.minecraft.world.phys.shapes.CollisionContext.empty())
					&& cell.get(3).getAsString().contains("barrier")) {
					// A showcase goes up even where it is tight, leaving out only the blocks that do not fit.
					if (crowded) {
						continue;
					}
					if (player instanceof ServerPlayer server) {
						server.sendOverlayMessage(Component.literal("Not enough room"));
					}
					return false;
				}
				try {
					states.add(BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, cell.get(3).getAsString(), false).blockState());
				} catch (CommandSyntaxException e) {
					continue;
				}
				cells.add(at);
			}
		}

		// The light blocks around a lit piece, wherever there is room for them.
		List<BlockPos> lamps = new ArrayList<>();
		List<BlockState> glows = new ArrayList<>();
		if (setup != null && setup.has("l")) {
			for (JsonElement element : setup.getAsJsonArray("l")) {
				JsonArray cell = element.getAsJsonArray();
				Vector3f offset = turned(turn, cell.get(0).getAsFloat(), cell.get(1).getAsFloat(), cell.get(2).getAsFloat());
				BlockPos at = anchor.offset(Math.round(offset.x), Math.round(offset.y), Math.round(offset.z));
				// A light recorded where the barrier goes shines from just above it instead.
				if (cells.contains(at)) {
					at = at.above();
				}
				if (!cells.contains(at) && !lamps.contains(at) && level.getBlockState(at).isAir()
					&& level.getWorldBorder().isWithinBounds(at)) {
					try {
						glows.add(BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, cell.get(3).getAsString(), false).blockState());
						lamps.add(at);
					} catch (CommandSyntaxException e) {
						LoggerFactory.getLogger("creativeorigins").error("Unknown light state {}", cell.get(3), e);
					}
				}
			}
		}

		List<String> tags = new ArrayList<>();
		String group = GROUP + anchor.asLong() + ":" + level.getGameTime() + ":" + level.getRandom().nextInt(10000);
		tags.add(group);
		tags.add(KIND + id);
		for (int i = 0; i < cells.size(); i++) {
			level.setBlock(cells.get(i), states.get(i), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			tags.add(CELL + cells.get(i).getX() + "," + cells.get(i).getY() + "," + cells.get(i).getZ());
		}

		for (int i = 0; i < lamps.size(); i++) {
			level.setBlock(lamps.get(i), glows.get(i), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			tags.add(CELL + lamps.get(i).getX() + "," + lamps.get(i).getY() + "," + lamps.get(i).getZ());
		}

		double x = anchor.getX() + 0.5;
		double y = anchor.getY() + 0.5;
		double z = anchor.getZ() + 0.5;
		JsonArray parts = setup == null ? null : setup.getAsJsonArray("parts");
		int count = parts == null ? 1 : parts.size();
		for (int i = 0; i < count; i++) {
			JsonObject part = parts == null ? fallback(mount) : parts.get(i).getAsJsonObject();
			ItemStack shown = held.copyWithCount(1);
			Cosmetics.shine(shown);
			if (!part.get("c").isJsonNull()) {
				setModel(shown, part.get("c").getAsInt());
			}
			Vector3f shift = part.has("o") ? turned(turn, part.getAsJsonArray("o").get(0).getAsFloat(),
				part.getAsJsonArray("o").get(1).getAsFloat(), part.getAsJsonArray("o").get(2).getAsFloat()) : new Vector3f();
			Entity display = spawn(level, "minecraft:item_display", "item_display:\"" + part.get("x").getAsString()
				+ "\",transformation:" + nbt(turn, part.getAsJsonArray("t"), part.getAsJsonArray("q"), part.getAsJsonArray("s")), x + shift.x, y + shift.y, z + shift.z);
			if (display == null) {
				continue;
			}
			display.getSlot(0).set(shown);
			tags.forEach(display::addTag);
			if (part.has("f")) {
				display.addTag(ANIMATION + id + ":" + mount + ":" + i + ":" + turn);
			}
		}

		JsonArray hitboxes = setup == null ? null : setup.getAsJsonArray("i");
		if (hitboxes != null) {
			for (JsonElement element : hitboxes) {
				JsonArray box = element.getAsJsonArray();
				Vector3f offset = turned(turn, box.get(0).getAsFloat(), box.get(1).getAsFloat(), box.get(2).getAsFloat());
				interaction(level, group, x + offset.x, y + offset.y, z + offset.z, box.get(3).getAsFloat(), box.get(4).getAsFloat());
			}
		}
		if (cells.isEmpty() && (hitboxes == null || hitboxes.isEmpty())) {
			// Nothing to hit otherwise, and it could never be taken away.
			Vector3f offset = turned(turn, 0.0F, mount.equals("floor") ? -0.5F : mount.equals("ceiling") ? 0.2F : -0.2F,
				mount.equals("wall") ? -0.3F : 0.0F);
			interaction(level, group, x + offset.x, y + offset.y, z + offset.z, 0.6F, mount.equals("wall") ? 0.5F : 0.3F);
		}
		sound(level, anchor, id, true);
		return true;
	}

	/** For a piece that was never seen placed: the usual transform for its mount. */
	private static JsonObject fallback(String mount) {
		String turn = switch (mount) {
			case "floor" -> "\"q\":[-0.7071,0,0,0.7071],\"t\":[0,-0.5,0]";
			case "ceiling" -> "\"q\":[0.7071,0,0,0.7071],\"t\":[0,0.5,0]";
			default -> "\"q\":[0,0,0,1],\"t\":[0,0,-0.5]";
		};
		return JsonParser.parseString("{\"c\":null,\"x\":\"fixed\",\"s\":[0.5,0.5,0.5]," + turn + "}").getAsJsonObject();
	}

	private static Vector3f turned(float degrees, float x, float y, float z) {
		return new Quaternionf().rotationY((float)Math.toRadians(degrees)).transform(new Vector3f(x, y, z));
	}

	private static Quaternionf turnedRotation(int turn, JsonArray q) {
		return new Quaternionf().rotationY((float)Math.toRadians(turn))
			.mul(q.get(0).getAsFloat(), q.get(1).getAsFloat(), q.get(2).getAsFloat(), q.get(3).getAsFloat()).normalize();
	}

	private static String nbt(int turn, JsonArray t, JsonArray q, JsonArray s) {
		Vector3f at = turned(turn, t.get(0).getAsFloat(), t.get(1).getAsFloat(), t.get(2).getAsFloat());
		Quaternionf rotation = turnedRotation(turn, q);
		return String.format(Locale.ROOT,
			"{right_rotation:[0f,0f,0f,1f],left_rotation:[%ff,%ff,%ff,%ff],translation:[%ff,%ff,%ff],scale:[%ff,%ff,%ff]}",
			rotation.x, rotation.y, rotation.z, rotation.w, at.x, at.y, at.z,
			s.get(0).getAsFloat(), s.get(1).getAsFloat(), s.get(2).getAsFloat());
	}

	private static void setModel(ItemStack stack, int model) {
		CustomModelData old = stack.getOrDefault(DataComponents.CUSTOM_MODEL_DATA, CustomModelData.EMPTY);
		stack.set(DataComponents.CUSTOM_MODEL_DATA,
			new CustomModelData(List.of((float)model), old.flags(), old.strings(), old.colors()));
	}

	private static void interaction(ServerLevel level, String group, double x, double y, double z, float width, float height) {
		Entity entity = spawn(level, "minecraft:interaction",
			String.format(Locale.ROOT, "width:%ff,height:%ff", width, height), x, y, z);
		if (entity != null) {
			entity.addTag(group);
		}
	}

	static @Nullable Entity spawn(ServerLevel level, String type, String data, double x, double y, double z) {
		try {
			return EntityType.loadEntityRecursive(TagParser.parseCompoundFully("{id:\"" + type + "\"," + data + "}"), level,
				new net.minecraft.world.entity.EntitySpawnRequest(EntitySpawnReason.LOAD, false), entity -> {
					entity.snapTo(x, y, z, 0.0F, 0.0F);
					level.addFreshEntity(entity);
					return entity;
				});
		} catch (CommandSyntaxException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void sound(ServerLevel level, BlockPos pos, String id, boolean placed) {
		// The ATM is stone, a little low.
		if (id.equals("atm_machine")) {
			level.playSound(null, pos, placed ? SoundEvents.STONE_PLACE : SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 1.0F, 0.8F);
			return;
		}
		level.playSound(null, pos, placed ? SoundEvents.WOOD_PLACE : SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1.0F, 1.0F);
	}

	/** Replays the recorded movement of the few pieces that move by themselves. */
	private static void animate(ServerLevel level) {
		if (!Pocket.isActive()) {
			return;
		}
		for (Entity entity : level.getAllEntities()) {
			if (!(entity instanceof Display.ItemDisplay display)) {
				continue;
			}
			if (entity.entityTags().contains(KIND + "atm_machine")) {
				Atm.spin(level, display);
			}
			for (String tag : entity.entityTags()) {
				if (tag.startsWith(ANIMATION)) {
					step(display, tag.substring(ANIMATION.length()).split(":"), level.getGameTime());
				}
			}
		}
	}

	private static void step(Display.ItemDisplay display, String[] key, long time) {
		JsonObject mounts = all().getAsJsonObject(key[0]);
		if (time % 2 != 0 || mounts == null || !mounts.has(key[1])) {
			return;
		}
		JsonArray parts = mounts.getAsJsonObject(key[1]).getAsJsonArray("parts");
		int index = Integer.parseInt(key[2]);
		if (index >= parts.size() || !parts.get(index).getAsJsonObject().has("f")) {
			return;
		}
		JsonObject part = parts.get(index).getAsJsonObject();
		JsonArray frames = part.getAsJsonArray("f");
		int length = frames.get(frames.size() - 1).getAsJsonArray().get(0).getAsInt();
		int now = (int)((time + 2) % Math.max(1, length));
		int next = 1;
		while (next < frames.size() - 1 && frames.get(next).getAsJsonArray().get(0).getAsInt() < now) {
			next++;
		}
		JsonArray from = frames.get(next - 1).getAsJsonArray();
		JsonArray to = frames.get(next).getAsJsonArray();
		int start = from.get(0).getAsInt();
		float blend = Math.clamp((now - start) / (float)Math.max(1, to.get(0).getAsInt() - start), 0.0F, 1.0F);
		int turn = Integer.parseInt(key[3]);
		JsonArray a = from.get(3).getAsJsonArray();
		JsonArray b = to.get(3).getAsJsonArray();
		Vector3f move = turned(turn, a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat())
			.lerp(turned(turn, b.get(0).getAsFloat(), b.get(1).getAsFloat(), b.get(2).getAsFloat()), blend);
		Quaternionf rotation = turnedRotation(turn, from.get(2).getAsJsonArray()).slerp(turnedRotation(turn, to.get(2).getAsJsonArray()), blend);
		JsonArray s = part.getAsJsonArray("s");
		display.setTransformation(new Transformation(move, rotation,
			new Vector3f(s.get(0).getAsFloat(), s.get(1).getAsFloat(), s.get(2).getAsFloat()), new Quaternionf()));
		display.setTransformationInterpolationDuration(2);
		// forced, or an unchanged value is never resent and the client snaps instead of gliding
		display.getEntityData().set(dev.creativeorigins.client.mixin.DisplayAccessor.creativeorigins$interpolationStart(), 0, true);
		ItemStack shown = display.getSlot(0).get();
		if (!from.get(1).isJsonNull() && Cosmetics.model(shown) != from.get(1).getAsInt()) {
			ItemStack changed = shown.copy();
			setModel(changed, from.get(1).getAsInt());
			display.getSlot(0).set(changed);
		}
	}
}
