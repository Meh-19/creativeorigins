package dev.creativeorigins.client;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import org.jspecify.annotations.Nullable;

/** The items and blocks that do something: darts, dolomite dust, Echo Glass and the ATM. */
public final class Extras {
	private static final SoundEvent ATM = SoundEvent.createVariableRangeEvent(
		Identifier.withDefaultNamespace("custom.soundeffect.atm.ambient"));

	private Extras() {
	}

	static void register() {
		UseItemCallback.EVENT.register((player, level, hand) -> {
			ItemStack held = player.getItemInHand(hand);
			if (!Pocket.isActive() || !ItemTags.id(held).equals("dart_shooter")) {
				return InteractionResult.PASS;
			}
			if (level instanceof ServerLevel server) {
				Darts.shoot(server, player, held);
			}
			return InteractionResult.SUCCESS;
		});
		UseItemCallback.EVENT.register((player, level, hand) -> {
			InteractionResult placed = Pocket.isActive() ? CustomBlocks.onWater(player.getItemInHand(hand), player, level) : null;
			return placed == null ? InteractionResult.PASS : placed;
		});
		net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (Pocket.isActive() && level instanceof ServerLevel) {
				CustomBlocks.broken(level, pos, state);
			}
		});
		ServerTickEvents.END_LEVEL_TICK.register(Extras::tick);
		ClientTickEvents.END_CLIENT_TICK.register(EchoGlass::clientTick);
	}

	/** In the creative world, with ambrosium in either hand. */
	public static boolean holdingAmbrosium() {
		var player = net.minecraft.client.Minecraft.getInstance().player;
		return Pocket.isActive() && player != null
			&& (ItemTags.id(player.getMainHandItem()).equals("ambrosium") || ItemTags.id(player.getOffhandItem()).equals("ambrosium"));
	}

	/** An item used on a block; null if it is none of these. */
	public static @Nullable InteractionResult use(ItemStack stack, UseOnContext context) {
		Player player = context.getPlayer();
		if (!Pocket.isActive() || player == null) {
			return null;
		}
		String id = ItemTags.id(stack);
		BlockPos pos = context.getClickedPos();
		if (id.equals(EchoGlass.ID)) {
			return EchoGlass.place(stack, context);
		}
		if (id.equals("ambrosium")) {
			return Ambrosium.place(stack, context);
		}
		if ((stack.is(net.minecraft.tags.ItemTags.AXES) || id.endsWith("_axe")) && CustomBlocks.strip(context.getLevel(), pos, player)) {
			return InteractionResult.SUCCESS;
		}
		if (id.equals("dolomite_dust") && Coral.isLiving(context.getLevel().getBlockState(pos))) {
			if (context.getLevel() instanceof ServerLevel level) {
				Coral.dust(level, pos);
				stack.consume(1, player);
			}
			return InteractionResult.SUCCESS;
		}
		return null;
	}

	private static void tick(ServerLevel level) {
		if (!Pocket.isActive()) {
			return;
		}
		Darts.tick(level);
		long time = level.getGameTime();
		if (time % 5 != 0) {
			return;
		}
		// A copy: taking an entity out while walking the world's own list breaks the walk.
		List<Entity> entities = new ArrayList<>();
		level.getAllEntities().forEach(entities::add);
		for (Entity entity : entities) {
			if (entity.entityTags().isEmpty()) {
				continue;
			}
			EchoGlass.tidy(level, entity);
			Darts.tidy(entity);
			if (entity.entityTags().contains(Coral.DUSTED) && !Coral.isLiving(level.getBlockState(entity.blockPosition()))) {
				entity.discard();
			}
			// The ATM hums every four and a quarter seconds. One of its two parts speaks for it.
			if (time % Atm.LOOP == 0 && entity instanceof Display.ItemDisplay display
				&& entity.entityTags().contains(Furniture.KIND + "atm_machine") && Cosmetics.model(display.getSlot(0).get()) == 1050) {
				level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), ATM, SoundSource.BLOCKS, 0.1F, 0.2F);
			}
		}
	}
}
