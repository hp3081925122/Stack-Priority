package org.hp.stackpriority.mixin;

import com.tom.storagemod.tile.InventoryConnectorBlockEntity;
import com.tom.storagemod.util.MultiItemHandler;
import com.tom.storagemod.util.Priority;
import net.minecraftforge.items.IItemHandler;
import org.hp.stackpriority.access.StackPriorityConnectorAccess;
import org.hp.stackpriority.access.StackPriorityMultiHandlerAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** 将主连接器持有的 MultiItemHandler 暴露给线缆连接器用于登记优先级。 */
@Mixin(value = InventoryConnectorBlockEntity.class, priority = 1100, remap = false)
public abstract class TomStorageInventoryConnectorMixin implements StackPriorityConnectorAccess {
    @Shadow
    private MultiItemHandler handlers;

    @Override
    public void stackPriority$recordPriority(IItemHandler handler, Priority priority) {
        if (handlers instanceof StackPriorityMultiHandlerAccess access) {
            access.stackPriority$recordPriority(handler, priority);
        }
    }
}
