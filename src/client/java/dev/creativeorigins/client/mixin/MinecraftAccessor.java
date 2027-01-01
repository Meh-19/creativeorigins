package dev.creativeorigins.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Minecraft.class)
public interface MinecraftAccessor {
	@Invoker("updateLevelInEngines")
	void creativeorigins$updateLevelInEngines(@Nullable ClientLevel level);

	@org.spongepowered.asm.mixin.Mutable
	@org.spongepowered.asm.mixin.gen.Accessor("levelSource")
	void creativeorigins$setLevelSource(net.minecraft.world.level.storage.LevelStorageSource source);
}
