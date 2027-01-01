package dev.creativeorigins.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What a visitor's game sends the host's: the clicks this mod handles itself, which vanilla knows nothing about.
 * Everything else (blocks, items, furniture) is ordinary Minecraft and needs no help.
 */
final class Net {
	private static final double REACH = 8.0;

	record Act(CompoundTag data) implements CustomPacketPayload {
		static final Type<Act> TYPE = new Type<>(Identifier.fromNamespaceAndPath("creativeorigins", "act"));
		static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(
			ByteBufCodecs.TRUSTED_COMPOUND_TAG, Act::data, Act::new);

		@Override
		public Type<Act> type() {
			return TYPE;
		}
	}

	/** The host telling a visitor their role, which the bar at the top shows. */
	record Told(String role) implements CustomPacketPayload {
		static final Type<Told> TYPE = new Type<>(Identifier.fromNamespaceAndPath("creativeorigins", "role"));
		static final StreamCodec<RegistryFriendlyByteBuf, Told> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Told::role, Told::new);

		@Override
		public Type<Told> type() {
			return TYPE;
		}
	}

	private Net() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Act.TYPE, Act.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Act.TYPE, (payload, context) ->
			context.server().execute(() -> receive(context.player(), payload.data())));
		PayloadTypeRegistry.clientboundPlay().register(Told.TYPE, Told.CODEC);
		ClientPlayNetworking.registerGlobalReceiver(Told.TYPE, (payload, context) -> Realm.told(payload.role()));
	}

	static void tell(ServerPlayer visitor, String role) {
		if (ServerPlayNetworking.canSend(visitor, Told.TYPE)) {
			ServerPlayNetworking.send(visitor, new Told(role));
		}
	}

	private static void send(String kind, CompoundTag data) {
		if (ClientPlayNetworking.canSend(Act.TYPE)) {
			data.putString("kind", kind);
			ClientPlayNetworking.send(new Act(data));
		}
	}

	/** A right-click ("use"), left-click ("attack") or pick-block ("pick") on whatever the crosshair is on. */
	static void click(String kind, Minecraft mc) {
		CompoundTag data = new CompoundTag();
		if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
			data.putLong("block", hit.getBlockPos().asLong());
			data.putInt("face", hit.getDirection().get3DDataValue());
			put(data, "at", hit.getLocation());
		} else if (mc.hitResult instanceof EntityHitResult hit) {
			data.putInt("entity", hit.getEntity().getId());
			put(data, "at", hit.getLocation());
		}
		send(kind, data);
	}

	static void drag(java.util.UUID statue, int joint, Vec3 target) {
		CompoundTag data = new CompoundTag();
		data.putString("statue", statue.toString());
		data.putInt("joint", joint);
		put(data, "at", target);
		send("drag", data);
	}

	static void wear(int part, net.minecraft.nbt.@Nullable Tag item, String origin) {
		CompoundTag data = new CompoundTag();
		data.putInt("part", part);
		data.putString("origin", origin);
		if (item != null) {
			data.put("item", item);
		}
		send("wear", data);
	}

	static void globalChat(boolean on) {
		CompoundTag data = new CompoundTag();
		data.putBoolean("on", on);
		send("chat", data);
	}

	static void spend() {
		send("spend", new CompoundTag());
	}

	static void paint(int part) {
		CompoundTag data = new CompoundTag();
		data.putInt("part", part);
		send("paint", data);
	}

	private static void put(CompoundTag data, String key, Vec3 at) {
		data.putDouble(key + "x", at.x);
		data.putDouble(key + "y", at.y);
		data.putDouble(key + "z", at.z);
	}

	private static Vec3 get(CompoundTag data, String key) {
		return new Vec3(data.getDoubleOr(key + "x", 0), data.getDoubleOr(key + "y", 0), data.getDoubleOr(key + "z", 0));
	}

	private static @Nullable HitResult hit(ServerPlayer player, CompoundTag data) {
		Vec3 at = get(data, "at");
		if (at.distanceTo(player.getEyePosition()) > REACH) {
			return null;
		}
		if (data.contains("block")) {
			return new BlockHitResult(at, Direction.from3DDataValue(data.getIntOr("face", 1)), BlockPos.of(data.getLongOr("block", 0)), false);
		}
		if (data.contains("entity")) {
			Entity entity = player.level().getEntity(data.getIntOr("entity", -1));
			return entity == null ? null : new EntityHitResult(entity, at);
		}
		return null;
	}

	private static void receive(ServerPlayer player, CompoundTag data) {
		// The person hosting never sends these; and only those who may build may change anything.
		if (Actor.isOwn(player)) {
			return;
		}
		String kind = data.getStringOr("kind", "");
		if (kind.equals("wear")) {
			Wardrobe.receive(player, data.getIntOr("part", -1), data.get("item"), data.getStringOr("origin", Wardrobe.FROM_COMMAND));
			return;
		}
		if (kind.equals("chat")) {
			String name = player.getGameProfile().name();
			boolean on = data.getBooleanOr("on", true);
			Minecraft.getInstance().schedule(() -> Realm.setGlobalChat(on, name));
			return;
		}
		if (kind.equals("spend")) {
			Wardrobe.spend(player);
			return;
		}
		if (kind.equals("paint")) {
			Wardrobe.openPaint(player, data.getIntOr("part", -1));
			return;
		}
		if (!player.mayBuild()) {
			player.sendOverlayMessage(net.minecraft.network.chat.Component.literal("You're only visiting this realm"));
			return;
		}
		if (kind.equals("drag")) {
			Vec3 at = get(data, "at");
			if (at.distanceTo(player.getEyePosition()) <= REACH * 2) {
				Statues.draggedBy(player, java.util.UUID.fromString(data.getStringOr("statue", "")), data.getIntOr("joint", 0), at);
			}
			return;
		}
		Actor actor = Actor.visitor(player, hit(player, data));
		switch (kind) {
			case "use" -> {
				if (!Statues.use(actor)) {
					Mannequins.use(actor);
				}
			}
			case "attack" -> {
				if (!Statues.attack(actor)) {
					Mannequins.attack(actor);
				}
			}
			case "pick" -> Picker.pick(actor);
			default -> {
			}
		}
	}
}
