package dev.creativeorigins.client;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

/**
 * Writes down when keys and mouse buttons go down and up, with the clock time, so that a gesture in a replay can be
 * matched to what started and ended it. Keys pressed while a screen is open are left out, so nothing typed in chat or
 * on a sign is ever kept.
 */
public final class InputLog {
	private static @Nullable Writer out;
	private static @Nullable Path file;

	private InputLog() {
	}

	public static void toggle() {
		if (out == null) {
			start();
		} else {
			stop();
		}
	}

	static void start() {
		if (out != null) {
			return;
		}
		Path folder = FabricLoader.getInstance().getConfigDir().resolve("creativeorigins/inputs");
		file = folder.resolve("inputs-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".jsonl");
		try {
			Files.createDirectories(folder);
			out = Files.newBufferedWriter(file, StandardCharsets.UTF_8);
			tell("Recording key and mouse presses. Nothing typed in chat or other screens is kept.");
		} catch (IOException e) {
			LoggerFactory.getLogger("creativeorigins").error("Could not start the input log", e);
			tell("Could not start the key recording. See the game log.");
		}
	}

	static void stop() {
		if (out == null) {
			return;
		}
		try {
			out.close();
		} catch (IOException e) {
			LoggerFactory.getLogger("creativeorigins").error("Could not close the input log", e);
		}
		out = null;
		tell("Key recording stopped. Saved in " + file);
	}

	public static void key(int action, KeyEvent event) {
		// 2 is the key repeating while held.
		if (out == null || action == 2 || Minecraft.getInstance().gui.screen() != null) {
			return;
		}
		write("key", InputConstants.getKey(event).getName(), action);
	}

	public static void mouse(MouseButtonInfo button, int action) {
		if (out != null) {
			write("mouse", InputConstants.Type.MOUSE.getOrCreate(button.button()).getName(), action);
		}
	}

	private static void write(String device, String button, int action) {
		Minecraft mc = Minecraft.getInstance();
		JsonObject line = new JsonObject();
		line.addProperty("time", System.currentTimeMillis());
		line.addProperty("tick", mc.level == null ? null : mc.level.getGameTime());
		line.addProperty("device", device);
		line.addProperty("button", button);
		line.addProperty("action", action == 0 ? "release" : "press");
		line.addProperty("screen", mc.gui.screen() == null ? null : mc.gui.screen().getTitle().getString());
		line.addProperty("sneaking", mc.player != null && mc.player.isShiftKeyDown());
		try {
			out.write(line + "\n");
			out.flush();
		} catch (IOException e) {
			LoggerFactory.getLogger("creativeorigins").error("Could not write the input log", e);
			stop();
		}
	}

	private static void tell(String message) {
		Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(Component.literal("[Recorder] " + message));
	}
}
