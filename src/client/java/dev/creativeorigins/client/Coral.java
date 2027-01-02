package dev.creativeorigins.client;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.BaseCoralPlantTypeBlock;
import net.minecraft.world.level.block.CoralBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Coral out of water stays alive on or beside dolomite, or once dolomite dust has been used on it. A dusted block is
 * remembered by a marker entity, which is saved with the world.
 */
public final class Coral {
	static final String DUSTED = "creativeorigins:dusted";

	private Coral() {
	}

	static boolean isLiving(BlockState state) {
		return (state.getBlock() instanceof CoralBlock || state.getBlock() instanceof BaseCoralPlantTypeBlock)
			&& !BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().startsWith("dead_");
	}

	/** True if this is coral that must not die here. */
	public static boolean kept(BlockState state, ServerLevel level, BlockPos pos) {
		if (!Pocket.isActive() || !isLiving(state)) {
			return false;
		}
		for (Direction side : Direction.values()) {
			if (side != Direction.UP) {
				String id = CustomBlocks.idOf(level.getBlockState(pos.relative(side)));
				if (id != null && id.contains("dolomite")) {
					return true;
				}
			}
		}
		return !markers(level, pos).isEmpty();
	}

	private static java.util.List<Entity> markers(ServerLevel level, BlockPos pos) {
		return level.getEntities((Entity)null, new AABB(pos), e -> e.entityTags().contains(DUSTED));
	}

	/** Dolomite dust used on a block of coral. */
	static void dust(ServerLevel level, BlockPos pos) {
		if (markers(level, pos).isEmpty()) {
			Entity marker = Furniture.spawn(level, "minecraft:marker", "Tags:[\"" + DUSTED + "\"]",
				pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
			if (marker != null) {
				marker.addTag(DUSTED);
			}
		}
		level.playSound(null, pos, SoundEvents.BONE_MEAL_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
		var dolomite = CustomBlocks.all().get("dolomite");
		if (dolomite != null) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, dolomite.getFirst()),
				pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.2, 0.1, 0.2, 0.0);
		}
	}
}
