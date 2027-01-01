package dev.creativeorigins.client;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.math.Transformation;
import dev.creativeorigins.client.mixin.DisplayAccessor;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Origin Realms' stone statues, rebuilt from a recording of one. The body is six player heads that the server's own
 * resource pack shader turns into stone limbs: the height each is moved down by tells it which stone and which limb.
 */
final class Statues {
	static final String ID = "originrealms:statue";
	static final String CHISEL_ID = "originrealms:chisel";
	private static final String STONE = "creativeorigins_stone";
	private static final int ITEM_MODEL = 6925;
	private static final int CHISEL_MODEL = 6934;
	private static final double REACH = 5.0;

	/** The stones, in the order the shader numbers them. */
	private static final List<Stone> STONES = List.of(
		vanilla("Stone", "stone"), vanilla("Sandstone", "sandstone"), vanilla("Red Sandstone", "red_sandstone"),
		vanilla("Blackstone", "blackstone"), vanilla("Deepslate", "deepslate"), vanilla("Quartz", "quartz_block"),
		vanilla("Prismarine", "prismarine"), vanilla("Dark Prismarine", "dark_prismarine"), vanilla("Granite", "granite"),
		vanilla("Diorite", "diorite"), vanilla("Andesite", "andesite"), vanilla("Tuff", "tuff"),
		vanilla("Calcite", "calcite"), vanilla("Dripstone", "dripstone_block"), vanilla("Basalt", "basalt"),
		vanilla("End Stone", "end_stone"), vanilla("Netherrack", "netherrack"), vanilla("Purpur", "purpur_block"),
		vanilla("Obsidian", "obsidian"), custom("Holystone", "holystone"), custom("Icestone", "icestone"),
		custom("Limestone", "limestone"), custom("Slate", "slate"), custom("Strata", "strata"),
		custom("Grimrock", "grimrock"), custom("Kyanite", "kyanite"), custom("Rhyolite", "rhyolite"),
		custom("Scoria", "scoria"), custom("Ashen Sandstone", "ashen_sandstone"));

	private record Stone(String name, String block, boolean custom) {
	}

	private static Stone vanilla(String name, String block) {
		return new Stone(name, block, false);
	}

	private static Stone custom(String name, String block) {
		return new Stone(name, block, true);
	}

	/** The limbs that can be posed, with the point each turns about. +x is the statue's left. */
	enum Joint {
		HEAD(0, 1.40625F, new AABB(-0.27, 1.41, -0.27, 0.27, 1.95, 0.27)),
		BODY(0, 0.703125F, new AABB(-0.24, 0.70, -0.16, 0.24, 1.41, 0.16)),
		RIGHT_ARM(-0.3515625F, 1.2890625F, new AABB(-0.50, 0.65, -0.14, -0.24, 1.41, 0.14)),
		LEFT_ARM(0.3515625F, 1.2890625F, new AABB(0.24, 0.65, -0.14, 0.50, 1.41, 0.14)),
		RIGHT_LEG(-0.1171875F, 0.703125F, new AABB(-0.25, 0, -0.14, 0, 0.70, 0.14)),
		LEFT_LEG(0.1171875F, 0.703125F, new AABB(0, 0, -0.14, 0.25, 0.70, 0.14));

		final Vector3f pivot;
		final AABB box;

		Joint(float x, float y, AABB box) {
			this.pivot = new Vector3f(x, y, 0);
			this.box = box;
		}
	}

	/** Cosmetic places among the displays below. */
	private static final int HAT = 7;
	private static final int PROP = 10;
	private static final int BACK = 12;

	/**
	 * One display: where it rests, the joint it hangs from, and for a player head its limb number and model. A head is
	 * sent far underground by its code, and the shader brings it back up.
	 */
	private record Piece(float x, float y, float z, Joint joint, int limb, int model, float scale, String context, boolean turned) {
	}

