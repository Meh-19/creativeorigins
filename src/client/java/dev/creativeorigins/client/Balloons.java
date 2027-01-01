package dev.creativeorigins.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Dynamic;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Rotations;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

/**
 * Origin Realms' balloons: a leashed pufferfish with invisible armor stands around it, each wearing one piece of the
 * model and moving on a loop. The loops were measured from a replay. The mannequin only saves which balloon it holds;
 * the fish and pieces are client-side entities rebuilt from that, so nothing extra ends up in the world.
 */
public final class Balloons {
	private static final String MARK = "creativeorigins_balloon";
	/** Where the fish floats, in the mannequin's own frame: this far up, and this far behind it. */
	private static final double HEIGHT = 3.0;
	private static final double BEHIND = 1.0;
	/** A worn balloon: how high above its owner's feet, and how far out before the lead pulls it. */
	private static final double FLOAT = 2.81;
	private static final double REACH = 1.6;
	/**
	 * How much of the way to its height a worn balloon goes each tick, fitted to the server's: it lags behind a jump and
	 * sinks back after you land.
	 */
	private static final double RISE = 0.12;

	/** One armor stand: what it wears and holds. x is to the balloon's left and z forward of it; y and pose are per tick. */
	private record Piece(Map<EquipmentSlot, CompoundTag> items, double x, double z, float yaw, boolean small, double[] y, Rotations[] pose) {
	}

	private record Balloon(String name, CompoundTag item, double[] fish, List<Piece> pieces) {
	}

	private static final class Rig {
		private float turn;
		private float heading;
		private @Nullable Vec3 at;
		private @Nullable Chain chain;
		/** Where each joint was last tick, and which way and how steeply each link pointed. */
		private Vec3[] joints;
		private float[] yaws;
		private float[] rises;
		private final double[] heights = new double[3];
		ItemStack item;
		Balloon balloon;
		Entity fish;
		final List<ArmorStand> stands = new ArrayList<>();
		int age;
	}

	private static Map<String, Balloon> balloons;
	private static final Map<UUID, Rig> RIGS = new HashMap<>();
	private static final Map<Integer, Rotations[]> POSES = new HashMap<>();
	/** How much of the way to where it is being dragged each link swings in a tick: the wave that runs down a balloon. */
	private static final float SWING = 0.35F;
	private static final float BEND = 45.0F;
	private static ClientLevel level;
	private static int nextId = -2_000_000;

	private Balloons() {
	}

	private static Map<String, Balloon> all() {
		if (balloons != null) {
			return balloons;
		}
		balloons = new LinkedHashMap<>();
		try (Reader reader = new InputStreamReader(Balloons.class.getResourceAsStream("/assets/creativeorigins/balloons.json"),
			StandardCharsets.UTF_8)) {
			for (var element : JsonParser.parseReader(reader).getAsJsonArray()) {
				JsonObject json = element.getAsJsonObject();
				List<Piece> pieces = new ArrayList<>();
				for (var p : json.getAsJsonArray("pieces")) {
					JsonObject piece = p.getAsJsonObject();
					JsonArray frames = piece.getAsJsonArray("pose");
					Rotations[] pose = new Rotations[frames.size()];
					for (int i = 0; i < pose.length; i++) {
						JsonArray a = frames.get(i).getAsJsonArray();
						pose[i] = new Rotations(a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat());
					}
					Map<EquipmentSlot, CompoundTag> items = new LinkedHashMap<>();
					for (var slot : Map.of("item", EquipmentSlot.HEAD, "main", EquipmentSlot.MAINHAND, "off", EquipmentSlot.OFFHAND).entrySet()) {
						if (piece.has(slot.getKey()) && !piece.get(slot.getKey()).getAsString().isEmpty()) {
							items.put(slot.getValue(), TagParser.parseCompoundFully(piece.get(slot.getKey()).getAsString()));
						}
					}
					pieces.add(new Piece(items, piece.get("x").getAsDouble(),
						piece.get("z").getAsDouble(), piece.get("yaw").getAsFloat(), piece.get("small").getAsBoolean(),
						doubles(piece.getAsJsonArray("y")), pose));
				}
				String name = json.get("name").getAsString();
				balloons.put(name, new Balloon(name, itemTag(name, TagParser.parseCompoundFully(json.get("item").getAsString())),
					doubles(json.getAsJsonArray("fish")), pieces));
			}
		} catch (IOException | CommandSyntaxException e) {
			LoggerFactory.getLogger("creativeorigins").error("Could not load the balloons", e);
		}
		return balloons;
	}

