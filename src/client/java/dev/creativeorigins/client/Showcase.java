package dev.creativeorigins.client;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * ".showcase blocks|furniture|balloons" lays every piece the mod knows out on a grid with its id above it, so they can
 * all be checked by walking past; ".showcase clear" takes it all away again.
 */
final class Showcase {
	private static final int PER_TICK = 6;
	private static final int ROW = 40;
	/** How far out the furniture rows reach, just inside the border. */
	private static final int EDGE = 240;
	private static final String LABEL = "cosl";
	private static final Deque<Runnable> QUEUE = new ArrayDeque<>();

	private Showcase() {
	}

	static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
			var command = Commands.literal("showcase");
			for (String what : List.of("blocks", "furniture", "balloons", "clear")) {
				command.then(Commands.literal(what).executes(context -> {
					ServerPlayer player = context.getSource().getPlayerOrException();
					if (Pocket.isActive()) {
						run(player, what);
					}
					return 1;
				}));
			}
			dispatcher.register(command);
		});
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
				for (int i = 0; i < PER_TICK && !QUEUE.isEmpty(); i++) {
					QUEUE.poll().run();
				}
			}
		});
	}

	private static void run(ServerPlayer player, String what) {
		ServerLevel level = player.level().getServer().overworld();
		int ground = level.getMinY() + 4;
		QUEUE.clear();
		switch (what) {
			case "blocks" -> blocks(level, player, ground);
			case "furniture" -> furniture(level, player, ground);
			case "balloons" -> balloons(level, player, ground);
			default -> clear(level, ground);
		}
		player.sendOverlayMessage(Component.literal(what.equals("clear") ? "Clearing the showcase" : "Laying out the " + what));
	}

	/** One column per block, holding each of its states from the ground up: the three axes of a log, say. */
	private static void blocks(ServerLevel level, ServerPlayer player, int ground) {
		int i = 0;
		for (Map.Entry<String, List<BlockState>> entry : CustomBlocks.all().entrySet()) {
			BlockPos pos = new BlockPos(-40 + 2 * (i % ROW), ground, -20 - 3 * (i / ROW));
			i++;
			List<BlockState> states = entry.getValue();
			QUEUE.add(() -> {
				for (int k = 0; k < states.size() && k < 6; k++) {
					level.setBlock(pos.above(k * 2), states.get(k), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				}
				label(level, entry.getKey(), pos.getX() + 0.5, pos.getY() + Math.min(states.size(), 6) * 2 - 0.6, pos.getZ() + 0.5);
			});
		}
		player.teleportTo(-40.5, ground, -15.5);
	}

	private static void furniture(ServerLevel level, ServerPlayer player, int ground) {
		// Laid out in rows across the whole border, each piece given room for its own size.
		int column = -EDGE;
		int row = 20;
		int depth = 0;
		for (Map.Entry<String, List<String>> entry : Furniture.variants().entrySet()) {
			String id = entry.getKey();
			var template = Catalog.template(Catalog.NAMESPACE + ":" + id);
			ItemStack stack = template == null ? null
				: Catalog.decode(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), template);
			if (stack == null) {
				continue;
			}
			for (String variant : entry.getValue()) {
				int[] size = Furniture.footprint(id, variant);
				int wide = Math.max(4, size[0] + 2);
				int deep = Math.max(5, size[1] + 3);
				if (column + wide > EDGE) {
					column = -EDGE;
					row += depth;
					depth = 0;
				}
				depth = Math.max(depth, deep);
				int x = column + wide / 2;
				int z = row;
				column += wide;
				QUEUE.add(() -> {
					BlockPos pos = new BlockPos(x, ground, z);
					Direction face = Direction.UP;
					if (variant.equals("ceiling")) {
						pos = pos.above(4);
						level.setBlock(pos.above(), Blocks.SMOOTH_STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
						face = Direction.DOWN;
					} else if (variant.equals("wall")) {
						for (int up = 0; up < 3; up++) {
							level.setBlock(pos.south().above(up), Blocks.SMOOTH_STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
						}
						pos = pos.above();
						face = Direction.NORTH;
					}
					Furniture.show(level, player, pos, face, stack, id, variant);
					label(level, variant.equals("main") || variant.equals("floor") ? id : id + " (" + variant + ")",
						x + 0.5, ground + 3.2, z + 0.5);
				});
			}
		}
		player.teleportTo(-EDGE + 0.5, ground, 14.5);
	}

	private static void balloons(ServerLevel level, ServerPlayer player, int ground) {
		int i = 0;
		for (Map.Entry<String, net.minecraft.nbt.CompoundTag> entry : Balloons.ids().entrySet()) {
			BlockPos pos = new BlockPos(-40 + 5 * (i % 16), ground, -120 - 6 * (i / 16));
			i++;
			ItemStack stack = Catalog.decode(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), entry.getValue());
			if (stack == null) {
				continue;
			}
			QUEUE.add(() -> {
				Mannequins.place(player, pos, 0.0F);
				label(level, entry.getKey(), pos.getX() + 0.5, pos.getY() + 4.5, pos.getZ() + 0.5);
			});
			QUEUE.add(() -> Mannequins.give(level, pos, stack));
		}
		player.teleportTo(-2.5, ground, -112.5);
	}

	/**
	 * Takes the showcase away. Pieces far from the player are only there once their chunk is loaded, so a few strips of
	 * chunks are loaded at a time, given a moment, cleared and let go.
	 */
	private static void clear(ServerLevel level, int ground) {
		for (int strip = -16; strip < 16; strip += 4) {
			List<int[]> chunks = new ArrayList<>();
			for (int x = strip; x < strip + 4; x++) {
				for (int z = -10; z < 16; z++) {
					chunks.add(new int[] {x, z});
				}
			}
			QUEUE.add(() -> chunks.forEach(c -> level.setChunkForced(c[0], c[1], true)));
			for (int wait = 0; wait < 30 * PER_TICK; wait++) {
				QUEUE.add(() -> {
				});
			}
			for (int[] chunk : chunks) {
				QUEUE.add(() -> {
					clearChunk(level, ground, chunk[0] * 16, chunk[1] * 16);
					level.setChunkForced(chunk[0], chunk[1], false);
				});
			}
		}
	}

	/** The ground around spawn is left alone: it is where people build. */
	private static boolean showcased(double x, double z) {
		return z >= 12 || z <= -14 && x >= -45 && x <= 50;
	}

	private static void clearChunk(ServerLevel level, int ground, int minX, int minZ) {
		AABB area = new AABB(minX, ground, minZ, minX + 16, ground + 16, minZ + 16);
		level.getEntities((Entity)null, area, e -> !(e instanceof Player) && showcased(e.getX(), e.getZ())).forEach(Entity::discard);
		for (BlockPos pos : BlockPos.betweenClosed(minX, ground, minZ, minX + 15, ground + 14, minZ + 15)) {
			if (showcased(pos.getX(), pos.getZ()) && !level.getBlockState(pos).isAir()) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
	}

	private static void label(ServerLevel level, String text, double x, double y, double z) {
		try {
			Entity entity = EntityType.loadEntityRecursive(TagParser.parseCompoundFully(
				"{id:\"minecraft:text_display\",billboard:\"center\",view_range:0.5f,text:" + StringTag.quoteAndEscape(text) + "}"),
				level, new EntitySpawnRequest(EntitySpawnReason.COMMAND, false), e -> {
					e.snapTo(x, y, z, 0.0F, 0.0F);
					e.addTag(LABEL);
					return e;
				});
			if (entity != null) {
				level.addFreshEntity(entity);
			}
		} catch (CommandSyntaxException e) {
			throw new IllegalStateException(e);
		}
	}
}
