package org.hp.stackpriority.access;

import com.tom.storagemod.util.Priority;
import net.minecraftforge.items.IItemHandler;

/** 暴露 Tom's Storage 1.20.1 MultiItemHandler 内部子处理器对应的线缆优先级。 */
public interface StackPriorityMultiHandlerAccess {
    /** 记录指定子处理器来自线缆连接器的优先级。 */
    void stackPriority$recordPriority(IItemHandler handler, Priority priority);

    /** 查询指定子处理器对应的优先级，未记录的直连容器默认返回 NORMAL。 */
    Priority stackPriority$getPriority(IItemHandler handler);
}
