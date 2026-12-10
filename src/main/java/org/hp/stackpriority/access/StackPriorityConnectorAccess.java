package org.hp.stackpriority.access;

import com.tom.storagemod.util.Priority;
import net.minecraftforge.items.IItemHandler;

/** 允许线缆连接器把优先级记录同步到所属主连接器的 MultiItemHandler。 */
public interface StackPriorityConnectorAccess {
    /** 将子处理器对应的线缆优先级写入主连接器。 */
    void stackPriority$recordPriority(IItemHandler handler, Priority priority);
}
