package org.hp.stackpriority.mixin;

import com.tom.storagemod.tile.AbstractInventoryCableConnectorBlockEntity;
import com.tom.storagemod.tile.InventoryConnectorBlockEntity;
import com.tom.storagemod.util.Priority;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import org.hp.stackpriority.access.StackPriorityConnectorAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 在线缆连接器返回所指库存处理器时同步其配置的线缆优先级，同时兼容原版与 Star Optimized。 */
@Mixin(value = AbstractInventoryCableConnectorBlockEntity.class, priority = 1100, remap = false)
public abstract class TomStorageCableConnectorMixin {
    @Shadow
    protected InventoryConnectorBlockEntity master;

    @Shadow
    protected InventoryConnectorBlockEntity.LinkedInv linv;

    @Inject(method = "getPointedAtHandler", at = @At("RETURN"))
    private void stackPriority$recordLinkedPriority(CallbackInfoReturnable<LazyOptional<IItemHandler>> cir) {
        if (linv == null || linv.priority == null || linv.priority == Priority.NORMAL) {
            return;
        }
        if (!(master instanceof StackPriorityConnectorAccess connectorAccess)) {
            return;
        }
        LazyOptional<IItemHandler> result = cir.getReturnValue();
        if (result != null && result.isPresent()) {
            Priority priority = linv.priority;
            result.ifPresent(handler -> connectorAccess.stackPriority$recordPriority(handler, priority));
        }
    }
}
