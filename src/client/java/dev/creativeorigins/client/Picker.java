package dev.creativeorigins.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Pick block for the things that are not blocks underneath: mannequins, statues and furniture, which are displays over
 * barriers. Ordinary and custom blocks are left to vanilla.
 */
public final class Picker {
	private Picker() {
	}

	/** True if the pick was taken care of here. */
	public static boolean pick(Minecraft mc) {
		if (!Pocket.isActive() || mc.player == null || mc.level == null) {
			return false;
		}
		boolean mine = pick(Actor.of(mc));
		// Only the host knows what a piece of furniture was, so a visitor asks.
		if (mine && Pocket.isVisiting()) {
			Net.click("pick", mc);
		}
		return mine;
	}

	static boolean pick(Actor actor) {
		if (!Pocket.isActive() || actor.player() == null || actor.level() == null || !actor.player().isCreative()) {
			return false;
		}
		Mannequins.Aim aim = Mannequins.lookingAt(actor);
		if (aim != null) {
			// What it wears there picks as its cosmetic token; a bare spot picks the mannequin.
			var body = aim.mannequin().body().getUUID();
			give(actor, player -> {
				ItemStack worn = player.level().getEntity(body) instanceof net.minecraft.world.entity.Display.ItemDisplay found
					? new Mannequins.Mannequin(found).item(aim.part()) : ItemStack.EMPTY;
				return worn.isEmpty() ? Catalog.stack(player.registryAccess(), Catalog.NAMESPACE + ":mannequin")
					: CosmeticTokens.token(player.registryAccess(), worn);
			});
			return true;
		}
		Statues.Aim statue = Statues.lookingAt(actor);
		if (statue != null) {
			// The stone is kept on the anchor's tags, which only the pocket server has.
			var anchor = statue.statue().anchor().getUUID();
			give(actor, player -> player.level().getEntity(anchor) instanceof net.minecraft.world.entity.Display.ItemDisplay found
				? Statues.item(new Statues.Statue(found).stone()) : ItemStack.EMPTY);
			return true;
		}
		if (actor.hit() instanceof EntityHitResult hit) {
			int entity = hit.getEntity().getId();
			give(actor, player -> Furniture.picked(player.level(), player.level().getEntity(entity)));
			return true;
		}
		if (actor.hit() instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
			&& (actor.level().getBlockState(hit.getBlockPos()).is(Blocks.BARRIER)
				|| actor.level().getBlockState(hit.getBlockPos()).is(Blocks.LIGHT))) {
			BlockPos pos = hit.getBlockPos();
			// A barrier with no furniture on it picks as a barrier, as it always does.
			give(actor, player -> {
				// A mannequin's stand is two barriers.
				if (!Mannequins.bodies(player.level(), new net.minecraft.world.phys.AABB(pos).inflate(-0.2, 2.0, -0.2)).isEmpty()) {
					return Catalog.stack(player.registryAccess(), Catalog.NAMESPACE + ":mannequin");
				}
				ItemStack found = Furniture.picked(player.level(), pos);
				return found.isEmpty() ? new ItemStack(player.level().getBlockState(pos).getBlock()) : found;
			});
			return true;
		}
		return false;
	}

	private static void give(Actor actor, java.util.function.Function<ServerPlayer, ItemStack> item) {
		actor.onServer(player -> {
			ItemStack stack = item.apply(player);
			if (stack != null && !stack.isEmpty()) {
				((dev.creativeorigins.client.mixin.PickItemAccessor)player.connection).creativeorigins$pick(stack);
			}
		});
	}
}
