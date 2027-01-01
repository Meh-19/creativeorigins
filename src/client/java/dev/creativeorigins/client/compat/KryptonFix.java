package dev.creativeorigins.client.compat;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.SortedSet;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.ext.Extensions;
import org.spongepowered.asm.mixin.transformer.ext.IExtension;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;

/**
 * Krypton and e4mc both rewrite the same line of the login code, and with both installed nobody can join any world you
 * host, yourself included: you are thrown out of your own creative realm. e4mc is what lets friends visit, so Krypton's
 * change to that one line (a faster cipher for hosting) is left out. The rest of Krypton works as before.
 */
public final class KryptonFix implements IMixinConfigPlugin {
	private static final String CLASH = "shared.network.pipeline.encryption.ServerLoginPacketListenerImplMixin";

	@Override
	public void onLoad(String mixinPackage) {
		if (FabricLoader.getInstance().isModLoaded("krypton") && FabricLoader.getInstance().isModLoaded("e4mc")) {
			leaveOut(CLASH);
		}
	}

	@SuppressWarnings("unchecked")
	private static void leaveOut(String ending) {
		try {
			Extensions extensions = (Extensions)((IMixinTransformer)MixinEnvironment.getCurrentEnvironment().getActiveTransformer()).getExtensions();
			IExtension remover = new IExtension() {
				@Override
				public boolean checkActive(MixinEnvironment environment) {
					return true;
				}

				@Override
				public void preApply(ITargetClassContext context) {
					try {
						Field field = context.getClass().getDeclaredField("mixins");
						field.setAccessible(true);
						if (((SortedSet<IMixinInfo>)field.get(context)).removeIf(mixin -> mixin.getClassName().endsWith(ending))) {
							LoggerFactory.getLogger("creativeorigins").info("Left out {} so that worlds can be joined", ending);
						}
					} catch (ReflectiveOperationException e) {
						LoggerFactory.getLogger("creativeorigins").error("Could not leave out {}", ending, e);
					}
				}

				@Override
				public void postApply(ITargetClassContext context) {
				}

				@Override
				public void export(MixinEnvironment environment, String name, boolean force, ClassNode node) {
				}
			};
			extensions.add(remover);
			// The list in use was chosen before this was added.
			Field active = Extensions.class.getDeclaredField("activeExtensions");
			active.setAccessible(true);
			List<IExtension> now = new ArrayList<>((List<IExtension>)active.get(extensions));
			now.add(remover);
			active.set(extensions, now);
		} catch (ReflectiveOperationException | ClassCastException e) {
			LoggerFactory.getLogger("creativeorigins").error("Could not get around the Krypton clash; remove Krypton to host", e);
		}
	}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		return true;
	}

	@Override
	public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
	}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
	}

	@Override
	public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
	}
}
