package dev.creativeorigins.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

/**
 * What everyone in the creative world is wearing. The hat is ordinary equipment, locked in place. The prop, back
 * swag and balloon have no slot of their own, so each player has an invisible marker stand that carries them: it is an
 * ordinary entity, so everyone visiting sees the same thing. You start in what you wear on the server.
 */
public final class Wardrobe {
	public static final Mannequins.Part[] PARTS = {Mannequins.Part.HAT, Mannequins.Part.PROP, Mannequins.Part.BACK, Mannequins.Part.BALLOON};
	/** Set on everything worn, saying where it came from: the server, or a command in the creative world. */
	private static final String WORN = "creativeorigins_worn";
	private static final String HOLDER = "cow:";
	public static final String NO_LEAD = "creativeorigins_no_lead";
	public static final String FROM_SERVER = "server";
	public static final String FROM_COMMAND = "command";

	// ---- what the server shows you wearing

	/** What the server last showed in each slot: the cosmetic itself, however it is posed just now. */
	private static final String[] seen = new String[4];
	/** When the server's slot first looked empty. */
	private static final long[] emptySince = new long[4];
	/** A balloon that looks different, and since when: it has to stay that way before it is believed. */
	private static String balloonNext;
	private static long balloonSince;
	/** Which pieces have been compared with the server since you came in. */
	private static final boolean[] checked = new boolean[4];
	private static boolean fresh = true;
	private static boolean sent;

	private static final @Nullable Class<?> ENHANCED;
	private static final @Nullable Method GET_BACK;
	private static final @Nullable Method SET_BACK;

	static {
		Class<?> type = null;
		Method get = null;
		Method set = null;
		try {
			type = Class.forName("com.originrealms.enhanced.core.util.mixin.EntityExtensions");
			get = type.getMethod("getBackItem");
			set = type.getMethod("setBackItem", ItemStack.class);
		} catch (ReflectiveOperationException e) {
			type = null;
		}
		ENHANCED = type;
		GET_BACK = get;
		SET_BACK = set;
	}

	// ---- the server side of the creative world

	private static final Map<UUID, ItemStack[]> expected = new HashMap<>();
	private static final Map<UUID, ArmorStand> holders = new HashMap<>();
	private static final Map<UUID, Vec3> lastAt = new HashMap<>();
	private static final Map<UUID, Integer> still = new HashMap<>();
	private static Map<Integer, Map<String, Integer>> states;
	private static Map<Integer, Integer> bases;

	private Wardrobe() {
	}

	static void reset() {
		fresh = true;
		sent = false;
		java.util.Arrays.fill(seen, null);
		java.util.Arrays.fill(emptySince, 0);
		java.util.Arrays.fill(checked, false);
		balloonNext = null;
	}

	/** Forgets the last world's players and stands. */
	static void closed() {
		expected.clear();
		holders.clear();
		lastAt.clear();
		still.clear();
	}

