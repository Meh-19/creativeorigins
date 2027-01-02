package dev.creativeorigins.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import com.mojang.math.Transformation;
import dev.creativeorigins.client.mixin.DisplayAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The dart shooter: a dart flies like a crossbow bolt and stays stuck where it lands for a few seconds. A gleaming
 * dart that sticks in a block also bursts and leaves a light behind.
 */
final class Darts {
	private static final String TAG = "creativeorigins:dart";
	/** Two hearts. */
	private static final float DAMAGE = 4.0F;
	/** The projectile model for each kind of dart. */
	private static final Map<String, Integer> MODELS = Map.of(
		"dart", 14689, "shock_dart", 14690, "gleaming_dart", 14691, "tipped_dart", 14692, "gravitite_dart", 14693);
	private static final SoundEvent BLOW = SoundEvent.createVariableRangeEvent(
		Identifier.withDefaultNamespace("custom.item.dart_shooter.blow"));

	private static final class Flight {
		Vec3 at;
		Vec3 speed;
		int age;
		final Entity display;
		final String kind;
		final Player owner;

		Flight(Vec3 at, Vec3 speed, Entity display, String kind, Player owner) {
			this.at = at;
			this.speed = speed;
			this.display = display;
			this.kind = kind;
			this.owner = owner;
		}
	}

	/** How long a dart that has landed stays to be seen, as recorded. */
	private static final int STUCK = 60;

	private static final class Stuck {
		int age;
		final Entity display;

		Stuck(Entity display) {
			this.display = display;
		}
	}

	private static final class Burst {
		int age;
		final Entity display;

		Burst(Entity display) {
			this.display = display;
		}
	}

	private static final List<Flight> FLIGHTS = new ArrayList<>();
	private static final List<Burst> BURSTS = new ArrayList<>();
	private static final List<Stuck> LANDED = new ArrayList<>();

	private Darts() {
	}

