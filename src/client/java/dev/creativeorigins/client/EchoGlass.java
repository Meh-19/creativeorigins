package dev.creativeorigins.client;

import dev.creativeorigins.client.mixin.DisplayAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * Echo Glass is an invisible block that shows itself only to someone holding Echo Glass. Each one is a barrier with an
 * item display which every player's own game shows or hides, so one player holding it reveals nothing to the others.
 */
final class EchoGlass {
	static final String ID = "echo_glass";
	private static final String TAG = "creativeorigins:echo_glass";

	private EchoGlass() {
	}

	static InteractionResult place(ItemStack stack, UseOnContext use) {
		BlockPlaceContext context = new BlockPlaceContext(use);
		if (!context.canPlace()) {
			return InteractionResult.FAIL;
		}
		if (!(context.getLevel() instanceof ServerLevel level)) {
			return InteractionResult.SUCCESS;
		}
		BlockPos pos = context.getClickedPos();
		level.setBlock(pos, Blocks.BARRIER.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		Entity entity = Furniture.spawn(level, "minecraft:item_display",
			"view_range:0f,brightness:{sky:15,block:15}", pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
		if (entity != null) {
			entity.getSlot(0).set(stack.copyWithCount(1));
			entity.addTag(TAG);
			// So that picking the block gives Echo Glass back.
			entity.addTag(Furniture.CELL + pos.getX() + "," + pos.getY() + "," + pos.getZ());
			entity.addTag(Furniture.KIND + ID);
		}
		level.playSound(null, pos, SoundEvents.GLASS_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
		return InteractionResult.SUCCESS;
	}

	/** Clears away the display of a block that has been broken. */
	static void tidy(ServerLevel level, Entity entity) {
		if (entity.entityTags().contains(TAG) && !level.getBlockState(entity.blockPosition()).is(Blocks.BARRIER)) {
			level.playSound(null, entity.blockPosition(), SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 1.0F, 1.0F);
			entity.discard();
		}
	}

	static void clientTick(Minecraft client) {
		if (client.level == null || client.player == null || !Pocket.isActive()) {
			return;
		}
		boolean holding = false;
		for (InteractionHand hand : InteractionHand.values()) {
			holding |= ItemTags.id(client.player.getItemInHand(hand)).equals(ID);
		}
		float range = holding ? 1.0F : 0.0F;
		for (Entity entity : client.level.entitiesForRendering()) {
			if (entity instanceof Display.ItemDisplay display && ItemTags.id(display.getSlot(0).get()).equals(ID)
				&& display.getEntityData().get(DisplayAccessor.creativeorigins$viewRange()) != range) {
				display.getEntityData().set(DisplayAccessor.creativeorigins$viewRange(), range);
			}
		}
	}
}
