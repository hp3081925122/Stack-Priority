package org.hp.stackpriority;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

@Mod(StackPriority.MOD_ID)
public final class StackPriority {
    public static final String MOD_ID = "stack_priority";

    public StackPriority(IEventBus modEventBus, ModContainer modContainer) {
        // 当前模组没有需要注册的自定义内容，入口仅负责完成 NeoForge 初始化。
    }
}
