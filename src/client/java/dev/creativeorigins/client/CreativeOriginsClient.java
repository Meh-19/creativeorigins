package dev.creativeorigins.client;

import dev.creativeorigins.client.update.Update;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

public class CreativeOriginsClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		Showcase.register();
		Catalog.register();
		Furniture.register();
		Seats.register();
		Extras.register();
		SharedInventory.register();
		ItemIds.register();
		Net.register();
		Nametags.register();
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(Wardrobe::serverTick);
		SharedContent.register();
		Realm.register();
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			// A server, not a creative world of yours.
			if (client.getSingleplayerServer() == null) {
				client.execute(Update::joinedServer);
			}
		});
		// Origin Realms shows no block outline on a mannequin, only the popup.
		LevelRenderEvents.BEFORE_BLOCK_OUTLINE.register((context, outline) -> !MannequinInput.aiming());
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("creativeorigins", "cosmetic_popup"), CosmeticPopup::draw);
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("creativeorigins", "main"));
		KeyMapping toggle = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.creativeorigins.toggle", InputConstants.KEY_O, category));
		KeyMapping record = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.creativeorigins.record", InputConstants.KEY_K, category));
		KeyMapping mark = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.creativeorigins.mark", InputConstants.KEY_J, category));
		KeyMapping inputs = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.creativeorigins.inputs", InputConstants.KEY_SEMICOLON, category));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (inputs.consumeClick()) {
				InputLog.toggle();
			}
			while (toggle.consumeClick()) {
				Pocket.toggle();
			}
			while (record.consumeClick()) {
				Recorder.toggle();
			}
			while (mark.consumeClick()) {
				Recorder.mark("");
			}
			Pocket.tick();
			Realm.tick(client);
			Balloons.tick(client);
			Wardrobe.tick(client);
			Enhanced.keep();
			Statues.tick(client);
			Recorder.tick();
		});
	}
}
