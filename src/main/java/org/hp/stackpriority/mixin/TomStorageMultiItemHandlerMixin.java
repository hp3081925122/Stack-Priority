package org.hp.stackpriority.mixin;

import com.tom.storagemod.util.IProxy;
import com.tom.storagemod.util.MultiItemHandler;
import com.tom.storagemod.util.Priority;
import net.minecraftforge.items.IItemHandler;
import org.hp.stackpriority.access.StackPriorityMultiHandlerAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.IdentityHashMap;
import java.util.Map;

/** 在 MultiItemHandler 刷新周期内维护各线缆子处理器对应的优先级（高优先级兼容 Star Optimized 的 clear 覆写）。 */
@Mixin(value = MultiItemHandler.class, priority = 1100, remap = false)
public abstract class TomStorageMultiItemHandlerMixin implements StackPriorityMultiHandlerAccess {
    @Unique
    private final Map<IItemHandler, Priority> stackPriority$priorities = new IdentityHashMap<>();

    @Inject(method = "clear", at = @At("HEAD"))
    private void stackPriority$clearPriorities(CallbackInfo ci) {
        stackPriority$priorities.clear();
    }

    @Override
    public void stackPriority$recordPriority(IItemHandler handler, Priority priority) {
        if (handler == null || priority == null || priority == Priority.NORMAL) {
            return;
        }
        stackPriority$priorities.put(handler, priority);
        if (handler instanceof IProxy) {
            try {
                IItemHandler resolved = IProxy.resolve(handler);
                if (resolved != null && resolved != handler && !(resolved instanceof MultiItemHandler)) {
                    stackPriority$priorities.put(resolved, priority);
                }
            } catch (RuntimeException ignored) {
            }
        }
    }

    @Override
    public Priority stackPriority$getPriority(IItemHandler handler) {
        if (handler == null) {
            return Priority.NORMAL;
        }
        Priority recorded = stackPriority$priorities.get(handler);
        return recorded != null ? recorded : Priority.NORMAL;
    }
}