	private static double[] doubles(JsonArray array) {
		double[] values = new double[array.size()];
		for (int i = 0; i < values.length; i++) {
			values[i] = array.get(i).getAsDouble();
		}
		return values;
	}

	/** The shop's preview item carries the real cosmetic inside it; take that, with the shop's coloured name. */
	private static CompoundTag itemTag(String name, CompoundTag shop) {
		CompoundTag outer = shop.getCompoundOrEmpty("components");
		CompoundTag real = outer.getCompoundOrEmpty("minecraft:custom_data").getCompoundOrEmpty("$polymer:stack").getCompoundOrEmpty("components");
		CompoundTag components = (real.isEmpty() ? outer : real).copy();
		components.keySet().removeIf(key -> !key.startsWith("minecraft:"));
		if (outer.contains("minecraft:item_name")) {
			components.put("minecraft:item_name", outer.get("minecraft:item_name").copy());
		}
		CompoundTag custom = components.getCompoundOrEmpty("minecraft:custom_data");
		custom.putString(MARK, name);
		custom.getCompoundOrEmpty("PublicBukkitValues").getString("Cosmetic").ifPresent(id ->
			custom.putString(CosmeticData.ID, Catalog.NAMESPACE + ":" + id.substring(id.indexOf(':') + 1)));
		components.put("minecraft:custom_data", custom);
		CompoundTag item = new CompoundTag();
		item.putString("id", "minecraft:firework_star");
		item.putInt("count", 1);
		item.put("components", components);
		return item;
	}

	private static @Nullable ItemStack decode(HolderLookup.Provider registries, CompoundTag tag) {
		return ItemStack.CODEC.parse(new Dynamic<>(registries.createSerializationContext(NbtOps.INSTANCE), tag))
			.resultOrPartial().orElse(null);
	}

	/** Every balloon as an item, for the creative tab. */
	static List<ItemStack> items(HolderLookup.Provider registries) {
		List<ItemStack> items = new ArrayList<>();
		for (Balloon balloon : all().values()) {
			ItemStack item = decode(registries, balloon.item);
			if (item != null) {
				items.add(item);
			}
		}
		return items;
	}

	private static @Nullable Balloon of(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? null : all().get(data.copyTag().getStringOr(MARK, ""));
	}

	/** Cosmetic id to item data, for /give. */
	static Map<String, CompoundTag> ids() {
		Map<String, CompoundTag> ids = new LinkedHashMap<>();
		for (Balloon balloon : all().values()) {
			balloon.item.getCompoundOrEmpty("components").getCompoundOrEmpty("minecraft:custom_data").getCompoundOrEmpty("PublicBukkitValues")
				.getString("Cosmetic").ifPresent(id -> ids.put(id.substring(id.indexOf(':') + 1), balloon.item));
		}
		return ids;
	}

	static boolean isBalloon(ItemStack stack) {
		return of(stack) != null;
	}

	/** Balloons the wardrobe lists as one with several styles; each style was recorded as a balloon of its own. */
	private static final List<List<String>> STYLES = List.of(
		List.of("Lovely Kitty Balloon (Love)", "Lovely Kitty Balloon (Grumpy)", "Lovely Kitty Balloon (Happy)", "Lovely Kitty Balloon (Lucky)"),
		List.of("Shark Balloon", "Hammerhead Shark", "Carpenter Shark"));

	private static @Nullable List<String> styles(ItemStack stack) {
		Balloon balloon = of(stack);
		return balloon == null ? null : STYLES.stream().filter(group -> group.contains(balloon.name)).findFirst().orElse(null);
	}

	static boolean hasStyles(ItemStack stack) {
		return styles(stack) != null;
	}

