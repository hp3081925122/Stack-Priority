package org.hp.stackpriority.mixin;

import com.tom.storagemod.block.entity.StorageTerminalBlockEntity;
import com.tom.storagemod.inventory.IInventoryAccess;
import com.tom.storagemod.inventory.NetworkInventory;
import com.tom.storagemod.inventory.StoredItemStack;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.hp.stackpriority.insertion.PriorityInsertion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 接管 Tom's Storage 1.21.1 NeoForge 终端统一的 StoredItemStack 放入入口，并兼容 Star Optimized 的覆写与脏刷新机制。
 */
@Mixin(value = StorageTerminalBlockEntity.class, priority = 1100, remap = false)
public abstract class TomStorageTerminalBlockEntityMixin {
    /** 读取 Tom's Storage 已经构建好的网络缓存，避免重复扫描网络。 */
    @Shadow
    private NetworkInventory itemCache;

    /** 终端原版与 Star Optimized 共用的重扫与同步触发标记。 */
    @Shadow
    private boolean updateItems;

    /** 终端变更追踪签名，翻转后可确保 Star Optimized 下一刻立即重扫并刷新空槽统计。 */
    @Shadow
    private long changeTracker;

    /**
     * 让终端所有经过 pushStack 的放入方式使用统一优先级，并在实际写入后标脏以立即刷新视图。
     */
    @Inject(
            method = "pushStack(Lcom/tom/storagemod/inventory/StoredItemStack;)Lcom/tom/storagemod/inventory/StoredItemStack;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void stackPriority$insertByPriority(
            StoredItemStack input,
            CallbackInfoReturnable<StoredItemStack> cir
    ) {
        if (input == null || itemCache == null) {
            return;
        }

        StorageTerminalBlockEntity terminal = (StorageTerminalBlockEntity) (Object) this;
        Level level = terminal.getLevel();
        if (level == null || level.isClientSide) {
            return;
        }

        IInventoryAccess access = itemCache.getAccess(level, terminal.getBlockPos());
        if (access == null) {
            return;
        }

        ItemStack actual = input.getActualStack();
        if (actual == null || actual.isEmpty()) {
            cir.setReturnValue(null);
            return;
        }

        int beforeCount = actual.getCount();
        ItemStack remainder = PriorityInsertion.insert(access, actual);
        if (remainder.getCount() < beforeCount) {
            updateItems = true;
            changeTracker ^= 0x5555555555555555L;
        }
        cir.setReturnValue(remainder.isEmpty() ? null : new StoredItemStack(remainder));
    }
}
