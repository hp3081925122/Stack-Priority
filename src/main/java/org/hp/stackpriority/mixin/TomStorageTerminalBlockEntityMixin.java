package org.hp.stackpriority.mixin;

import com.tom.storagemod.tile.StorageTerminalBlockEntity;
import com.tom.storagemod.util.StoredItemStack;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import org.hp.stackpriority.insertion.PriorityInsertion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 接管 Tom's Storage 终端统一的 StoredItemStack 放入入口。
 */
@Mixin(value = StorageTerminalBlockEntity.class, remap = false)
public abstract class TomStorageTerminalBlockEntityMixin {
    /**
     * 读取 Tom's Storage 已经构建好的合并网络处理器，避免重复扫描网络。
     */
    @Shadow
    private IItemHandler itemHandler;

    /**
     * 让终端所有经过 pushStack 的放入方式使用统一优先级。
     */
    @Inject(
            method = "pushStack(Lcom/tom/storagemod/util/StoredItemStack;)Lcom/tom/storagemod/util/StoredItemStack;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void stackPriority$insertByPriority(
            StoredItemStack input,
            CallbackInfoReturnable<StoredItemStack> cir
    ) {
        // 未准备好网络处理器时保留 Tom's Storage 原本的空处理逻辑。
        if (input == null || itemHandler == null) {
            return;
        }

        // 使用 Tom's Storage 的实际堆叠数量执行优先级插入。
        ItemStack remainder = PriorityInsertion.insert(itemHandler, input.getActualStack());
        cir.setReturnValue(remainder.isEmpty() ? null : new StoredItemStack(remainder));
    }
}