	static ItemStack nextStyle(HolderLookup.Provider registries, ItemStack stack) {
		List<String> group = styles(stack);
		Balloon balloon = of(stack);
		Balloon next = all().get(group.get((group.indexOf(balloon.name) + 1) % group.size()));
		ItemStack item = next == null ? null : decode(registries, next.item);
		if (item == null) {
			return stack;
		}
		ItemStack original = decode(registries, balloon.item);
		Integer color = Cosmetics.color(stack);
		boolean painted = color != null && original != null && !color.equals(Cosmetics.color(original));
		return painted ? Cosmetics.painted(item, color) : item;
	}

	/** Runs after each client tick: keeps a rig for every mannequin that holds a balloon, and moves it along its loop. */
	static void tick(Minecraft mc) {
		if (!Pocket.isActive() || mc.level == null || mc.player == null) {
			if (level != null && !Pocket.isActive()) {
				RIGS.clear();
				level = null;
			}
			return;
		}
		if (mc.level != level) {
			RIGS.clear();
			level = mc.level;
		}
		Map<UUID, Rig> seen = new HashMap<>();
		AABB around = mc.player.getBoundingBox().inflate(128.0);
		for (Display.ItemDisplay body : Mannequins.bodies(level, around)) {
			Mannequins.Mannequin mannequin = new Mannequins.Mannequin(body);
			if (mannequin.holder(Mannequins.Part.BALLOON) instanceof ArmorStand anchor) {
				Rig rig = rig(mc, body.getUUID(), anchor.getItemBySlot(EquipmentSlot.FEET), anchor, seen);
				if (rig != null) {
					// A right-click turns a balloon; the stand holding it keeps the angle. The mannequin looks the
					// opposite way to its body display's yaw.
					rig.turn = anchor.getYRot();
					float heading = mannequin.yaw() + 180.0F + rig.turn;
					move(rig, mannequin.world(0, HEIGHT, BEHIND), heading, false);
				}
			}
		}
		for (Entity entity : level.entitiesForRendering()) {
			UUID owner = Wardrobe.owner(entity);
			if (owner == null) {
				continue;
			}
			var player = level.getPlayerByUUID(owner);
			if (player == null || player.isSpectator() || player.isInvisible()) {
				continue;
			}
			ItemStack item = ((ArmorStand)entity).getItemBySlot(Wardrobe.carried(Mannequins.Part.BALLOON));
			Rig rig = rig(mc, owner, item, player, seen);
			if (rig != null) {
				follow(rig, player);
			}
		}
		RIGS.values().forEach(Balloons::discard);
		RIGS.clear();
		RIGS.putAll(seen);
	}

	/** The rig for one balloon holder, rebuilt when what they hold changes. */
	private static @Nullable Rig rig(Minecraft mc, UUID id, ItemStack item, Entity holder, Map<UUID, Rig> seen) {
		Balloon balloon = of(item);
		if (balloon == null) {
			return null;
		}
		Rig rig = RIGS.remove(id);
		if (rig != null && (rig.fish.isRemoved() || !ItemStack.matches(rig.item, item))) {
			discard(rig);
			rig = null;
		}
		if (rig == null) {
			rig = build(mc, balloon, item.copy());
			if (rig == null) {
				return null;
			}
		}
		if (rig.fish instanceof Leashable leashed) {
			boolean lead = !item.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().contains(Wardrobe.NO_LEAD);
			if (lead && leashed.getLeashHolder() != holder) {
				leashed.setLeashedTo(holder, false);
			} else if (!lead && leashed.isLeashed()) {
				leashed.removeLeash();
			}
		}
		seen.put(id, rig);
		return rig;
	}

