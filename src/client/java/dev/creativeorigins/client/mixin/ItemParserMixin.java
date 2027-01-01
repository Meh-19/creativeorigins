package dev.creativeorigins.client.mixin;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import dev.creativeorigins.client.Catalog;
import java.util.concurrent.CompletableFuture;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.item.ItemInput;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets /give and friends take Origin Realms ids: each stands for a vanilla item with the server's data on it. */
@Mixin(ItemParser.class)
abstract class ItemParserMixin {
	@Shadow
	@Final
	private RegistryOps<Tag> registryOps;

	@Inject(method = "parse(Lcom/mojang/brigadier/StringReader;)Lnet/minecraft/commands/arguments/item/ItemInput;", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$originItem(StringReader reader, CallbackInfoReturnable<ItemInput> info) throws CommandSyntaxException {
		if (!reader.getRemaining().startsWith(Catalog.NAMESPACE + ":")) {
			return;
		}
		int start = reader.getCursor();
		while (reader.canRead() && Identifier.isAllowedInIdentifier(reader.peek())) {
			reader.skip();
		}
		CompoundTag template = Catalog.template(reader.getString().substring(start, reader.getCursor()));
		ItemStack stack = template == null ? null : Catalog.decode(this.registryOps, template);
		if (stack == null) {
			reader.setCursor(start);
			return;
		}
		// [components] after the id: let vanilla read them against the item underneath, then lay them over ours.
		if (reader.canRead() && reader.peek() == '[') {
			String base = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
			StringReader rest = new StringReader(base + reader.getRemaining());
			try {
				stack.applyComponents(((ItemParser)(Object)this).parse(rest).components());
			} catch (CommandSyntaxException e) {
				throw new SimpleCommandExceptionType(e.getRawMessage()).createWithContext(reader);
			}
			reader.setCursor(reader.getCursor() + rest.getCursor() - base.length());
		}
		info.setReturnValue(new ItemInput(BuiltInRegistries.ITEM.wrapAsHolder(stack.getItem()), stack.getComponentsPatch()));
	}

	@Inject(method = "fillSuggestions", at = @At("HEAD"), cancellable = true)
	private void creativeorigins$suggestOriginItems(SuggestionsBuilder builder, CallbackInfoReturnable<CompletableFuture<Suggestions>> info) {
		String typed = builder.getRemainingLowerCase();
		String prefix = Catalog.NAMESPACE + ":";
		if (!typed.isEmpty() && (prefix.startsWith(typed) || typed.startsWith(prefix) && !typed.contains("["))) {
			Catalog.suggestions(typed).forEach(builder::suggest);
			info.setReturnValue(builder.buildFuture());
		}
	}
}
