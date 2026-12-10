package org.hp.stackpriority.mixin;

import com.tom.storagemod.tile.StorageTerminalBlockEntity;
import com.tom.storagemod.util.StoredItemStack;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.items.IItemHandler;
import org.hp.stackpriority.insertion.PriorityInsertion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 接管 Tom's Storage 1.20.1 终端统一的 StoredItemStack 放入入口，并兼容 Star Optimized 的覆写与脏刷新机制。
 */
@Mixin(value = StorageTerminalBlockEntity.class, priority = 1100, remap = false)
public abstract class TomStorageTerminalBlockEntityMixin {
    /** 读取 Tom's Storage 已经构建好的合并网络处理器。 */
    @Shadow
    private IItemHandler itemHandler;

    /** 终端原版与 Star Optimized 共用的重扫与同步触发标记。 */
    @Shadow
    private boolean updateItems;

    /**
     * 让终端所有经过 pushStack 的放入方式使用统一优先级，并在实际写入后标脏以立即刷新视图。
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
        if (input == null || itemHandler == null) {
            return;
        }
        Level level = ((StorageTerminalBlockEntity) (Object) this).getLevel();
        if (level != null && level.isClientSide) {
            return;
        }

        ItemStack actual = input.getActualStack();
        if (actual == null || actual.isEmpty()) {
            cir.setReturnValue(null);
            return;
        }

        int beforeCount = actual.getCount();
        ItemStack remainder = PriorityInsertion.insert(itemHandler, actual);
        if (remainder.getCount() < beforeCount) {
            updateItems = true;
        }
        cir.setReturnValue(remainder.isEmpty() ? null : new StoredItemStack(remainder));
    }
}