	/** A worn balloon trails after its owner on its lead, staying where it is while they stand under it. */
	private static void follow(Rig rig, Entity player) {
		Vec3 target = player.position().add(0, FLOAT, 0);
		if (rig.at == null || rig.at.distanceTo(target) > 12.0) {
			double back = Math.toRadians(player.getYRot());
			rig.at = target.add(Math.sin(back) * REACH, 0, -Math.cos(back) * REACH);
			rig.heading = player.getYRot() + 180.0F;
			rig.age = 0;
		}
		double dx = rig.at.x - player.getX();
		double dz = rig.at.z - player.getZ();
		double away = Math.sqrt(dx * dx + dz * dz);
		double pull = away > REACH ? (away - REACH) * 0.55 / away : 0;
		rig.at = new Vec3(rig.at.x - dx * pull, rig.at.y + (target.y - rig.at.y) * RISE, rig.at.z - dz * pull);
		// It turns, a little behind, to face whoever holds it.
		float facing = (float)Math.toDegrees(Math.atan2(rig.at.x - player.getX(), player.getZ() - rig.at.z));
		// Right over your head there is no direction to face, and chasing one would set it spinning.
		if (away > 0.5) {
			rig.heading += net.minecraft.util.Mth.wrapDegrees(facing - rig.heading) * 0.2F;
		}
		move(rig, rig.at, rig.heading, true);
	}

