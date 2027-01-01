package dev.creativeorigins.client;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Origin Realms' mannequin, rebuilt from a recording of it: two barriers, three item displays for the body, one more
 * display for each of the hat, back swag and prop, and an invisible armor stand that holds the balloon.
 */
final class Mannequins {
	/** How far the body displays sit above the block the mannequin stands on. */
	private static final double BODY_Y = 1.7775;
	private static final int BODY_MODEL = 1132;
	private static final int ARM_MODEL = 1133;
	private static final double REACH = 5.0;

	/**
	 * A cosmetic slot and where it is. Positions are relative to the middle of the bottom block, with +x to the side the
	 * balloon is on. The boxes are what the player has to aim at.
	 */
	enum Part {
		HAT("Hat", "hats", -0.3125, BODY_Y + 0.03125, 0, new AABB(-0.27, 1.45, -0.27, 0.27, 2.05, 0.27)),
		BACK("Back Swag", "back swags", -0.3125, BODY_Y - 0.671875, 0, new AABB(-0.25, 0.65, -0.2, 0.25, 1.45, 0.2)),
		BALLOON("Balloon", "balloons", 0.417, BODY_Y - 0.997, -0.162, new AABB(0.25, 0.65, -0.2, 0.55, 1.45, 0.2)),
		PROP("Prop", "props", 0, BODY_Y, 0, new AABB(-0.55, 0.65, -0.2, -0.25, 1.45, 0.2));

		final String title;
		final String plural;
		final double x;
		final double y;
		final double z;
		final AABB box;

		Part(String title, String plural, double x, double y, double z, AABB box) {
			this.title = title;
			this.plural = plural;
			this.x = x;
			this.y = y;
			this.z = z;
			this.box = box;
		}
	}

	/** A mannequin in either copy of the pocket world, known by its body display. */
	record Mannequin(Display.ItemDisplay body) {
		Vec3 base() {
			return this.body.position().subtract(0, BODY_Y, 0);
		}

		float yaw() {
			return this.body.getYRot();
		}

		Vec3 world(double x, double y, double z) {
			double r = Math.toRadians(this.yaw());
			return this.base().add(x * Math.cos(r) - z * Math.sin(r), y, x * Math.sin(r) + z * Math.cos(r));
		}

		private Vec3 local(Vec3 world) {
			double r = Math.toRadians(this.yaw());
			Vec3 d = world.subtract(this.base());
			return new Vec3(d.x * Math.cos(r) + d.z * Math.sin(r), d.y, -d.x * Math.sin(r) + d.z * Math.cos(r));
		}

		@Nullable Entity holder(Part part) {
			Vec3 at = this.world(part.x, part.y, part.z);
			Class<? extends Entity> type = part == Part.BALLOON ? ArmorStand.class : Display.ItemDisplay.class;
			List<? extends Entity> found = this.body.level().getEntitiesOfClass(type, new AABB(at, at).inflate(0.04),
				e -> e != this.body && e.position().distanceToSqr(at) < 0.0016 && !isBodyPiece(e));
			return found.isEmpty() ? null : found.getFirst();
		}

		ItemStack item(Part part) {
			Entity holder = this.holder(part);
			if (holder instanceof Display.ItemDisplay display) {
				return display.getItemStack();
			}
			if (!(holder instanceof ArmorStand stand)) {
				return ItemStack.EMPTY;
			}
			// The balloon is kept in the feet slot, where it is not drawn.
			return stand.getItemBySlot(EquipmentSlot.FEET);
		}
	}

	record Aim(Mannequin mannequin, Part part, double distance) {
	}

	private Mannequins() {
	}

	private static boolean isBodyPiece(Entity entity) {
		if (!(entity instanceof Display.ItemDisplay display) || !display.getItemStack().is(Items.PAPER)) {
			return false;
		}
		int model = Cosmetics.model(display.getItemStack());
		return model == BODY_MODEL || model == ARM_MODEL;
	}

	static List<Display.ItemDisplay> bodies(Level level, AABB area) {
		return level.getEntitiesOfClass(Display.ItemDisplay.class, area,
			e -> e.getItemStack().is(Items.PAPER) && Cosmetics.model(e.getItemStack()) == BODY_MODEL);
	}