	private static Piece head(Joint joint, int limb, int model) {
		return new Piece(joint.pivot.x, joint.pivot.y, 0, joint, limb, model, 1, "on_shelf", false);
	}

	private static Piece slot(float x, float y, float z, Joint joint, float scale, String context, boolean turned) {
		return new Piece(x, y, z, joint, -1, 0, scale, context, turned);
	}

	private static final List<Piece> PIECES = List.of(
		head(Joint.HEAD, 0, 13), head(Joint.RIGHT_ARM, 1, 6), head(Joint.LEFT_ARM, 2, 7), head(Joint.BODY, 3, 12),
		head(Joint.RIGHT_LEG, 4, 4), head(Joint.LEFT_LEG, 5, 5),
		slot(0, 1.40625F, 0, Joint.HEAD, 1, "on_shelf", false),
		slot(0, 1.65625F, 0, Joint.HEAD, 0.625F, "head", false),
		slot(-0.2890625F, 1.2890625F, 0, Joint.RIGHT_ARM, 1, "on_shelf", false),
		slot(-0.3515625F, 0.6640625F, 0.125F, Joint.RIGHT_ARM, 1, "thirdperson_righthand", true),
		slot(0.2890625F, 1.2890625F, 0, Joint.LEFT_ARM, 1, "on_shelf", false),
		slot(0.3515625F, 0.6640625F, 0.125F, Joint.LEFT_ARM, 1, "thirdperson_lefthand", true),
		slot(0, 0.703125F, 0, Joint.BODY, 1, "on_shelf", false),
		slot(0, 0.703125F, 0, Joint.BODY, 1, "on_shelf", false));

	/** A statue in either copy of the pocket world, known by its anchor display. */
	record Statue(Display.ItemDisplay anchor) {
		Vec3 base() {
			return this.anchor.position();
		}

		float yaw() {
			return this.anchor.getYRot();
		}

		private Vec3 local(Vec3 world) {
			double r = Math.toRadians(this.yaw());
			Vec3 d = world.subtract(this.base());
			return new Vec3(d.x * Math.cos(r) + d.z * Math.sin(r), d.y, -d.x * Math.sin(r) + d.z * Math.cos(r));
		}

		private String tag(String prefix) {
			return this.anchor.entityTags().stream().filter(t -> t.startsWith(prefix)).map(t -> t.substring(prefix.length()))
				.findFirst().orElse("");
		}

		int stone() {
			String stone = this.tag("co_stone:");
			return stone.isEmpty() ? 0 : Integer.parseInt(stone);
		}

		/** The displays in the order of PIECES. */
		List<Display.ItemDisplay> pieces() {
			String mine = "co_of:" + this.anchor.getUUID();
			List<Display.ItemDisplay> found = new ArrayList<>(this.anchor.level().getEntitiesOfClass(Display.ItemDisplay.class,
				new AABB(this.base(), this.base()).inflate(0.1), e -> e.entityTags().contains(mine)));
			found.sort(Comparator.comparingInt(Statue::index));
			return found;
		}

		private static int index(Entity entity) {
			return entity.entityTags().stream().filter(t -> t.startsWith("co_part:")).mapToInt(t -> Integer.parseInt(t.substring(8)))
				.findFirst().orElse(0);
		}

		Quaternionf pose(Joint joint) {
			String saved = this.tag("co_pose_" + joint.ordinal() + ":");
			if (saved.isEmpty()) {
				return new Quaternionf();
			}
			String[] v = saved.split(",");
			return new Quaternionf(Float.parseFloat(v[0]), Float.parseFloat(v[1]), Float.parseFloat(v[2]), Float.parseFloat(v[3]));
		}

		void pose(Joint joint, @Nullable Quaternionf q) {
			String prefix = "co_pose_" + joint.ordinal() + ":";
			this.anchor.entityTags().stream().filter(t -> t.startsWith(prefix)).toList().forEach(this.anchor::removeTag);
			if (q != null) {
				this.anchor.addTag(prefix + String.format(Locale.ROOT, "%f,%f,%f,%f", q.x, q.y, q.z, q.w));
			}
		}
	}

