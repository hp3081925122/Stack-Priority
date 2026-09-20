package org.hp.stackpriority.mixin;

import com.tom.storagemod.block.entity.StorageTerminalBlockEntity;
import com.tom.storagemod.inventory.IInventoryAccess;
import com.tom.storagemod.inventory.NetworkInventory;
import com.tom.storagemod.inventory.StoredItemStack;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.hp.stackpriority.insertion.PriorityInsertion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 接管 Tom's Storage 26.1.2 NeoForge 终端统一的 StoredItemStack 放入入口。
 */
@Mixin(value = StorageTerminalBlockEntity.class, remap = false)
public abstract class TomStorageTerminalBlockEntityMixin {
    /**
     * 读取 Tom's Storage 已经构建好的网络缓存，避免重复扫描网络。
     */
    @Shadow
    private NetworkInventory itemCache;

    /**
     * 让终端的物品堆叠放入方法使用统一优先级。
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
        // 未准备好输入或网络缓存时保留 Tom's Storage 原本的处理逻辑。
        if (input == null || itemCache == null) {
            return;
        }

        // 从终端缓存获取 Tom's Storage 已经解析好的网络访问器。
        StorageTerminalBlockEntity terminal = (StorageTerminalBlockEntity) (Object) this;
        Level level = terminal.getLevel();
        if (level == null) {
            return;
        }

        IInventoryAccess access = itemCache.getAccess(level, terminal.getBlockPos());
        if (access == null) {
            return;
        }

        // 26.1.2 使用带事务的 ResourceHandler 统一表示库存槽位。
        ResourceHandler<ItemResource> handler = access.getPlatformHandler();
        if (handler == null) {
            return;
        }

        // 保留 Tom's Storage 的剩余堆叠约定，空结果返回 null。
        ItemStack remainder = PriorityInsertion.insert(handler, input.getActualStack());
        cir.setReturnValue(remainder.isEmpty() ? null : new StoredItemStack(remainder));
    }
}
