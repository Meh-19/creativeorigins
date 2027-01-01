package dev.creativeorigins.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.creativeorigins.client.Pocket;
import dev.creativeorigins.client.PocketCommands;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Tab completion for server commands and emojis comes from the server. */
@Mixin(CommandSuggestions.class)
public class CommandSuggestionsMixin {
	@Shadow @Final private EditBox input;

	@WrapMethod(method = "updateCommandInfo")
	private void creativeorigins$fromServer(Operation<Void> original) {
		Pocket.addRealmCommand();
		if (Pocket.isActive() && !PocketCommands.completesLocally(this.input.getValue())) {
			Pocket.withServerWorld(() -> original.call());
		} else {
			original.call();
		}
	}
}