	record Aim(Statue statue, Joint joint, double distance) {
	}

	/** The limb held with an empty hand, and how far from your eyes you took hold of it. */
	private record Grip(UUID anchor, Joint joint, double distance) {
	}

	/** Stones the server has models for but does not hand out. */
	private static final List<String> UNOBTAINABLE = List.of("Rhyolite", "Scoria");
	/** How far a held limb moves towards where it is pulled each tick, as measured on the server. */
	private static final float FOLLOW = 0.6F;

	private static volatile @Nullable Grip grip;
	private static UUID hitStatue = new UUID(0, 0);
	private static int hits;

	private Statues() {
	}

	// ---- items

	static List<ItemStack> items() {
		List<ItemStack> items = new ArrayList<>();
		items.add(chisel());
		for (int i = 0; i < STONES.size(); i++) {
			if (!UNOBTAINABLE.contains(STONES.get(i).name())) {
				items.add(item(i));
			}
		}
		return items;
	}

	static ItemStack chisel() {
		ItemStack stack = tool(CHISEL_ID, "Chisel", CHISEL_MODEL, null);
		stack.set(DataComponents.LORE, new ItemLore(List.of(line("Carves two stacked stone"), line("blocks into a Statue!"),
			line("Sneak right-click a statue"), line("to reset its pose"))));
		return stack;
	}

	static ItemStack item(int stone) {
		ItemStack stack = tool(ID, "Statue", ITEM_MODEL, stone);
		stack.set(DataComponents.LORE, new ItemLore(List.of(line("Stone: " + STONES.get(stone).name()),
			line("Use a Name Tag to carve"), line("into a specific player"))));
		return stack;
	}

	private static Component line(String text) {
		return Component.literal(text).withStyle(style -> style.withColor(0x9FC5F0).withItalic(false));
	}

