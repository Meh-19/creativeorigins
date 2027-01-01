package dev.creativeorigins.client;

import net.minecraft.client.Minecraft;

/** The mouse hooks the mannequin and statue need. A visitor's click is also passed to the host, who does the work. */
public final class MannequinInput {
	private MannequinInput() {
	}

	public static boolean use() {
		Minecraft mc = Minecraft.getInstance();
		if (!Pocket.isActive() || mc.player == null || mc.level == null) {
			return false;
		}
		Actor actor = Actor.of(mc);
		boolean mine = Statues.use(actor) || Mannequins.use(actor);
		if (mine && Pocket.isVisiting()) {
			Net.click("use", mc);
		}
		return mine;
	}

	public static boolean attack() {
		Minecraft mc = Minecraft.getInstance();
		if (!Pocket.isActive() || mc.player == null || mc.level == null) {
			return false;
		}
		Actor actor = Actor.of(mc);
		boolean mine = Statues.attack(actor) || Mannequins.attack(actor);
		if (mine && Pocket.isVisiting()) {
			Net.click("attack", mc);
		}
		return mine;
	}

	public static boolean aiming() {
		return Mannequins.lookingAt(Minecraft.getInstance()) != null || Statues.lookingAt(Minecraft.getInstance()) != null;
	}
}
