package dev.creativeorigins.client.mixin;

import com.mojang.math.Transformation;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Display.class)
public interface DisplayAccessor {
	@Invoker("setTransformation")
	void creativeorigins$setTransformation(Transformation transformation);

	@Accessor("DATA_POS_ROT_INTERPOLATION_DURATION_ID")
	static EntityDataAccessor<Integer> creativeorigins$moveDuration() {
		throw new AssertionError();
	}

	@Accessor("DATA_VIEW_RANGE_ID")
	static EntityDataAccessor<Float> creativeorigins$viewRange() {
		throw new AssertionError();
	}

	@Accessor("DATA_TRANSFORMATION_INTERPOLATION_START_DELTA_TICKS_ID")
	static EntityDataAccessor<Integer> creativeorigins$interpolationStart() {
		throw new AssertionError();
	}
}
