package com.zst4d.scme.mixin;

import com.zst4d.scme.config.ScmeConfig;
import com.zst4d.scme.scheduling.InFlightWindow;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Caps the chunk sorter's {@code maxTasks} in {@link ChunkMap} to the
 * hardware-aware {@link InFlightWindow} budget.
 */
@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {

    @ModifyArg(
            method = "<init>",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ChunkTaskPriorityQueueSorter;<init>(Ljava/util/List;Ljava/util/concurrent/Executor;I)V"
            ),
            index = 2
    )
    private int scme$capChunkSorterMaxTasks(int vanillaMaxTasks) {
        return InFlightWindow.maxTasks(ScmeConfig.resolved());
    }
}
