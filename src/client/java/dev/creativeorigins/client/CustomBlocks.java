package dev.creativeorigins.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

/**
 * Origin Realms' blocks. The server's resource pack gives some vanilla block states new models, so placing one of its
 * blocks means setting that exact state and then keeping the game from changing it.
 */
public final class CustomBlocks {
	private record Custom(String mode, List<BlockState> states, List<String> tops, @Nullable Block block, boolean powered) {
	}

	private static Map<String, Custom> blocks;
	/** Every state that stands for one of the server's blocks, and the id it stands for. */
	private static final Map<BlockState, String> FROZEN = new HashMap<>();

	private CustomBlocks() {
	}

	private static synchronized Map<String, Custom> blocks() {
		if (blocks != null) {
			return blocks;
		}
		Map<String, Custom> loaded = new HashMap<>();
		try (Reader reader = new InputStreamReader(CustomBlocks.class.getResourceAsStream("/assets/creativeorigins/blocks.json"),
			StandardCharsets.UTF_8)) {
			for (var entry : JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
				JsonObject json = entry.getValue().getAsJsonObject();
				List<BlockState> states = new ArrayList<>();
				List<String> tops = new ArrayList<>();
				if (json.has("states")) {
					for (var state : json.getAsJsonArray("states")) {
						states.add(BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, state.getAsString(), false).blockState());
					}
				}
				if (json.has("tops")) {
					json.getAsJsonArray("tops").forEach(top -> tops.add(top.getAsString()));
				}
				Block block = json.has("block")
					? BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.parse(json.get("block").getAsString()))
					: null;
				loaded.put(entry.getKey(), new Custom(json.get("mode").getAsString(), states, tops, block, json.has("set")));
				for (BlockState state : states) {
					FROZEN.putIfAbsent(state, entry.getKey());
				}
			}
		} catch (IOException | CommandSyntaxException e) {
			LoggerFactory.getLogger("creativeorigins").error("Could not load the block list", e);
		}
		// The invisible strings under some furniture must stay as placed, also after a restart.
		for (String state : Furniture.stringStates()) {
			try {
				FROZEN.putIfAbsent(BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, state, false).blockState(), "");
			} catch (CommandSyntaxException e) {
				LoggerFactory.getLogger("creativeorigins").error("Unknown block state {}", state, e);
			}
		}
		// The blinking half of the prism crystal lantern.
		try {
			FROZEN.put(BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK,
				"minecraft:note_block[instrument=iron_xylophone,note=12,powered=false]", false).blockState(), "prism_crystal_lantern");
		} catch (CommandSyntaxException e) {
			LoggerFactory.getLogger("creativeorigins").error("Unknown lantern state", e);
		}
		blocks = loaded;
		return blocks;
	}

	/** True for a state in the pocket world that stands for a server block and so must stay as it is. */
	public static boolean isFrozen(BlockState state) {
		if (!Pocket.isActive()) {
			return false;
		}
		blocks();
		return FROZEN.containsKey(state);
	}

	/**
	 * A powered oak door or trapdoor with no redstone near it is a server block; with redstone beside it, it is a plain
	 * one that has to switch off again.
	 */
	public static boolean isFrozenDoor(BlockState state, Level level, BlockPos pos) {
		if (!Pocket.isActive() || !(state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock)
			|| !state.getValue(BlockStateProperties.POWERED) || level.hasNeighborSignal(pos)) {
			return false;
		}
		for (Direction direction : Direction.values()) {
			if (level.getBlockState(pos.relative(direction)).isSignalSource()) {
				return false;
			}
		}
		return true;
	}

	/** An ordinary note block in the creative world: one that stands for none of the server's blocks. */
	public static boolean isPlainNoteBlock(BlockState state) {
		return state.is(net.minecraft.world.level.block.Blocks.NOTE_BLOCK) && Pocket.isActive() && !isFrozen(state);
	}

	public static boolean isString(BlockState state) {
		return state.getBlock() instanceof net.minecraft.world.level.block.TripWireBlock && Pocket.isActive();
	}

	/** The prism crystal lantern switches between glowing steadily and blinking when it is clicked. */
	public static boolean toggle(BlockState state, Level level, BlockPos pos) {
		if (!isFrozen(state) || !"prism_crystal_lantern".equals(FROZEN.get(state))) {
			return false;
		}
		if (!level.isClientSide()) {
			int note = state.getValue(BlockStateProperties.NOTE);
			level.setBlock(pos, state.setValue(BlockStateProperties.NOTE, note == 11 ? 12 : 11), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			level.playSound(null, pos, net.minecraft.sounds.SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.4F, note == 11 ? 1.2F : 1.0F);
		}
		return true;
	}

	/** The server block a state stands for, or null for an ordinary block. */
	static @Nullable String idOf(BlockState state) {
		String id = isFrozen(state) ? FROZEN.get(state) : null;
		return id == null || id.isEmpty() ? null : id;
	}

	public static ItemStack itemFor(BlockState state, Level level) {
		String id = isFrozen(state) ? FROZEN.get(state) : null;
		CompoundTag template = id == null ? null : Catalog.template(Catalog.NAMESPACE + ":" + id);
		ItemStack stack = template == null ? null
			: Catalog.decode(level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), template);
		return stack == null ? ItemStack.EMPTY : stack;
	}

	/**
	 * Most of the server's blocks are restyled note blocks, which would all sound like wood; go by what the block is
	 * made of. Null leaves the vanilla block's own sound.
	 */
	public static net.minecraft.world.level.block.@Nullable SoundType soundOf(BlockState state) {
		if (!state.is(net.minecraft.world.level.block.Blocks.NOTE_BLOCK) || !isFrozen(state)) {
			return null;
		}
		String id = FROZEN.get(state);
		if (id.contains("bone_block")) {
			return SoundType.BONE_BLOCK;
		}
		if (id.matches(".*(plank|log|beam|basket|crate|barrel|lantern|bundle|shoji|table|box|mushroom).*")) {
			return SoundType.WOOD;
		}
		if (id.matches(".*(wool|sack).*")) {
			return SoundType.WOOL;
		}
		if (id.matches(".*(sand|silt)$")) {
			return SoundType.SAND;
		}
		if (id.matches(".*(dirt|loam|mud|grass|moss|grimoss)$")) {
			return SoundType.GRAVEL;
		}
		if (id.matches(".*(crystal|glass|_ice|icicle).*")) {
			return SoundType.GLASS;
		}
		if (id.matches(".*(copper|iron|gold|platinum|netherite|turbine|trap|repulsor).*")) {
			return SoundType.METAL;
		}
		return SoundType.STONE;
	}

	static Map<String, List<BlockState>> all() {
		Map<String, List<BlockState>> all = new java.util.TreeMap<>();
		blocks().forEach((id, custom) -> {
			if (!custom.states().isEmpty()) {
				all.put(id, custom.states());
			}
		});
		return all;
	}

	/** The paper and crystal lanterns light their surroundings, like the lantern they are named for. */
	public static boolean glows(BlockState state) {
		if (!state.is(net.minecraft.world.level.block.Blocks.NOTE_BLOCK) || !isFrozen(state)) {
			return false;
		}
		return FROZEN.get(state).endsWith("paper_lantern") || FROZEN.get(state).endsWith("crystal_lantern");
	}

	public static boolean isPaintingTable(BlockState state) {
		return isFrozen(state) && "painting_table".equals(FROZEN.get(state));
	}

	public static boolean isSalvagingTable(BlockState state) {
		return isFrozen(state) && "salvaging_table".equals(FROZEN.get(state));
	}

	/** Places the server block the held item stands for; null if it is not one. */
	public static @Nullable InteractionResult use(ItemStack stack, UseOnContext use) {
		if (!Pocket.isActive()) {
			return null;
		}
		String id = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getStringOr("creativeorigins_id", "");
		Custom custom = blocks().get(id.substring(id.indexOf(':') + 1));
		Player player = use.getPlayer();
		if (custom == null || player == null) {
			return null;
		}
		BlockPlaceContext context = new BlockPlaceContext(use);
		Level level = context.getLevel();
		if (custom.block != null) {
			if (!(custom.block.asItem() instanceof BlockItem item)) {
				return InteractionResult.FAIL;
			}
			InteractionResult result = item.place(context);
			BlockPos pos = context.getClickedPos();
			if (custom.powered) {
				for (BlockPos part : new BlockPos[] {pos, pos.above()}) {
					BlockState state = level.getBlockState(part);
					if (state.is(custom.block) && state.hasProperty(BlockStateProperties.POWERED)) {
						level.setBlock(part, state.setValue(BlockStateProperties.POWERED, true), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
					}
				}
			}
			return result;
		}
		BlockPos pos = context.getClickedPos();
		BlockState state = choose(custom, context.getClickedFace(), player.getDirection());
		boolean tall = custom.mode.equals("double");
		if (!context.canPlace() || !level.getWorldBorder().isWithinBounds(pos)
			|| !level.isUnobstructed(state, pos, CollisionContext.of(player))
			|| tall && !level.getBlockState(pos.above()).canBeReplaced()) {
			return InteractionResult.FAIL;
		}
		level.setBlock(pos, state, Block.UPDATE_ALL);
		if (tall) {
			level.setBlock(pos.above(), custom.states.get(1), Block.UPDATE_ALL);
		}
		SoundType sound = state.getSoundType();
		level.playSound(player, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 2.0F,
			sound.getPitch() * 0.8F);
		return InteractionResult.SUCCESS;
	}

	private static BlockState choose(Custom custom, Direction face, Direction looking) {
		if (custom.mode.equals("turn")) {
			// Listed north, east, south, west; the front faces the player.
			int turns = switch (looking.getOpposite()) {
				case EAST -> 1;
				case SOUTH -> 2;
				case WEST -> 3;
				default -> 0;
			};
			return custom.states.get(turns % custom.states.size());
		}
		if (custom.mode.equals("face")) {
			int exact = custom.tops.indexOf(face.getSerializedName());
			if (exact >= 0) {
				return custom.states.get(exact);
			}
			for (int i = 0; i < custom.tops.size(); i++) {
				Direction top = Direction.byName(custom.tops.get(i));
				if (top != null && top.getAxis() == face.getAxis()) {
					return custom.states.get(i);
				}
			}
		}
		return custom.states.getFirst();
	}
}
