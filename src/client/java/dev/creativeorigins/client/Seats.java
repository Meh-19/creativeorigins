package dev.creativeorigins.client;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;

/**
 * Sitting, as Origin Realms does it: a small marker armor stand in the clicked block that the player rides. Sneaking
 * gets off, and the empty stand is cleared away.
 */
final class Seats {
	private static final String SEAT = "cos:seat";
	/** Seat height above the middle of the block, as measured from players sitting in replays. */
	private static final Map<String, Double> RECORDED = Map.ofEntries(
		Map.entry("bar_stool", 0.35), Map.entry("garden_bench", 0.17), Map.entry("gray_garden_bench", 0.15),
		Map.entry("log_bench", 0.3), Map.entry("modern_sofa_left", 0.13), Map.entry("modern_sofa_middle", 0.13),
		Map.entry("modern_sofa_right", 0.13), Map.entry("modern_sofa_ottoman", 0.13), Map.entry("nomad_vessel", 0.1),
		Map.entry("park_bench", 0.15), Map.entry("restaurant_booth", 0.18), Map.entry("rugged_stool", 0.2),
		Map.entry("wooden_minecart", 0.2), Map.entry("wooden_stool", 0.15));
	/** Pieces nobody was recorded sitting on, but which are plainly seats. */
	private static final double GUESSED = 0.15;

	private Seats() {
	}

	static Double height(String id) {
		Double recorded = RECORDED.get(id);
		if (recorded != null) {
			return recorded;
		}
		return id.matches("(.*_)?(chair|stool|bench|sofa|couch|armchair|throne|seat|booth|bean_bag)(_.*)?") ? GUESSED : null;
	}

	static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			List<Entity> empty = new ArrayList<>();
			for (Entity entity : level.getAllEntities()) {
				if (entity.entityTags().contains(SEAT) && !entity.isVehicle()) {
					empty.add(entity);
				}
			}
			empty.forEach(Entity::discard);
		});
	}

	static void sit(ServerLevel level, Player player, double x, double y, double z) {
		if (player.isPassenger()) {
			return;
		}
		try {
			Entity stand = EntityType.loadEntityRecursive(TagParser.parseCompoundFully(
				"{id:\"minecraft:armor_stand\",Invisible:1b,Marker:1b,Small:1b,NoBasePlate:1b,NoGravity:1b,Silent:1b}"), level,
				new EntitySpawnRequest(EntitySpawnReason.LOAD, false), entity -> {
					entity.snapTo(x, y, z, player.getYRot(), 0.0F);
					entity.addTag(SEAT);
					level.addFreshEntity(entity);
					return entity;
				});
			if (stand != null) {
				player.startRiding(stand, true, true);
			}
		} catch (CommandSyntaxException e) {
			throw new IllegalStateException(e);
		}
	}
}