	/**
	 * The balloon you're wearing on the server, worked out from the pieces floating around your own pufferfish. Other
	 * people's pieces are left to their fish, and which balloon it is comes from the piece that sits on yours.
	 */
	static ItemStack wornOnServer(net.minecraft.client.player.LocalPlayer player) {
		ClientLevel world = (ClientLevel)player.level();
		List<net.minecraft.world.entity.animal.fish.Pufferfish> fishes = new ArrayList<>();
		List<ArmorStand> stands = new ArrayList<>();
		net.minecraft.world.entity.animal.fish.Pufferfish mine = null;
		for (Entity entity : world.entitiesForRendering()) {
			if (at(entity).distanceToSqr(at(player)) > 196.0) {
				continue;
			}
			if (entity instanceof net.minecraft.world.entity.animal.fish.Pufferfish fish) {
				fishes.add(fish);
				if (((Leashable)fish).getLeashHolder() == player) {
					mine = fish;
				}
			} else if (entity instanceof ArmorStand stand && stand.isInvisible()) {
				stands.add(stand);
			}
		}
		boolean leashed = mine != null;
		if (mine == null) {
			// With the lead hidden: the nearest loose fish that is closer to you than to anyone else.
			for (var fish : fishes) {
				if (((Leashable)fish).getLeashHolder() == null && horizontal(fish, player) < 64.0
					&& world.players().stream().allMatch(other -> other == player || horizontal(fish, other) > horizontal(fish, player))
					&& (mine == null || at(fish).distanceToSqr(at(player)) < at(mine).distanceToSqr(at(player)))) {
					mine = fish;
				}
			}
		}
		if (mine == null) {
			return ItemStack.EMPTY;
		}
		Map<Integer, ItemStack> worn = new HashMap<>();
		ArmorStand head = null;
		for (ArmorStand stand : stands) {
			Entity nearest = mine;
			for (var fish : fishes) {
				if (at(stand).distanceToSqr(at(fish)) < at(stand).distanceToSqr(at(nearest))) {
					nearest = fish;
				}
			}
			if (nearest != mine || at(stand).distanceToSqr(at(mine)) > 49.0 || Cosmetics.model(stand.getItemBySlot(EquipmentSlot.HEAD)) < 0) {
				continue;
			}
			if (horizontal(stand, mine) < 0.1 && (head == null || at(stand).distanceToSqr(at(mine)) < at(head).distanceToSqr(at(mine)))) {
				head = stand;
			}
			for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
				ItemStack part = stand.getItemBySlot(slot);
				if (!part.isEmpty() && Cosmetics.model(part) >= 0) {
					worn.put(Cosmetics.model(part), part);
				}
			}
		}
		if (head == null) {
			return ItemStack.EMPTY;
		}
		int headModel = Cosmetics.model(head.getItemBySlot(EquipmentSlot.HEAD));
		Balloon best = null;
		double score = 0.5;
		for (Balloon balloon : all().values()) {
			if (balloon.pieces.stream().noneMatch(piece -> Math.abs(piece.x) < 0.1 && Math.abs(piece.z) < 0.2 && headModel(piece) == headModel)) {
				continue;
			}
			java.util.Set<Integer> models = models(balloon);
			double share = (double)models.stream().filter(worn::containsKey).count() / models.size();
			if (share > score) {
				score = share;
				best = balloon;
			}
		}
		ItemStack item = best == null ? ItemStack.EMPTY : decode(world.registryAccess(), best.item);
		if (item == null || item.isEmpty()) {
			return ItemStack.EMPTY;
		}
		Integer color = Cosmetics.color(worn.get(headModel));
		if (color != null && Cosmetics.isPaintable(item)) {
			item = Cosmetics.painted(item, color);
		}
		if (!leashed) {
			CustomData.update(DataComponents.CUSTOM_DATA, item, tag -> tag.putBoolean(Wardrobe.NO_LEAD, true));
		}
		return item;
	}

	private static int headModel(Piece piece) {
		CompoundTag tag = piece.items.get(EquipmentSlot.HEAD);
		if (tag == null) {
			return -1;
		}
		var floats = tag.getCompoundOrEmpty("components").getCompoundOrEmpty("minecraft:custom_model_data").getListOrEmpty("floats");
		return floats.isEmpty() ? -1 : (int)floats.getFloatOr(0, -1);
	}

	/**
	 * Where the server last said something is. The world you left doesn't move while you're in a creative one, so what
	 * it draws falls behind. Your own player is where it stands.
	 */
	private static Vec3 at(Entity entity) {
		if (entity instanceof net.minecraft.client.player.LocalPlayer) {
			return entity.position();
		}
		Vec3 server = entity.getPositionCodec().getBase();
		return server.equals(Vec3.ZERO) ? entity.position() : server;
	}

	private static double horizontal(Entity a, Entity b) {
		Vec3 from = at(a);
		Vec3 to = at(b);
		return (from.x - to.x) * (from.x - to.x) + (from.z - to.z) * (from.z - to.z);
	}

	private static java.util.Set<Integer> models(Balloon balloon) {
		java.util.Set<Integer> models = new java.util.HashSet<>();
		for (Piece piece : balloon.pieces) {
			for (CompoundTag tag : piece.items.values()) {
				var floats = tag.getCompoundOrEmpty("components").getCompoundOrEmpty("minecraft:custom_model_data").getListOrEmpty("floats");
				if (!floats.isEmpty()) {
					models.add((int)floats.getFloatOr(0, -1));
				}
			}
		}
		return models;
	}

	private static void discard(Rig rig) {
		rig.stands.forEach(stand -> POSES.remove(stand.getId()));
		level.removeEntity(rig.fish.getId(), Entity.RemovalReason.DISCARDED);
		rig.stands.forEach(stand -> level.removeEntity(stand.getId(), Entity.RemovalReason.DISCARDED));
	}

	private static @Nullable Rig build(Minecraft mc, Balloon balloon, ItemStack item) {
		Rig rig = new Rig();
		rig.item = item;
		rig.balloon = balloon;
		rig.fish = spawn("{id:\"minecraft:pufferfish\",NoAI:1b,NoGravity:1b,Silent:1b,Invulnerable:1b}");
		if (rig.fish == null) {
			return null;
		}
		rig.fish.setInvisible(true);
		// Nothing may bump into it.
		rig.fish.noPhysics = true;
		ItemStack original = decode(mc.level.registryAccess(), balloon.item);
		Integer plain = original == null ? null : Cosmetics.color(original);
		Integer color = Cosmetics.color(item);
		for (Piece piece : balloon.pieces) {
			Entity entity = spawn("{id:\"minecraft:armor_stand\",Invisible:1b,Marker:1b,NoGravity:1b,NoBasePlate:1b,Silent:1b"
				+ (piece.small ? ",Small:1b}" : "}"));
			if (!(entity instanceof ArmorStand stand)) {
				continue;
			}
			for (var worn : piece.items.entrySet()) {
				ItemStack part = decode(mc.level.registryAccess(), worn.getValue());
				if (part == null) {
					continue;
				}
				// A painted balloon recolours the pieces that wore its original colour.
				if (color != null && plain != null && plain.equals(Cosmetics.color(part))) {
					part = Cosmetics.painted(part, color);
				}
				Cosmetics.shine(part);
				stand.setItemSlot(worn.getKey(), part);
			}
			rig.stands.add(stand);
		}
		return rig;
	}

	private static @Nullable Entity spawn(String nbt) {
		try {
			Entity entity = EntityType.loadEntityRecursive(TagParser.parseCompoundFully(nbt), level,
				new EntitySpawnRequest(EntitySpawnReason.LOAD, false), e -> e);
			if (entity != null) {
				entity.setId(nextId--);
				level.addEntity(entity);
			}
			return entity;
		} catch (CommandSyntaxException e) {
			throw new IllegalStateException(e);
		}
	}

	/**
	 * How a balloon's pieces hang together, read from where they were recorded. Each body piece is the middle of a link
	 * between two joints; the head sits on the first joint, under the fish where the lead ties on, and the tail on the
	 * last. on[i] is -1 for the head, a link's number for a body piece, and one past the links for the tail; back[i] is how
	 * far behind that link's front joint the piece sits.
	 */
	private record Chain(double[] lengths, int[] on, double[] back) {
	}

	private static Chain chain(Balloon balloon) {
		int count = balloon.pieces.size();
		int[] on = new int[count];
		double[] back = new double[count];
		List<Double> joints = new ArrayList<>(List.of(0.0));
		List<Integer> order = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			order.add(i);
		}
		order.sort(java.util.Comparator.comparingDouble(i -> -balloon.pieces.get(i).z));
		for (int i : order) {
			Piece piece = balloon.pieces.get(i);
			double depth = -piece.z;
			if (Math.abs(piece.x) < 0.1 && depth > joints.getLast() + 0.2) {
				joints.add(joints.getLast() + 2 * (depth - joints.getLast()));
			}
		}
		int links = joints.size() - 1;
		for (int i = 0; i < count; i++) {
			double depth = -balloon.pieces.get(i).z;
			if (links == 0 || depth < 0.2) {
				on[i] = -1;
				back[i] = depth;
			} else if (depth > joints.getLast() - 0.2) {
				on[i] = links;
				back[i] = depth - joints.getLast();
			} else {
				int link = 0;
				while (depth > joints.get(link + 1)) {
					link++;
				}
				on[i] = link;
				back[i] = depth - joints.get(link);
			}
		}
		double[] lengths = new double[links + 1];
		for (int i = 0; i < links; i++) {
			lengths[i] = joints.get(i + 1) - joints.get(i);
		}
		// The tail has no far joint of its own; this is what it trails by.
		lengths[links] = 0.6;
		return new Chain(lengths, on, back);
	}

	/**
	 * The server's balloons are a chain: every piece is locked to the joint it shares with the one ahead, so nothing can
	 * pull apart. Each link swings after the one in front of it, bending no more than 45 degrees there. A mannequin's
	 * balloon is turned as one piece.
	 */
	private static void move(Rig rig, Vec3 centre, float heading, boolean trails) {
		int tick = rig.age++;
		boolean fresh = tick == 0;
		Balloon balloon = rig.balloon;
		place(rig.fish, centre.add(0, balloon.fish[tick % balloon.fish.length], 0), heading, fresh);
		if (rig.chain == null) {
			rig.chain = chain(balloon);
			int links = rig.chain.lengths.length;
			rig.joints = new Vec3[links + 1];
			rig.yaws = new float[links];
			rig.rises = new float[links];
		}
		Chain chain = rig.chain;
		Vec3[] joints = rig.joints;
		// The head noses up as it climbs and down as it sinks.
		double climb = fresh || !trails ? 0 : centre.y - rig.heights[tick % rig.heights.length];
		rig.heights[tick % rig.heights.length] = centre.y;
		float nose = tick < rig.heights.length ? 0 : (float)net.minecraft.util.Mth.clamp(-45.0 * climb, -15.0, 15.0);
		joints[0] = centre;
		float aheadYaw = heading;
		float aheadRise = 0;
		for (int i = 0; i < chain.lengths.length; i++) {
			float yaw = heading;
			float rise = 0;
			if (trails && !fresh) {
				// Dragged by its front end: it turns toward the line from where its far end was.
				Vec3 pull = joints[i].subtract(joints[i + 1]);
				double flat = Math.sqrt(pull.x * pull.x + pull.z * pull.z);
				float facing = flat > 1.0E-4 ? (float)Math.toDegrees(Math.atan2(-pull.x, pull.z)) : rig.yaws[i];
				float lift = (float)Math.toDegrees(Math.atan2(pull.y, flat));
				yaw = rig.yaws[i] + net.minecraft.util.Mth.wrapDegrees(facing - rig.yaws[i]) * SWING;
				yaw = aheadYaw + net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(yaw - aheadYaw), -BEND, BEND);
				rise = net.minecraft.util.Mth.clamp(rig.rises[i] + (lift - rig.rises[i]) * SWING, -BEND, BEND);
			}
			rig.yaws[i] = aheadYaw = yaw;
			rig.rises[i] = aheadRise = rise;
			joints[i + 1] = joints[i].add(along(yaw, rise, -chain.lengths[i]));
		}
		for (int i = 0; i < rig.stands.size(); i++) {
			Piece piece = balloon.pieces.get(i);
			ArmorStand stand = rig.stands.get(i);
			int link = chain.on[i];
			float yaw = link < 0 ? heading : rig.yaws[link];
			float rise = link < 0 ? 0 : rig.rises[link];
			Vec3 from = joints[Math.max(link, 0)];
			double sin = Math.sin(Math.toRadians(yaw));
			double cos = Math.cos(Math.toRadians(yaw));
			Vec3 at = from.add(along(yaw, rise, -chain.back[i])).add(piece.x * cos, piece.y[tick % piece.y.length], piece.x * sin);
			place(stand, at, yaw + piece.yaw, fresh);
			Rotations recorded = piece.pose[tick % piece.pose.length];
			Rotations pose = new Rotations(recorded.x() + (link < 0 ? nose : -rise), recorded.y(), recorded.z());
			POSES.put(stand.getId(), new Rotations[] {fresh ? pose : stand.getHeadPose(), pose});
			// The server turns the head and both arms together, so held parts stay joined to worn ones.
			stand.setHeadPose(pose);
			stand.setLeftArmPose(pose);
			stand.setRightArmPose(pose);
		}
	}

	/** A step of this length the way a link points (backwards when negative). */
	private static Vec3 along(float yaw, float rise, double length) {
		double flat = Math.cos(Math.toRadians(rise)) * length;
		return new Vec3(-Math.sin(Math.toRadians(yaw)) * flat, Math.sin(Math.toRadians(rise)) * length, Math.cos(Math.toRadians(yaw)) * flat);
	}

	/** Part way between a piece's last two poses, so it turns smoothly between ticks; null for anything else. */
	public static @Nullable Rotations pose(int id, float partial) {
		Rotations[] pair = POSES.get(id);
		if (pair == null) {
			return null;
		}
		return new Rotations(net.minecraft.util.Mth.rotLerp(partial, pair[0].x(), pair[1].x()),
			net.minecraft.util.Mth.rotLerp(partial, pair[0].y(), pair[1].y()), net.minecraft.util.Mth.rotLerp(partial, pair[0].z(), pair[1].z()));
	}

	private static void place(Entity entity, Vec3 at, float yaw, boolean fresh) {
		Vec3 before = entity.position();
		float turned = entity.getYRot();
		entity.setPos(at);
		entity.setYRot(yaw);
		entity.setYHeadRot(yaw);
		entity.setYBodyRot(yaw);
		if (fresh) {
			entity.setOldPosAndRot();
			return;
		}
		// Where to draw it from until the next tick.
		entity.xo = entity.xOld = before.x;
		entity.yo = entity.yOld = before.y;
		entity.zo = entity.zOld = before.z;
		entity.yRotO = turned;
		if (entity instanceof net.minecraft.world.entity.LivingEntity living) {
			living.yBodyRotO = turned;
			living.yHeadRotO = turned;
		}
	}
}
