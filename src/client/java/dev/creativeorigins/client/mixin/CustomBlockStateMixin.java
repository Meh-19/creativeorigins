package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.CustomBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SmallDripleafBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps the server's blocks from growing, decaying, falling off or retuning into the vanilla blocks under them. */
@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class CustomBlockStateMixin {
	private BlockState creativeorigins$self() {
		return (BlockState)(Object)this;
	}

	@Inject(method = "getLightEmission", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$glow(CallbackInfoReturnable<Integer> info) {
		if (CustomBlocks.glows(this.creativeorigins$self())) {
			info.setReturnValue(15);
		}
	}

	@Inject(method = "getSoundType", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$sound(CallbackInfoReturnable<net.minecraft.world.level.block.SoundType> info) {
		net.minecraft.world.level.block.SoundType sound = CustomBlocks.soundOf(this.creativeorigins$self());
		if (sound != null) {
			info.setReturnValue(sound);
		}
	}

	@Inject(method = "handleNeighborChanged", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$ignoreNeighbours(Level level, BlockPos pos, Block block, Orientation orientation, boolean movedByPiston,
		CallbackInfo info) {
		BlockState self = this.creativeorigins$self();
		if (CustomBlocks.isPlainNoteBlock(self)) {
			dev.creativeorigins.client.NoteBlocks.signal(level, pos, self);
			info.cancel();
		} else if (CustomBlocks.isOakDoor(self)) {
			CustomBlocks.doorSignal(level, pos, self);
			info.cancel();
		} else if (CustomBlocks.isFrozen(self)) {
			info.cancel();
		}
	}

	@Inject(method = "updateShape", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$keepShape(LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
		BlockPos neighbourPos, BlockState neighbour, RandomSource random, CallbackInfoReturnable<BlockState> info) {
		BlockState self = this.creativeorigins$self();
		if (CustomBlocks.isPlainNoteBlock(self) || CustomBlocks.isString(self)) {
			info.setReturnValue(self);
			return;
		}
		// A two-tall plant still has to go when its other half does.
		if (CustomBlocks.isFrozen(self) && !(self.getBlock() instanceof SmallDripleafBlock && neighbour.isAir())) {
			info.setReturnValue(self);
		}
	}

	@Inject(method = "canSurvive", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$stay(LevelReader level, BlockPos pos, CallbackInfoReturnable<Boolean> info) {
		if (CustomBlocks.isFrozen(this.creativeorigins$self())) {
			info.setReturnValue(true);
		}
	}

	@Inject(method = {"tick", "randomTick"}, at = @At("HEAD"), cancellable = true)
	private void creativeorigins$noTicks(ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo info) {
		if (CustomBlocks.isFrozen(this.creativeorigins$self())
			|| dev.creativeorigins.client.Coral.kept(this.creativeorigins$self(), level, pos)) {
			info.cancel();
		}
	}

	/** Walking through the server's plants and strings must not change how they look. */
	@Inject(method = "entityInside", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$untouched(Level level, BlockPos pos, net.minecraft.world.entity.Entity entity,
		net.minecraft.world.entity.InsideBlockEffectApplier effects, boolean precise, CallbackInfo info) {
		BlockState self = this.creativeorigins$self();
		// String strung between tripwire hooks still trips them.
		boolean loose = CustomBlocks.isString(self) && !self.getValue(net.minecraft.world.level.block.TripWireBlock.ATTACHED);
		if (loose || CustomBlocks.isFrozen(self)) {
			info.cancel();
		}
	}

	@Inject(method = "useWithoutItem", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$noTuning(Level level, Player player, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> info) {
		BlockState self = this.creativeorigins$self();
		if (CustomBlocks.isPaintingTable(self)) {
			if (player instanceof net.minecraft.server.level.ServerPlayer server) {
				dev.creativeorigins.client.PaintingTable.open(server);
			}
			info.setReturnValue(InteractionResult.SUCCESS);
		} else if (CustomBlocks.isSalvagingTable(self)) {
			if (player instanceof net.minecraft.server.level.ServerPlayer server) {
				dev.creativeorigins.client.SalvagingTable.open(server);
			}
			info.setReturnValue(InteractionResult.SUCCESS);
		} else if (CustomBlocks.toggle(self, level, hit.getBlockPos())) {
			info.setReturnValue(InteractionResult.SUCCESS);
		} else if (CustomBlocks.isFrozen(self)) {
			info.setReturnValue(InteractionResult.PASS);
		} else if (CustomBlocks.isPlainNoteBlock(self)) {
			dev.creativeorigins.client.NoteBlocks.tune(level, hit.getBlockPos());
			info.setReturnValue(InteractionResult.SUCCESS);
		}
	}

	@Inject(method = "getCloneItemStack", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$pickBlock(LevelReader level, BlockPos pos, boolean includeData, CallbackInfoReturnable<ItemStack> info) {
		if (level instanceof Level world) {
			ItemStack stack = CustomBlocks.itemFor(CustomBlocks.plantAt(this.creativeorigins$self(), level, pos), world);
			if (!stack.isEmpty()) {
				info.setReturnValue(stack);
			}
		}
	}
}