	/** Which part of which mannequin the crosshair is on, if nothing solid is in front of it. */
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
		for (Display.ItemDisplay body : bodies(actor.level(), new AABB(eye, end).inflate(3.0))) {
			Mannequin mannequin = new Mannequin(body);
			Vec3 from = mannequin.local(eye);
			Vec3 to = mannequin.local(end);
			for (Part part : Part.values()) {
				Vec3 hit = part.box.clip(from, to).orElse(null);
				if (hit != null && (best == null || hit.distanceTo(from) < best.distance())) {
					best = new Aim(mannequin, part, hit.distanceTo(from));
				}
			}
		}
		if (best == null || actor.hit() instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK
			&& !actor.level().getBlockState(block.getBlockPos()).is(Blocks.BARRIER) && block.getLocation().distanceTo(eye) < best.distance()) {
			return null;
		}
		return best;
	}

	/** Right-click. True if it was meant for a mannequin, so vanilla should not also act on it. */
	static boolean use(Actor actor) {
		if (!Pocket.isActive() || actor.player() == null || actor.level() == null) {
			return false;
		}
		ItemStack held = actor.player().getMainHandItem();
		Aim aim = lookingAt(actor);
		if (aim == null) {
			if (!Cosmetics.isMannequinItem(held) || !(actor.hit() instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
				return false;
			}
			BlockPos base = hit.getBlockPos().relative(hit.getDirection());
			// Facing the player, in one of the eight directions furniture can take.
			float yaw = Math.round(actor.player().getYRot() / 45.0F) * 45.0F;
			actor.onServer(player -> place(player, base, yaw));
		} else {
			boolean brush = Cosmetics.isPaintbrush(held);
			if (held.isEmpty()) {
				boolean turn = actor.player().isShiftKeyDown();
				actor.onServer(player -> onServerPart(player, aim, (mannequin, stack) -> change(player, mannequin, aim.part(), stack, turn)));
			} else if (brush) {
				actor.onServer(player -> onServerPart(player, aim, (mannequin, stack) -> paint(player, mannequin, aim.part(), stack)));
			} else if (!Cosmetics.isMannequinItem(held)) {
				// A token is traded for the cosmetic it stands for; the mannequin never holds the token itself.
				ItemStack worn = held;
				if (CosmeticTokens.isToken(held)) {
					worn = CosmeticTokens.cosmetic(actor.level().registryAccess(), held);
					if (worn.isEmpty()) {
						say(actor, Component.literal("That token's cosmetic has not been recorded yet"));
						return true;
					}
				}
				// A cosmetic goes to its own slot wherever you click; nothing else can be put on a mannequin.
				Part part = CosmeticData.slot(worn);
				if (part == null) {
					say(actor, Component.literal("Only " + aim.part().plural + " go there"));
					return true;
				}
				ItemStack item = worn.copyWithCount(1);
				actor.onServer(player -> onServerPart(player, aim, (mannequin, stack) -> {
					setItem(mannequin, part, item);
					if (mannequin.holder(part) instanceof ArmorStand stand) {
						stand.setYRot(0.0F);
					}
					sound(player, mannequin, SoundEvents.ARMOR_EQUIP_GENERIC.value());
				}));
			}
		}
		swing(actor);
		return true;
	}

	/** An empty hand switches to the next style; a balloon without styles, or a sneaking click, turns it instead. */
	private static void change(ServerPlayer player, Mannequin mannequin, Part part, ItemStack stack, boolean turn) {
		if (stack.isEmpty()) {
			return;
		}
		boolean styles = CosmeticData.hasStyles(stack);
		if (part == Part.BALLOON && (turn || !styles) && mannequin.holder(part) instanceof ArmorStand stand) {
			stand.setYRot((stand.getYRot() + 45.0F) % 360.0F);
		} else if (styles) {
			setItem(mannequin, part, CosmeticData.nextStyle(player.registryAccess(), stack));
		} else {
			return;
		}
		sound(player, mannequin, SoundEvents.ARMOR_EQUIP_GENERIC.value());
	}

	private static void paint(ServerPlayer player, Mannequin mannequin, Part part, ItemStack stack) {
		ItemStack tool = player.getMainHandItem();
		if (stack.isEmpty()) {
			tell(player, "Nothing there to paint");
		} else if (!Cosmetics.isPaintable(stack)) {
			tell(player, "That cosmetic is not paintable");
		} else if (Cosmetics.color(tool) != null) {
			setItem(mannequin, part, Cosmetics.painted(stack, Cosmetics.color(tool)));
			sound(player, mannequin, SoundEvents.DYE_USE);
		} else {
			tell(player, "Your paintbrush has no colour yet: left-click something coloured to copy it");
		}
	}

	/** Left-click: take the cosmetic off, copy its colour, or with sneak pick the whole mannequin up. */
	static boolean attack(Actor actor) {
		Aim aim = lookingAt(actor);
		if (aim == null) {
			return false;
		}
		boolean remove = actor.player().isShiftKeyDown();
		boolean brush = Cosmetics.isPaintbrush(actor.player().getMainHandItem());
		actor.onServer(player -> onServerPart(player, aim, (mannequin, stack) -> {
			ItemStack tool = player.getMainHandItem();
			if (remove) {
				break_(player, mannequin);
			} else if (brush) {
				Integer color = stack.isEmpty() ? null : Cosmetics.color(stack);
				if (color == null) {
					tell(player, "No colour to copy there");
				} else {
					player.setItemInHand(InteractionHand.MAIN_HAND, Cosmetics.painted(tool, color));
					tell(player, "Copied " + String.format(Locale.ROOT, "#%06X", color & 0xFFFFFF));
				}
			} else if (!stack.isEmpty()) {
				setItem(mannequin, aim.part(), ItemStack.EMPTY);
				sound(player, mannequin, SoundEvents.ARMOR_EQUIP_GENERIC.value());
			}
		}));
		swing(actor);
		return true;
	}

	private interface ServerAction {
		void accept(Mannequin mannequin, ItemStack current);
	}

	private static void swing(Actor actor) {
		// A visitor's own game has already swung their arm.
		if (actor.local() && actor.player() instanceof net.minecraft.client.player.LocalPlayer own) {
			own.swing(InteractionHand.MAIN_HAND, own.getMainHandItem().getInteractAnimation(), false);
		}
	}

	private static void say(Actor actor, Component message) {
		if (actor.local()) {
			notice(message);
		}
	}

	private static void onServerPart(ServerPlayer player, Aim aim, ServerAction action) {
		if (player.level().getEntity(aim.mannequin().body().getUUID()) instanceof Display.ItemDisplay body) {
			Mannequin mannequin = new Mannequin(body);
			action.accept(mannequin, mannequin.item(aim.part()));
		}
	}

	static void place(ServerPlayer player, BlockPos base, float yaw) {
		ServerLevel level = player.level();
		if (!level.getBlockState(base).canBeReplaced() || !level.getBlockState(base.above()).canBeReplaced()
			|| !level.getWorldBorder().isWithinBounds(base)) {
			tell(player, "Not enough room for a mannequin");
			return;
		}
		level.setBlockAndUpdate(base, Blocks.BARRIER.defaultBlockState());
		level.setBlockAndUpdate(base.above(), Blocks.BARRIER.defaultBlockState());
		double x = base.getX() + 0.5;
		double y = base.getY() + BODY_Y;
		double z = base.getZ() + 0.5;
		spawn(level, bodyNbt(BODY_MODEL, "head", "left_rotation:[0f,1f,0f,0f],scale:[0.625f,0.625f,0.625f],translation:[0f,-0.089f,0f]"), x, y, z, yaw);
		spawn(level, bodyNbt(ARM_MODEL, "thirdperson_righthand",
			"left_rotation:[-0.069145285f,0.79033434f,-0.6064449f,0.053057045f],scale:[1f,1f,1f],translation:[0.47326458f,-0.9533181f,-0.28250265f]"), x, y, z, yaw);
		spawn(level, bodyNbt(ARM_MODEL, "thirdperson_lefthand",
			"left_rotation:[0.06676516f,0.7631293f,-0.6403416f,-0.05602262f],scale:[1f,1f,1f],translation:[-0.47716254f,-0.9754247f,-0.23163106f]"), x, y, z, yaw);
		sound(player, new Vec3(x, y, z), SoundEvents.WOOD_PLACE);
	}

	private static String bodyNbt(int model, String context, String transform) {
		return "{id:\"minecraft:item_display\",item:{id:\"minecraft:paper\",count:1,components:{\"minecraft:custom_model_data\":{floats:["
			+ model + "f]}}},item_display:\"" + context + "\",transformation:{right_rotation:[0f,0f,0f,1f]," + transform + "}}";
	}

	private static @Nullable Entity spawn(ServerLevel level, String nbt, double x, double y, double z, float yaw) {
		try {
			return EntityType.loadEntityRecursive(TagParser.parseCompoundFully(nbt), level,
				new net.minecraft.world.entity.EntitySpawnRequest(EntitySpawnReason.LOAD, false), entity -> {
					entity.snapTo(x, y, z, yaw, 0.0F);
					level.addFreshEntity(entity);
					return entity;
				});
		} catch (CommandSyntaxException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Hands the mannequin standing on a block its balloon. */
	static void give(ServerLevel level, BlockPos base, ItemStack balloon) {
		for (Display.ItemDisplay body : bodies(level, new AABB(base).expandTowards(0, 2, 0))) {
			setItem(new Mannequin(body), Part.BALLOON, balloon.copy());
		}
	}

	private static void setItem(Mannequin mannequin, Part part, ItemStack item) {
		Entity holder = mannequin.holder(part);
		if (item.isEmpty()) {
			if (holder != null) {
				holder.discard();
			}
			return;
		}
		if (holder == null) {
			ServerLevel level = (ServerLevel)mannequin.body().level();
			Vec3 at = mannequin.world(part.x, part.y, part.z);
			String nbt = switch (part) {
				case BALLOON -> "{id:\"minecraft:armor_stand\",Invisible:1b,Marker:1b,NoGravity:1b,NoBasePlate:1b,Silent:1b,Invulnerable:1b}";
				case PROP -> slotNbt("left_rotation:[0.6403416f,0.05602262f,0.06676516f,0.7631293f],scale:[1f,1f,1f],translation:[0.35406157f,-0.9971307f,0.23163106f]");
				default -> slotNbt("left_rotation:[0f,-0.70710677f,0.70710677f,0f],scale:[1f,1f,1f],translation:[0.375f,-1.0265f,-0.125f]");
			};
			float yaw = part == Part.PROP ? mannequin.yaw() - 180.0F : part == Part.BALLOON ? 0.0F : mannequin.yaw();
			holder = spawn(level, nbt, at.x, at.y, at.z, yaw);
		}
		if (holder instanceof ArmorStand stand) {
			stand.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
			Cosmetics.shine(item);
			stand.setItemSlot(EquipmentSlot.FEET, item);
		} else if (holder != null) {
			holder.getSlot(0).set(item);
		}
	}

	private static String slotNbt(String transform) {
		return "{id:\"minecraft:item_display\",item_display:\"thirdperson_righthand\",transformation:{right_rotation:[0f,0f,0f,1f]," + transform + "}}";
	}

	private static void break_(ServerPlayer player, Mannequin mannequin) {
		ServerLevel level = player.level();
		BlockPos base = BlockPos.containing(mannequin.base().add(0, 0.1, 0));
		for (Part part : Part.values()) {
			setItem(mannequin, part, ItemStack.EMPTY);
		}
		Vec3 at = mannequin.body().position();
		level.getEntitiesOfClass(Display.ItemDisplay.class, new AABB(at, at).inflate(0.04), Mannequins::isBodyPiece).forEach(Entity::discard);
		level.setBlockAndUpdate(base, Blocks.AIR.defaultBlockState());
		level.setBlockAndUpdate(base.above(), Blocks.AIR.defaultBlockState());
		sound(player, at, SoundEvents.WOOD_BREAK);
	}

	private static void sound(ServerPlayer player, Mannequin mannequin, net.minecraft.sounds.SoundEvent sound) {
		sound(player, mannequin.body().position(), sound);
	}

	private static void sound(ServerPlayer player, Vec3 at, net.minecraft.sounds.SoundEvent sound) {
		player.level().playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, 1.0F, 1.0F);
	}

	private static void tell(ServerPlayer player, String message) {
		if (!Actor.isOwn(player)) {
			player.sendOverlayMessage(Component.literal(message));
			return;
		}
		notice(Component.literal(message));
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			if (lookingAt(mc) == null && mc.player != null) {
				mc.gui.hud.setOverlayMessage(Component.literal(message), false);
			}
		});
	}

	/** Shown inside the popup, which would otherwise cover the usual place for a message. */
	private static volatile @Nullable Component notice;
	private static volatile long noticeAt;

	static void notice(Component message) {
		notice = message;
		noticeAt = System.currentTimeMillis();
	}

	static @Nullable Component notice() {
		return System.currentTimeMillis() - noticeAt < 2500 ? notice : null;
	}
}
