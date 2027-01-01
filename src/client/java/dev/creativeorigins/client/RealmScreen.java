package dev.creativeorigins.client;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import org.jspecify.annotations.Nullable;

/**
 * /creative realm members, drawn with the server pack's own "My Realm" access screens. Every picture is 256 square and
 * positions below are measured on it.
 */
final class RealmScreen extends Screen {
	private static final String[] TABS = {"In your realm", "Realm access", "Banned members"};
	private static final String[] BACKGROUNDS = {"background_in_realm", "background_members", "background_banned"};
	private static final int PER_PAGE = 27;

	private int tab;
	private int page;
	/** The player whose popup is open. */
	private @Nullable String chosen;

	RealmScreen() {
		super(Component.literal("My Realm"));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private int originX() {
		return this.width / 2 - 88;
	}

	private int originY() {
		return this.height / 2 - 92;
	}

	private List<String> names() {
		return switch (this.tab) {
			case 0 -> Realm.present();
			case 1 -> Realm.members();
			default -> Realm.banned();
		};
	}

	private void picture(GuiGraphicsExtractor graphics, String name) {
		graphics.blit(RenderPipelines.GUI_TEXTURED, Identifier.withDefaultNamespace("textures/custom_ui/menus/realms/access/" + name + ".png"),
			originX(), originY(), 0.0F, 0.0F, 256, 256, 256, 256);
	}

	private boolean over(double mouseX, double mouseY, int x0, int y0, int x1, int y1) {
		double x = mouseX - originX();
		double y = mouseY - originY();
		return x >= x0 && x < x1 && y >= y0 && y < y1;
	}

	private boolean isMember(String name) {
		return Realm.members().stream().anyMatch(name::equalsIgnoreCase);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		picture(graphics, BACKGROUNDS[this.tab]);
		Minecraft mc = Minecraft.getInstance();
		List<String> names = names();
		this.page = Math.max(0, Math.min(this.page, (names.size() - 1) / PER_PAGE));
		String hover = null;
		for (int i = 0; i < PER_PAGE && this.page * PER_PAGE + i < names.size(); i++) {
			String name = names.get(this.page * PER_PAGE + i);
			int x = 8 + 18 * (i % 9);
			int y = 78 + 18 * (i / 9);
			graphics.item(Heads.of(name), originX() + x, originY() + y);
			if (this.chosen == null && over(mouseX, mouseY, x, y, x + 16, y + 16)) {
				String role = name.equalsIgnoreCase(mc.getUser().getName()) ? (Pocket.isVisiting() ? "You" : "Owner")
					: Pocket.isVisiting() ? "" : Realm.isBanned(name) ? "Banned"
					: switch (Realm.role(name)) {
						case TRUSTED -> "Trusted";
						case RESIDENT -> "Resident";
						default -> "Visitor";
					};
				hover = role.isEmpty() ? name : name + " - " + role;
			}
		}
		if (this.chosen == null) {
			for (int i = 0; i < TABS.length; i++) {
				if (over(mouseX, mouseY, 9 + 35 * i, 45, 44 + 35 * i, 61)) {
					hover = TABS[i];
				}
			}
		} else {
			boolean member = isMember(this.chosen);
			picture(graphics, member ? "edit_member/background" : "edit_player/background");
			if (member) {
				// Lights up the role they have.
				picture(graphics, Realm.role(this.chosen) == Realm.Role.TRUSTED ? "edit_member/role_trusted" : "edit_member/role_resident");
			}
			graphics.text(this.font, this.chosen, originX() + 88 - this.font.width(this.chosen) / 2, originY() + (member ? 130 : 116),
				0xFF404040, false);
			if (over(mouseX, mouseY, 62, 78, 78, 94)) {
				hover = "Remove from realm";
			} else if (over(mouseX, mouseY, 98, 78, 114, 94)) {
				hover = Realm.isBanned(this.chosen) ? "Unban" : "Ban";
			}
		}
		if (hover != null) {
			graphics.setTooltipForNextFrame(Component.literal(hover), mouseX, mouseY);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		double x = event.x();
		double y = event.y();
		if (this.chosen != null) {
			String name = this.chosen;
			if (over(x, y, 133, 58, 151, 75)) {
				click();
				this.chosen = null;
			} else if (over(x, y, 62, 78, 78, 94)) {
				click();
				Realm.kick(name);
				this.chosen = null;
			} else if (over(x, y, 98, 78, 114, 94)) {
				click();
				if (Realm.isBanned(name)) {
					Realm.unban(name);
				} else {
					Realm.ban(name);
				}
				this.chosen = null;
			} else if (isMember(name) && over(x, y, 62, 96, 114, 111)) {
				click();
				Realm.setRole(name, Realm.Role.TRUSTED);
			} else if (isMember(name) && over(x, y, 62, 111, 114, 126)) {
				click();
				Realm.setRole(name, Realm.Role.RESIDENT);
			} else if (!isMember(name) && !Realm.isBanned(name) && over(x, y, 62, 96, 114, 111)) {
				click();
				Realm.command("/creative realm invite " + name);
				this.chosen = null;
			}
			return true;
		}
		if (over(x, y, 8, 20, 24, 36)) {
			click();
			onClose();
			return true;
		}
		for (int i = 0; i < TABS.length; i++) {
			if (over(x, y, 9 + 35 * i, 45, 44 + 35 * i, 61)) {
				click();
				this.tab = i;
				this.page = 0;
				return true;
			}
		}
		if (over(x, y, 8, 146, 41, 161) || over(x, y, 99, 146, 131, 161)) {
			click();
			this.page += over(x, y, 8, 146, 41, 161) ? -1 : 1;
			return true;
		}
		List<String> names = names();
		for (int i = 0; i < PER_PAGE && this.page * PER_PAGE + i < names.size(); i++) {
			int left = 8 + 18 * (i % 9);
			int top = 78 + 18 * (i / 9);
			String name = names.get(this.page * PER_PAGE + i);
			// Only the owner manages the realm, and not themselves.
			if (over(x, y, left, top, left + 16, top + 16) && !Pocket.isVisiting()
				&& !name.equalsIgnoreCase(Minecraft.getInstance().getUser().getName())) {
				click();
				this.chosen = name;
				return true;
			}
		}
		return super.mouseClicked(event, doubled);
	}

	private void click() {
		this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
	}
}