	/** The dart in the other hand, else the first in the inventory, else a plain one. */
	private static ItemStack ammunition(Player player) {
		if (MODELS.containsKey(ItemTags.id(player.getOffhandItem()))) {
			return player.getOffhandItem();
		}
		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			if (MODELS.containsKey(ItemTags.id(player.getInventory().getItem(slot)))) {
				return player.getInventory().getItem(slot);
			}
		}
		return ItemStack.EMPTY;
	}

	static void shoot(ServerLevel level, Player player, ItemStack shooter) {
		if (player.getCooldowns().isOnCooldown(shooter)) {
			return;
		}
		player.getCooldowns().addCooldown(shooter, 12);
		ItemStack dart = ammunition(player);
		String kind = dart.isEmpty() ? "dart" : ItemTags.id(dart);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), BLOW, SoundSource.PLAYERS, 0.8F, 1.0F);
		Vec3 look = player.getLookAngle();
		Vec3 from = player.getEyePosition().subtract(0.0, 0.27, 0.0);
		ItemStack shown = Catalog.stack(level.registryAccess(), Catalog.NAMESPACE + ":dart");
		shown.set(DataComponents.CUSTOM_MODEL_DATA,
			new CustomModelData(List.of((float)MODELS.get(kind)), List.of(), List.of(), List.of()));
		if (!dart.isEmpty() && dart.has(DataComponents.FIREWORK_EXPLOSION)) {
			shown.set(DataComponents.FIREWORK_EXPLOSION, dart.get(DataComponents.FIREWORK_EXPLOSION));
		}
		Quaternionf turn = facing(look);
		Entity display = Furniture.spawn(level, "minecraft:item_display", String.format(Locale.ROOT,
			"item_display:\"head\",teleport_duration:1,transformation:{right_rotation:[0f,0f,0f,1f],left_rotation:[%ff,%ff,%ff,%ff],translation:[0f,0.397f,0f],scale:[0.4688f,0.4688f,0.4688f]}",
			turn.x, turn.y, turn.z, turn.w), from.x, from.y, from.z);
		if (display == null) {
			return;
		}
		display.getSlot(0).set(shown);
		display.addTag(TAG);
		FLIGHTS.add(new Flight(from, look.scale(3.15), display, kind, player));
	}

	static void tick(ServerLevel level) {
		for (var flight : new ArrayList<>(FLIGHTS)) {
			if (flight.display.level() != level) {
				continue;
			}
			Vec3 next = flight.at.add(flight.speed);
			HitResult block = level.clip(new ClipContext(flight.at, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
				flight.display));
			Vec3 end = block.getType() == HitResult.Type.MISS ? next : block.getLocation();
			var struck = ProjectileUtil.getEntityHitResult(level, flight.display, flight.at, end,
				new AABB(flight.at, end).inflate(1.0), e -> e != flight.owner && e.isPickable() && e.isAlive(), 0.1F);
			if (struck != null) {
				hit(level, struck.getLocation());
				struck.getEntity().hurtServer(level, level.damageSources().thrown(flight.display, flight.owner), DAMAGE);
				land(flight, struck.getLocation());
				continue;
			} else if (block instanceof BlockHitResult solid && block.getType() == HitResult.Type.BLOCK) {
				hit(level, end);
				if (flight.kind.equals("gleaming_dart")) {
					gleam(level, solid.getBlockPos().relative(solid.getDirection()));
				}
				land(flight, end);
				continue;
			} else if (++flight.age < 60) {
				flight.at = next;
				flight.speed = flight.speed.scale(0.99).subtract(0.0, 0.05, 0.0);
				flight.display.snapTo(next.x, next.y, next.z, 0.0F, 0.0F);
				point(flight.display, flight.speed);
				continue;
			}
			flight.display.discard();
			FLIGHTS.remove(flight);
		}
		for (var stuck : new ArrayList<>(LANDED)) {
			if (stuck.display.level() == level && ++stuck.age >= STUCK) {
				stuck.display.discard();
				LANDED.remove(stuck);
			}
		}
		for (var burst : new ArrayList<>(BURSTS)) {
			if (burst.display.level() != level) {
				continue;
			}
			if (++burst.age >= 6) {
				burst.display.discard();
				BURSTS.remove(burst);
			} else if (burst.age < 3) {
				frame(burst.display, burst.age);
			}
		}
	}

	/** The turn that points a dart along the way it is going. */
	private static Quaternionf facing(Vec3 way) {
		Vec3 ahead = way.normalize();
		return new Quaternionf().rotationY((float)Math.atan2(ahead.x, ahead.z)).rotateX((float)-Math.asin(ahead.y));
	}

	/** The nose drops as the dart does. */
	private static void point(Entity display, Vec3 way) {
		((DisplayAccessor)display).creativeorigins$setTransformation(new Transformation(
			new Vector3f(0.0F, 0.397F, 0.0F), facing(way), new Vector3f(0.4688F), new Quaternionf()));
	}

	private static void land(Flight flight, Vec3 at) {
		flight.display.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		FLIGHTS.remove(flight);
		LANDED.add(new Stuck(flight.display));
	}

	private static void hit(ServerLevel level, Vec3 at) {
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ARROW_HIT, SoundSource.PLAYERS, 1.0F,
			1.1F + level.getRandom().nextFloat() * 0.2F);
	}

	private static void gleam(ServerLevel level, BlockPos pos) {
		if (!Ambrosium.light(level, pos)) {
			return;
		}
		double x = pos.getX() + 0.5;
		double y = pos.getY() + 0.5;
		double z = pos.getZ() + 0.5;
		Entity display = Furniture.spawn(level, "minecraft:item_display", "item_display:\"ground\",billboard:\"center\"", x, y, z);
		if (display != null) {
			display.addTag(TAG);
			frame(display, 0);
			BURSTS.add(new Burst(display));
		}
	}

	private static void frame(Entity display, int number) {
		ItemStack stack = net.minecraft.world.item.Items.FIREWORK_STAR.getDefaultInstance();
		stack.set(DataComponents.CUSTOM_MODEL_DATA,
			new CustomModelData(List.of((float)(14461 + number)), List.of(), List.of(), List.of()));
		display.getSlot(0).set(stack);
	}

	/** A dart left in the air when the world was closed. */
	static void tidy(Entity entity) {
		if (entity.entityTags().contains(TAG) && FLIGHTS.stream().noneMatch(f -> f.display == entity)
			&& BURSTS.stream().noneMatch(b -> b.display == entity) && LANDED.stream().noneMatch(s -> s.display == entity)) {
			entity.discard();
		}
	}
}