	static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null || !Pocket.isActive()) {
			return;
		}
		dress(mc);
		carry(mc);
	}

	/** Copies across whatever you put on or take off on the server. */
	private static void carry(Minecraft mc) {
		if (mc.getSingleplayerServer() == null && !net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(Net.Act.TYPE)) {
			return;
		}
		var outside = Pocket.serverPlayer();
		for (int i = 0; i < PARTS.length; i++) {
			ItemStack worn = switch (PARTS[i]) {
				case HAT -> cosmetic(outside.getItemBySlot(EquipmentSlot.HEAD));
				case PROP -> cosmetic(outside.getItemBySlot(EquipmentSlot.OFFHAND));
				case BACK -> backOf(outside);
				default -> Balloons.wornOnServer(outside);
			};
			if (worn.isEmpty()) {
				// The server redraws what you wear now and then; only a slot that stays empty was really taken off.
				if (seen[i] != null) {
					if (emptySince[i] == 0) {
						emptySince[i] = System.currentTimeMillis();
					} else if (System.currentTimeMillis() - emptySince[i] > 1_500) {
						seen[i] = null;
						// Changing your outfit on the server changes it here, whatever you had put in that slot.
						request(mc, PARTS[i], null, FROM_COMMAND);
					}
				} else if (!checked[i]) {
					if (emptySince[i] == 0) {
						emptySince[i] = System.currentTimeMillis();
					} else if (System.currentTimeMillis() - emptySince[i] > 1_500) {
						checked[i] = true;
						// Taken off on the server while you were away: this only removes what the server had put on here.
						request(mc, PARTS[i], null, FROM_SERVER);
					}
				}
				continue;
			}
			checked[i] = true;
			emptySince[i] = 0;
			String now = identity(worn);
			if (now.equals(seen[i])) {
				if (PARTS[i] == Mannequins.Part.BALLOON) {
					balloonNext = null;
				}
				continue;
			}
			if (PARTS[i] == Mannequins.Part.BALLOON && seen[i] != null) {
				if (!now.equals(balloonNext)) {
					balloonNext = now;
					balloonSince = System.currentTimeMillis();
					continue;
				}
				if (System.currentTimeMillis() - balloonSince < 1_000) {
					continue;
				}
			}
			seen[i] = now;
			request(mc, PARTS[i], encode(outside.registryAccess(), leaded(PARTS[i], visual(worn))), FROM_SERVER);
		}
		sent = true;
	}

	private static String identity(ItemStack stack) {
		load();
		int model = Cosmetics.model(stack);
		return stack.getItem() + " " + bases.getOrDefault(model, model) + " " + Cosmetics.color(stack);
	}

	/** Puts something on (or takes it off, given nothing) in the creative world, yours or the one you're visiting. */
	static void wear(Minecraft mc, Mannequins.Part part, ItemStack stack) {
		if (mc.level != null) {
			request(mc, part, stack.isEmpty() ? null : encode(mc.level.registryAccess(), leaded(part, visual(stack))), FROM_COMMAND);
		}
	}

	// ---- the balloon lead: once you have set it, every balloon you wear follows it

	private static final Path LEAD = FabricLoader.getInstance().getConfigDir().resolve("creativeorigins/balloon-lead.txt");

	/** Whether you want a lead, or null while it has never been set and balloons come as the server shows them. */
	static @Nullable Boolean lead() {
		try {
			return Files.exists(LEAD) ? Boolean.valueOf(Files.readString(LEAD).strip()) : null;
		} catch (IOException e) {
			LoggerFactory.getLogger("creativeorigins").error("Could not read the balloon lead setting", e);
			return null;
		}
	}

	/** Changes the setting, and the balloon you have on now. */
	static void setLead(Minecraft mc, boolean shown, ItemStack wearing) {
		try {
			Files.createDirectories(LEAD.getParent());
			Files.writeString(LEAD, Boolean.toString(shown));
		} catch (IOException e) {
			LoggerFactory.getLogger("creativeorigins").error("Could not save the balloon lead setting", e);
		}
		if (!wearing.isEmpty() && mc.level != null) {
			String from = origin(wearing);
			request(mc, Mannequins.Part.BALLOON, encode(mc.level.registryAccess(), leaded(Mannequins.Part.BALLOON, visual(wearing))),
				from.isEmpty() ? FROM_COMMAND : from);
		}
	}

	private static ItemStack leaded(Mannequins.Part part, ItemStack stack) {
		Boolean shown = part == Mannequins.Part.BALLOON ? lead() : null;
		if (shown != null && !stack.isEmpty()) {
			CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
				if (shown) {
					tag.remove(NO_LEAD);
				} else {
					tag.putBoolean(NO_LEAD, true);
				}
			});
		}
		return stack;
	}

	/** Takes the token you equipped from out of your hand, creative or not. */
	static void spendToken(Minecraft mc) {
		var server = mc.getSingleplayerServer();
		if (server == null) {
			Net.spend();
			return;
		}
		UUID id = mc.player.getUUID();
		server.execute(() -> {
			ServerPlayer inside = server.getPlayerList().getPlayer(id);
			if (inside != null) {
				spend(inside);
			}
		});
	}

	static void spend(ServerPlayer player) {
		ItemStack held = player.getMainHandItem();
		if (CosmeticTokens.isToken(held)) {
			held.shrink(1);
			player.inventoryMenu.broadcastChanges();
		}
	}

	/** Opens the painting table on what you are wearing. */
	static void paint(Minecraft mc, Mannequins.Part part) {
		var server = mc.getSingleplayerServer();
		if (server == null) {
			Net.paint(part.ordinal());
			return;
		}
		UUID id = mc.player.getUUID();
		server.execute(() -> {
			ServerPlayer inside = server.getPlayerList().getPlayer(id);
			if (inside != null) {
				openPaint(inside, part.ordinal());
			}
		});
	}

	static void openPaint(ServerPlayer player, int ordinal) {
		if (ordinal < 0 || ordinal >= Mannequins.Part.values().length) {
			return;
		}
		Mannequins.Part part = Mannequins.Part.values()[ordinal];
		ItemStack worn = worn(player, part).copy();
		if (worn.isEmpty()) {
			return;
		}
		// Unmarked while it lies on the table, so nothing treats it as worn there.
		CustomData.update(DataComponents.CUSTOM_DATA, worn, tag -> tag.remove(WORN));
		PaintingTable.open(player, worn, painted -> put(player, part, painted, FROM_COMMAND));
	}

	private static void request(Minecraft mc, Mannequins.Part part, @Nullable Tag item, String origin) {
		var server = mc.getSingleplayerServer();
		if (server == null) {
			Net.wear(part.ordinal(), item, origin);
			return;
		}
		UUID id = mc.player.getUUID();
		server.execute(() -> {
			ServerPlayer inside = server.getPlayerList().getPlayer(id);
			if (inside != null) {
				receive(inside, part.ordinal(), item, origin);
			}
		});
	}

	static void receive(ServerPlayer player, int ordinal, @Nullable Tag item, String origin) {
		if (ordinal < 0 || ordinal >= Mannequins.Part.values().length) {
			return;
		}
		Mannequins.Part part = Mannequins.Part.values()[ordinal];
		ItemStack stack = item == null ? ItemStack.EMPTY : decode(player.registryAccess(), item);
		if (stack.isEmpty() && origin.equals(FROM_SERVER) && !origin(worn(player, part)).equals(FROM_SERVER)) {
			// Nothing on the server takes off only what the server put on, not what you chose here.
			return;
		}
		put(player, part, stack, origin);
	}

	static ItemStack worn(ServerPlayer player, Mannequins.Part part) {
		if (part == Mannequins.Part.HAT) {
			ItemStack stack = player.getItemBySlot(EquipmentSlot.HEAD);
			return isWorn(stack) ? stack : ItemStack.EMPTY;
		}
		ArmorStand holder = holder(player);
		return holder == null ? ItemStack.EMPTY : holder.getItemBySlot(carried(part));
	}

	private static void put(ServerPlayer player, Mannequins.Part part, ItemStack stack, String origin) {
		ItemStack copy = stack.copy();
		if (!copy.isEmpty()) {
			Cosmetics.shine(copy);
			CustomData.update(DataComponents.CUSTOM_DATA, copy, tag -> tag.putString(WORN, origin));
		}
		if (part == Mannequins.Part.HAT) {
			ItemStack there = player.getItemBySlot(EquipmentSlot.HEAD);
			if (!there.isEmpty() && !isWorn(there)) {
				if (copy.isEmpty()) {
					return;
				}
				player.getInventory().add(there.copy());
			}
			ItemStack[] wanted = expected(player);
			player.setItemSlot(EquipmentSlot.HEAD, copy);
			wanted[0] = copy.copy();
			return;
		}
		ArmorStand holder = holder(player);
		if (holder != null) {
			holder.setItemSlot(carried(part), copy);
		}
	}

	/** Where a wardrobe stand keeps a piece: slots an armor stand never draws, or it would show floating there. */
	static EquipmentSlot carried(Mannequins.Part part) {
		return switch (part) {
			case PROP -> EquipmentSlot.LEGS;
			case BACK -> EquipmentSlot.BODY;
			default -> EquipmentSlot.SADDLE;
		};
	}

	/** Stands saved by an earlier version kept these where they were drawn. */
	private static void tidy(ArmorStand stand) {
		for (var move : new EquipmentSlot[][] {{EquipmentSlot.HEAD, EquipmentSlot.BODY}, {EquipmentSlot.FEET, EquipmentSlot.SADDLE}}) {
			ItemStack old = stand.getItemBySlot(move[0]);
			if (!old.isEmpty()) {
				stand.setItemSlot(move[1], old.copy());
				stand.setItemSlot(move[0], ItemStack.EMPTY);
			}
		}
	}

	public static boolean isWorn(ItemStack stack) {
		return !origin(stack).isEmpty();
	}

	private static String origin(ItemStack stack) {
		return stack.isEmpty() ? "" : stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getStringOr(WORN, "");
	}

	private static @Nullable ArmorStand holder(ServerPlayer player) {
		ArmorStand holder = holders.get(player.getUUID());
		if (holder != null && !holder.isRemoved() && holder.level() == player.level()) {
			return holder;
		}
		String name = HOLDER + player.getUUID();
		for (Entity entity : player.level().getAllEntities()) {
			if (entity instanceof ArmorStand stand && stand.hasCustomName() && stand.getCustomName().getString().equals(name)) {
				tidy(stand);
				holders.put(player.getUUID(), stand);
				return stand;
			}
		}
		ArmorStand stand;
		try {
			stand = (ArmorStand)EntityType.loadEntityRecursive(
				TagParser.parseCompoundFully("{id:\"minecraft:armor_stand\",Invisible:1b,Marker:1b,NoGravity:1b,Silent:1b}"),
				player.level(), new EntitySpawnRequest(EntitySpawnReason.LOAD, false), e -> e);
		} catch (CommandSyntaxException e) {
			throw new IllegalStateException(e);
		}
		stand.setCustomName(Component.literal(name));
		stand.setCustomNameVisible(false);
		stand.addTag("cow_holder");
		stand.snapTo(player.getX(), player.getY(), player.getZ(), 0.0F, 0.0F);
		player.level().addFreshEntity(stand);
		holders.put(player.getUUID(), stand);
		return stand;
	}

	/** Keeps every player dressed: stands follow, locked items stay locked, and pieces that react to movement change. */
	static void serverTick(MinecraftServer server) {
		if (!Pocket.isActive()) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			lock(player);
			Vec3 at = player.position();
			Vec3 before = lastAt.put(id, at);
			boolean moved = before != null && before.distanceToSqr(at) > 0.0004;
			still.put(id, moved ? 0 : still.getOrDefault(id, 0) + 1);
			ArmorStand holder = holder(player);
			if (holder != null) {
				holder.setPos(at);
				for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.BODY, EquipmentSlot.LEGS}) {
					animate(player, holder.getItemBySlot(slot), changed -> holder.setItemSlot(slot, changed));
				}
			}
			ItemStack hat = player.getItemBySlot(EquipmentSlot.HEAD);
			if (isWorn(hat)) {
				animate(player, hat, changed -> {
					player.setItemSlot(EquipmentSlot.HEAD, changed);
					expected.get(id)[0] = changed.copy();
				});
			}
		}
	}

	private static ItemStack[] expected(ServerPlayer player) {
		return expected.computeIfAbsent(player.getUUID(), id -> {
			ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
			return new ItemStack[] {isWorn(head) ? head.copy() : ItemStack.EMPTY};
		});
	}

	/** A worn hat cannot be moved, dropped or swapped away; /cosmetics is how it comes off. */
	private static void lock(ServerPlayer player) {
		ItemStack[] wanted = expected(player);
		var inventory = player.getInventory();
		ItemStack there = player.getItemBySlot(EquipmentSlot.HEAD);
		if (!wanted[0].isEmpty() && !ItemStack.matches(there, wanted[0])) {
			player.setItemSlot(EquipmentSlot.HEAD, wanted[0].copy());
			if (!there.isEmpty() && !isWorn(there) && !identity(there).equals(identity(wanted[0]))) {
				inventory.add(there);
			}
		}
		// Worlds saved by an earlier version kept the prop locked in the offhand.
		ItemStack off = player.getItemBySlot(EquipmentSlot.OFFHAND);
		if (isWorn(off)) {
			ArmorStand holder = holder(player);
			if (holder != null && holder.getItemBySlot(carried(Mannequins.Part.PROP)).isEmpty()) {
				holder.setItemSlot(carried(Mannequins.Part.PROP), off.copy());
			}
			player.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		}
		// Copies that were dragged or picked out elsewhere.
		for (int i = 0; i < 36; i++) {
			if (isWorn(inventory.getItem(i))) {
				inventory.setItem(i, ItemStack.EMPTY);
			}
		}
		if (isWorn(player.containerMenu.getCarried())) {
			player.containerMenu.setCarried(ItemStack.EMPTY);
		}
	}

	private static void animate(ServerPlayer player, ItemStack stack, java.util.function.Consumer<ItemStack> apply) {
		int model = stack.isEmpty() ? -1 : Cosmetics.model(stack);
		if (model < 0) {
			return;
		}
		load();
		int base = bases.getOrDefault(model, model);
		Map<String, Integer> variants = states.get(base);
		if (variants == null) {
			return;
		}
		UUID id = player.getUUID();
		boolean moving = still.getOrDefault(id, 0) < 3;
		boolean flying = player.getAbilities().flying;
		boolean airborne = !player.onGround() && !flying;
		String[] wanted = player.isSwimming() ? new String[] {"swim"}
			: flying ? new String[] {"fly", "jump", "open", "active"}
			: airborne ? new String[] {"jump", "open"}
			: player.isShiftKeyDown() ? new String[] {"sneak"}
			: player.isSprinting() && moving ? new String[] {"sprint", "run", "active"}
			: moving ? new String[] {"walk", "run"}
			: new String[] {"idle"};
		int target = base;
		for (String state : wanted) {
			if (variants.containsKey(state)) {
				target = variants.get(state);
				break;
			}
		}
		if (target != model) {
			ItemStack changed = stack.copy();
			CustomModelData old = changed.getOrDefault(DataComponents.CUSTOM_MODEL_DATA, CustomModelData.EMPTY);
			java.util.List<Float> floats = new java.util.ArrayList<>(old.floats());
			floats.set(0, (float)target);
			changed.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(floats, old.flags(), old.strings(), old.colors()));
			apply.accept(changed);
		}
	}

	private static synchronized void load() {
		if (states != null) {
			return;
		}
		states = new HashMap<>();
		bases = new HashMap<>();
		try (Reader reader = new InputStreamReader(Wardrobe.class.getResourceAsStream("/assets/creativeorigins/states.json"),
			StandardCharsets.UTF_8)) {
			for (var entry : JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
				int base = Integer.parseInt(entry.getKey());
				Map<String, Integer> variants = new HashMap<>();
				for (var state : ((JsonObject)entry.getValue()).entrySet()) {
					variants.put(state.getKey(), state.getValue().getAsInt());
					bases.put(state.getValue().getAsInt(), base);
				}
				states.put(base, variants);
			}
		} catch (IOException e) {
			LoggerFactory.getLogger("creativeorigins").error("Could not load the cosmetic states", e);
		}
	}

	/** The prop each player has out, for drawing. */
	private static final Map<UUID, ItemStack> props = new HashMap<>();

	/** What to draw in someone's offhand: what they hold there or, while that is empty, their prop. */
	public static ItemStack offhand(Entity player, ItemStack held) {
		if (!held.isEmpty() || !Pocket.isActive() || !player.level().isClientSide()) {
			return held;
		}
		return props.getOrDefault(player.getUUID(), held);
	}

	// ---- the client side: back swag is drawn by Origins Enhanced, which keeps it on the player

	private static void dress(Minecraft mc) {
		props.clear();
		for (var entity : mc.level.entitiesForRendering()) {
			UUID owner = owner(entity);
			if (owner != null) {
				ItemStack prop = ((ArmorStand)entity).getItemBySlot(carried(Mannequins.Part.PROP));
				if (!prop.isEmpty()) {
					props.put(owner, prop);
				}
			}
		}
		if (ENHANCED == null) {
			return;
		}
		for (var entity : mc.level.entitiesForRendering()) {
			UUID owner = owner(entity);
			if (owner == null) {
				continue;
			}
			var player = mc.level.getPlayerByUUID(owner);
			if (player == null || !ENHANCED.isInstance(player)) {
				continue;
			}
			ItemStack back = ((ArmorStand)entity).getItemBySlot(EquipmentSlot.BODY);
			try {
				ItemStack shown = GET_BACK.invoke(player) instanceof ItemStack item ? item : ItemStack.EMPTY;
				if (!ItemStack.matches(shown, back)) {
					SET_BACK.invoke(player, back.copy());
				}
			} catch (ReflectiveOperationException e) {
				// A different version of Origins Enhanced: leave the back bare.
			}
		}
	}

	/** Whose wardrobe stand this is, or null for any other entity. */
	static @Nullable UUID owner(Entity entity) {
		if (!(entity instanceof ArmorStand) || !entity.hasCustomName()) {
			return null;
		}
		String name = entity.getCustomName().getString();
		if (!name.startsWith(HOLDER)) {
			return null;
		}
		try {
			return UUID.fromString(name.substring(HOLDER.length()));
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static ItemStack backOf(Object player) {
		if (ENHANCED != null && ENHANCED.isInstance(player)) {
			try {
				return GET_BACK.invoke(player) instanceof ItemStack back ? back : ItemStack.EMPTY;
			} catch (ReflectiveOperationException e) {
				return ItemStack.EMPTY;
			}
		}
		return ItemStack.EMPTY;
	}

	private static ItemStack cosmetic(ItemStack stack) {
		if (stack.isEmpty()) {
			return stack;
		}
		CustomData data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
		return CosmeticData.slot(stack) != null || data.copyTag().toString().contains("Cosmetic:") ? stack : ItemStack.EMPTY;
	}

	/**
	 * Only what decides how an item looks. A hat can be a skin on a helmet carrying the server's own enchantments, which
	 * the creative world does not have.
	 */
	static ItemStack visual(ItemStack stack) {
		ItemStack copy = new ItemStack(stack.getItem());
		for (DataComponentType<?> type : new DataComponentType<?>[] {DataComponents.CUSTOM_DATA, DataComponents.CUSTOM_MODEL_DATA,
			DataComponents.FIREWORK_EXPLOSION, DataComponents.DYED_COLOR, DataComponents.ITEM_NAME, DataComponents.CUSTOM_NAME,
			DataComponents.LORE, DataComponents.ITEM_MODEL, DataComponents.TOOLTIP_DISPLAY}) {
			copyOver(stack, copy, type);
		}
		return copy;
	}

	private static <T> void copyOver(ItemStack from, ItemStack to, DataComponentType<T> type) {
		T value = from.get(type);
		if (value != null) {
			to.set(type, value);
		}
	}

	/** The two worlds have their own registries, so a stack crosses between them as data. */
	private static @Nullable Tag encode(HolderLookup.Provider registries, ItemStack stack) {
		return ItemStack.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), stack).result().orElse(null);
	}

	private static ItemStack decode(HolderLookup.Provider registries, Tag tag) {
		return ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag).result().orElse(ItemStack.EMPTY);
	}
}