	private static ItemStack tool(String id, String name, int model, @Nullable Integer stone) {
		ItemStack stack = new ItemStack(Items.PAPER);
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of((float)model), List.of(), List.of(), List.of()));
		stack.set(DataComponents.ITEM_NAME, Component.literal(name));
		CompoundTag data = new CompoundTag();
		data.putString("creativeorigins_id", id);
		if (stone != null) {
			data.putInt(STONE, stone);
		}
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
		return stack;
	}

	private static String itemId(ItemStack stack) {
		return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getStringOr("creativeorigins_id", "");
	}

	static boolean isChisel(ItemStack stack) {
		return itemId(stack).equals(CHISEL_ID);
	}

	// ---- aiming

	static @Nullable Aim lookingAt(Minecraft mc) {
		return mc.player == null || mc.level == null ? null : lookingAt(Actor.of(mc));
	}

	static @Nullable Aim lookingAt(Actor actor) {
		if (!Pocket.isActive() || actor.player() == null || actor.level() == null || actor.player().isSpectator()) {
			return null;
		}
		Vec3 eye = actor.player().getEyePosition();
		Vec3 end = eye.add(actor.player().getViewVector(1.0F).scale(REACH));
		Aim best = null;
		for (Display.ItemDisplay anchor : anchors(actor.level(), new AABB(eye, end).inflate(3.0))) {
			Statue statue = new Statue(anchor);
			Vec3 from = statue.local(eye);
			Vec3 to = statue.local(end);
			for (Joint joint : Joint.values()) {
				Vec3 hit = joint.box.clip(from, to).orElse(null);
				if (hit != null && (best == null || hit.distanceTo(from) < best.distance())) {
					best = new Aim(statue, joint, hit.distanceTo(from));
				}
			}
		}
		if (best == null || actor.hit() instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK
			&& !actor.level().getBlockState(block.getBlockPos()).is(Blocks.BARRIER) && block.getLocation().distanceTo(eye) < best.distance()) {
			return null;
		}
		return best;
	}

	/** The anchor is the display with no item that carries the stone; clients do not get entity tags, so match on that. */
	private static List<Display.ItemDisplay> anchors(Level level, AABB area) {
		return level.getEntitiesOfClass(Display.ItemDisplay.class, area, e -> e.getItemStack().is(Items.STRUCTURE_VOID));
	}

	// ---- clicks

	static boolean use(Actor actor) {
		if (!Pocket.isActive() || actor.player() == null || actor.level() == null) {
			return false;
		}
		ItemStack held = actor.player().getMainHandItem();
		if (actor.local() && grip != null) {
			// The button is still down: tick() is moving the limb.
			return true;
		}
		Aim aim = lookingAt(actor);
		boolean sneaking = actor.player().isShiftKeyDown();
		if (aim == null) {
			if (!(actor.hit() instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
				return false;
			}
			// Facing the player, in one of the eight directions furniture can take.
			float yaw = Math.round((actor.player().getYRot() + 180.0F) / 45.0F) * 45.0F;
			if (isChisel(held)) {
				BlockPos clicked = hit.getBlockPos();
				if (stoneOf(actor.level().getBlockState(clicked)) < 0) {
					return false;
				}
				actor.onServer(player -> carve(player, clicked, yaw));
			} else if (itemId(held).equals(ID)) {
				BlockPos base = hit.getBlockPos().relative(hit.getDirection());
				int stone = held.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getIntOr(STONE, 0);
				actor.onServer(player -> place(player, base, yaw, stone));
			} else {
				return false;
			}
		} else {
			UUID id = aim.statue().anchor().getUUID();
			Joint joint = aim.joint();
			if (isChisel(held)) {
				// The chisel only carves and resets; posing is done with an empty hand.
				if (!sneaking) {
					return true;
				}
				actor.onServer(player -> onStatue(player, id, statue -> {
					for (Joint each : Joint.values()) {
						statue.pose(each, null);
					}
					apply(statue);
					sound(player, statue.base(), SoundEvents.STONE_HIT);
				}));
			} else if (held.isEmpty()) {
				if (actor.local()) {
					grip = new Grip(id, joint, aim.distance());
				}
				actor.onServer(player -> onStatue(player, id, statue -> sound(player, statue.base(), SoundEvents.STONE_HIT)));
			} else if (held.is(Items.NAME_TAG) && held.has(DataComponents.CUSTOM_NAME)) {
				String name = held.getHoverName().getString().trim();
				if (name.matches("[A-Za-z0-9_]{1,16}")) {
					actor.onServer(player -> onStatue(player, id, statue -> carveFace(player, statue, name)));
				}
			} else if (Cosmetics.isPaintbrush(held)) {
				actor.onServer(player -> onStatue(player, id, statue -> paint(player, statue, joint)));
			} else {
				ItemStack worn = CosmeticTokens.isToken(held) ? CosmeticTokens.cosmetic(actor.level().registryAccess(), held) : held;
				if (worn.isEmpty()) {
					return true;
				}
				// Only hats, back swag and props, each in its own place.
				Mannequins.Part part = CosmeticData.slot(worn);
				if (part == null || part == Mannequins.Part.BALLOON) {
					if (actor.local()) {
						Mannequins.notice(net.minecraft.network.chat.Component.literal("Statues only wear hats, back swag and props"));
					}
					return true;
				}
				int where = part == Mannequins.Part.HAT ? HAT : part == Mannequins.Part.BACK ? BACK : PROP;
				ItemStack item = worn.copyWithCount(1);
				actor.onServer(player -> onStatue(player, id, statue -> {
					List<Display.ItemDisplay> pieces = statue.pieces();
					if (where < pieces.size()) {
						pieces.get(where).getSlot(0).set(item);
						sound(player, statue.base(), SoundEvents.ARMOR_EQUIP_GENERIC.value());
					}
				}));
			}
		}
		swing(actor);
		return true;
	}

	static boolean attack(Actor actor) {
		Aim aim = lookingAt(actor);
		if (aim == null) {
			return false;
		}
		UUID id = aim.statue().anchor().getUUID();
		Joint joint = aim.joint();
		if (actor.local()) {
			grip = null;
		}
		actor.onServer(player -> onStatue(player, id, statue -> strike(player, statue, joint)));
		swing(actor);
		return true;
	}

	/**
	 * While the button is held, the limb points at a spot that stays in front of your eyes at the distance you took
	 * hold of it, so it follows the crosshair.
	 */
	static void tick(Minecraft mc) {
		Grip held = grip;
		if (held == null) {
			return;
		}
		if (!Pocket.isActive() || mc.player == null || !mc.options.keyUse.isDown() || !mc.player.getMainHandItem().isEmpty()) {
			grip = null;
			return;
		}
		Vec3 target = mc.player.getEyePosition().add(mc.player.getViewVector(1.0F).scale(held.distance()));
		if (Pocket.isVisiting()) {
			Net.drag(held.anchor(), held.joint().ordinal(), target);
		} else {
			Actor.of(mc).onServer(player -> onStatue(player, held.anchor(), statue -> drag(statue, held.joint(), target)));
		}
	}

	private static void drag(Statue statue, Joint joint, Vec3 target) {
		boolean leg = joint == Joint.RIGHT_LEG || joint == Joint.LEFT_LEG;
		Quaternionf body = joint == Joint.BODY || leg ? new Quaternionf() : statue.pose(Joint.BODY);
		// Head and arms ride on the body, so their joint has moved if it leans.
		Vector3f pivot = new Vector3f(joint.pivot).sub(Joint.BODY.pivot).rotate(body).add(Joint.BODY.pivot);
		Vec3 at = statue.local(target);
		Vector3f direction = new Vector3f((float)at.x, (float)at.y, (float)at.z).sub(pivot);
		if (direction.lengthSquared() < 1.0E-4F) {
			return;
		}
		direction.normalize().rotate(body.conjugate(new Quaternionf()));
		float rest = joint == Joint.HEAD || joint == Joint.BODY ? 1 : -1;
		Quaternionf wanted = new Quaternionf().rotationTo(new Vector3f(0, rest, 0), direction);
		Quaternionf now = statue.pose(joint);
		Quaternionf next = new Quaternionf(now).slerp(wanted, FOLLOW).normalize();
		if (Math.abs(now.dot(next)) < 0.999999F) {
			statue.pose(joint, next);
			apply(statue);
		}
	}

	// ---- server side

	private static int stoneOf(BlockState state) {
		String custom = CustomBlocks.idOf(state);
		String vanilla = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
		for (int i = 0; i < STONES.size(); i++) {
			Stone stone = STONES.get(i);
			if (!UNOBTAINABLE.contains(stone.name()) && (stone.custom() ? stone.block().equals(custom) : custom == null && stone.block().equals(vanilla))) {
				return i;
			}
		}
		return -1;
	}

	private static void carve(ServerPlayer player, BlockPos clicked, float yaw) {
		ServerLevel level = player.level();
		int stone = stoneOf(level.getBlockState(clicked));
		if (stone < 0) {
			return;
		}
		BlockPos base = stoneOf(level.getBlockState(clicked.below())) == stone ? clicked.below()
			: stoneOf(level.getBlockState(clicked.above())) == stone ? clicked : null;
		if (base == null) {
			player.sendOverlayMessage(Component.literal("Stack two " + STONES.get(stone).name() + " blocks first"));
			return;
		}
		level.destroyBlock(base.above(), false);
		level.destroyBlock(base, false);
		place(player, base, yaw, stone);
		sound(player, Vec3.atBottomCenterOf(base.above()), SoundEvents.UI_STONECUTTER_TAKE_RESULT);
	}

	private static void place(ServerPlayer player, BlockPos base, float yaw, int stone) {
		ServerLevel level = player.level();
		if (!level.getBlockState(base).canBeReplaced() || !level.getBlockState(base.above()).canBeReplaced()
			|| !level.getWorldBorder().isWithinBounds(base)) {
			player.sendOverlayMessage(Component.literal("Not enough room for a statue"));
			return;
		}
		level.setBlockAndUpdate(base, Blocks.BARRIER.defaultBlockState());
		level.setBlockAndUpdate(base.above(), Blocks.BARRIER.defaultBlockState());
		Vec3 at = Vec3.atBottomCenterOf(base);
		Display.ItemDisplay anchor = spawn(level, "{id:\"minecraft:item_display\",item:{id:\"minecraft:structure_void\",count:1},"
			+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],scale:[0f,0f,0f],translation:[0f,0f,0f]},"
			+ "Tags:[\"co_statue\",\"co_stone:" + stone + "\"]}", at, yaw);
		if (anchor == null) {
			return;
		}
		for (int i = 0; i < PIECES.size(); i++) {
			Piece piece = PIECES.get(i);
			String item = piece.limb() < 0 ? "" : "item:{id:\"minecraft:player_head\",count:1,components:{"
				+ "\"minecraft:custom_model_data\":{floats:[" + piece.model() + "f]},"
				+ "\"minecraft:profile\":{texture:\"minecraft:custom/decorations/mannequin/skin/statue\",model:\"wide\"}}},";
			spawn(level, "{id:\"minecraft:item_display\"," + item + "item_display:\"" + piece.context() + "\","
				+ "interpolation_duration:2,view_range:64f,"
				+ "Tags:[\"co_of:" + anchor.getUUID() + "\",\"co_part:" + i + "\"],"
				+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],scale:[1f,1f,1f],translation:[0f,0f,0f]}}", at, yaw);
		}
		apply(new Statue(anchor));
		sound(player, at, SoundEvents.STONE_PLACE);
	}

	/** Puts every display where the pose says it belongs: each limb turns about its joint, and the body carries the rest. */
	private static void apply(Statue statue) {
		List<Display.ItemDisplay> pieces = statue.pieces();
		int stone = statue.stone();
		Quaternionf body = statue.pose(Joint.BODY);
		for (int i = 0; i < pieces.size() && i < PIECES.size(); i++) {
			Display.ItemDisplay display = pieces.get(i);
			Piece piece = PIECES.get(Statue.index(display));
			Joint joint = piece.joint();
			Quaternionf turn = new Quaternionf();
			Vector3f at = new Vector3f(piece.x(), piece.y(), piece.z());
			if (joint != Joint.BODY) {
				turn = statue.pose(joint);
				at.sub(joint.pivot).rotate(turn).add(joint.pivot);
			}
			// The legs stand still; everything above the waist leans with the body.
			if (joint != Joint.RIGHT_LEG && joint != Joint.LEFT_LEG) {
				at.sub(Joint.BODY.pivot).rotate(body).add(Joint.BODY.pivot);
				turn = new Quaternionf(body).mul(turn);
			}
			if (piece.limb() >= 0) {
				at.y -= 8192 + 256 * (stone * 6 + piece.limb());
			}
			if (piece.turned()) {
				turn.mul(new Quaternionf(0.70710677F, 0, 0, 0.70710677F));
			}
			DisplayAccessor accessor = (DisplayAccessor)display;
			accessor.creativeorigins$setTransformation(new Transformation(at, turn, new Vector3f(piece.scale()), new Quaternionf()));
			// Written even when unchanged, or the client would not start a new glide and the limb would jump back and forth.
			display.getEntityData().set(DisplayAccessor.creativeorigins$interpolationStart(), 0, true);
		}
	}

	/** A named name tag gives the statue that player's face. */
	private static void carveFace(ServerPlayer player, Statue statue, String name) {
		for (Display.ItemDisplay display : statue.pieces()) {
			Piece piece = PIECES.get(Statue.index(display));
			if (piece.limb() < 0) {
				continue;
			}
			ItemStack head = display.getItemStack().copy();
			head.set(DataComponents.PROFILE, net.minecraft.world.item.component.ResolvableProfile.createUnresolved(name));
			display.getSlot(0).set(head);
		}
		sound(player, statue.base(), SoundEvents.UI_STONECUTTER_TAKE_RESULT);
	}

	private static void paint(ServerPlayer player, Statue statue, Joint joint) {
		List<Display.ItemDisplay> pieces = statue.pieces();
		int where = joint == Joint.HEAD ? HAT : joint == Joint.BODY ? BACK : PROP;
		Integer color = Cosmetics.color(player.getMainHandItem());
		if (where < pieces.size() && color != null && Cosmetics.isPaintable(pieces.get(where).getItemStack())) {
			pieces.get(where).getSlot(0).set(Cosmetics.painted(pieces.get(where).getItemStack(), color));
			sound(player, statue.base(), SoundEvents.DYE_USE);
		}
	}

	/** Cosmetics come off first; three blows on a bare statue break it. */
	private static void strike(ServerPlayer player, Statue statue, Joint joint) {
		List<Display.ItemDisplay> pieces = statue.pieces();
		for (int where : new int[] {joint == Joint.HEAD ? HAT : joint == Joint.BODY ? BACK : PROP, HAT, BACK, PROP}) {
			if (where < pieces.size() && !pieces.get(where).getItemStack().isEmpty()) {
				pieces.get(where).getSlot(0).set(ItemStack.EMPTY);
				sound(player, statue.base(), SoundEvents.ARMOR_EQUIP_GENERIC.value());
				return;
			}
		}
		if (!statue.anchor().getUUID().equals(hitStatue)) {
			hitStatue = statue.anchor().getUUID();
			hits = 0;
		}
		if (++hits < 4) {
			sound(player, statue.base(), SoundEvents.STONE_HIT);
			return;
		}
		hits = 0;
		ServerLevel level = player.level();
		BlockPos base = BlockPos.containing(statue.base().add(0, 0.1, 0));
		pieces.forEach(Entity::discard);
		statue.anchor().discard();
		level.setBlockAndUpdate(base, Blocks.AIR.defaultBlockState());
		level.setBlockAndUpdate(base.above(), Blocks.AIR.defaultBlockState());
		sound(player, statue.base(), SoundEvents.STONE_BREAK);
	}

	private static void onStatue(ServerPlayer player, UUID id, java.util.function.Consumer<Statue> action) {
		if (player.level().getEntity(id) instanceof Display.ItemDisplay anchor) {
			action.accept(new Statue(anchor));
		}
	}

	private static void swing(Actor actor) {
		if (actor.local() && actor.player() instanceof net.minecraft.client.player.LocalPlayer own) {
			own.swing(InteractionHand.MAIN_HAND, own.getMainHandItem().getInteractAnimation(), false);
		}
	}

	/** A visitor moving a limb of the statue. */
	static void draggedBy(ServerPlayer player, UUID statue, int joint, Vec3 target) {
		if (joint >= 0 && joint < Joint.values().length) {
			onStatue(player, statue, found -> drag(found, Joint.values()[joint], target));
		}
	}

	private static Display.@Nullable ItemDisplay spawn(ServerLevel level, String nbt, Vec3 at, float yaw) {
		try {
			return (Display.ItemDisplay)EntityType.loadEntityRecursive(TagParser.parseCompoundFully(nbt), level,
				new net.minecraft.world.entity.EntitySpawnRequest(EntitySpawnReason.LOAD, false), entity -> {
					entity.snapTo(at.x, at.y, at.z, yaw, 0.0F);
					level.addFreshEntity(entity);
					return entity;
				});
		} catch (CommandSyntaxException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void sound(ServerPlayer player, Vec3 at, SoundEvent sound) {
		player.level().playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, 1.0F, 1.0F);
	}
}
