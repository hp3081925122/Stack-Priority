package org.hp.stackpriority.insertion;

import com.mojang.logging.LogUtils;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 按固定优先级选择 Tom's Storage 网络中的实际槽位并执行插入。
 */
public final class PriorityInsertion {
    private static final Logger LOGGER = LogUtils.getLogger();

    private PriorityInsertion() {
    }

    /**
     * 将输入物品持续放入最优目标槽位，并返回无法放入的剩余物品。
     */
    public static ItemStack insert(IItemHandler handler, ItemStack input) {
        if (handler == null || input == null || input.isEmpty()) {
            return input == null ? ItemStack.EMPTY : input;
        }

        // 使用副本作为剩余物，避免修改 Tom's Storage 传入的原始堆叠对象。
        ItemStack remainder = input.copy();
        Set<Integer> blockedSlots = new HashSet<>();
        int maxAttempts = Math.max(1, handler.getSlots() * 2);

        // 每次实际插入后重新读取候选槽位，保证数量和剩余空间排序使用最新状态。
        for (int attempt = 0; attempt < maxAttempts && !remainder.isEmpty(); attempt++) {
            Candidate candidate = findBestCandidate(handler, remainder, blockedSlots);
            if (candidate == null) {
                break;
            }

            // 给处理器副本，遵守 Forge IItemHandler 的返回剩余物约定。
            int before = remainder.getCount();
            ItemStack insertedRemainder = handler.insertItem(candidate.index(), remainder.copy(), false);
            if (insertedRemainder == null || insertedRemainder.getCount() >= before) {
                // 处理器没有实际减少物品时暂时跳过该槽，避免异常处理器造成死循环。
                blockedSlots.add(candidate.index());
                continue;
            }

            // 实际状态发生变化后，清除阻塞列表并重新计算全体候选槽位。
            remainder = insertedRemainder;
            blockedSlots.clear();
        }

        return remainder;
    }

    /**
     * 找到当前输入物品对应的最高优先级槽位，并先用模拟插入排除无法接收的槽位。
     */
    private static Candidate findBestCandidate(IItemHandler handler, ItemStack input, Set<Integer> blockedSlots) {
        List<Candidate> candidates = new ArrayList<>();
        for (int index = 0; index < handler.getSlots(); index++) {
            if (blockedSlots.contains(index)) {
                continue;
            }

            ItemStack current;
            int limit;
            try {
                current = handler.getStackInSlot(index);
                limit = effectiveStackLimit(handler, index);
            } catch (RuntimeException exception) {
                // 单个失效槽位不应阻断其他库存的放入操作。
                continue;
            }

            if (current == null) {
                current = ItemStack.EMPTY;
            }

            // 非空槽只能接收 Forge 判定为可堆叠的同类物品。
            boolean sameItem = !current.isEmpty()
                    && ItemHandlerHelper.canItemStacksStackRelaxed(current, input);
            if (!current.isEmpty() && !sameItem) {
                continue;
            }

            // 空槽需要先通过处理器自己的物品过滤规则。
            if (current.isEmpty() && !isItemValid(handler, index, input)) {
                continue;
            }

            int count = current.isEmpty() ? 0 : current.getCount();
            // 仅记录特殊存储的扩展容量，避免普通放入操作产生大量调试日志。
            if (limit > input.getMaxStackSize()) {
                LOGGER.debug(
                        "Detected storage slot capacity above item stack size: handler={}, slot={}, capacity={}, current={}, incoming={}",
                        handler.getClass().getName(),
                        index,
                        limit,
                        count,
                        input.getCount()
                );
            }

            if (limit <= count) {
                continue;
            }

            // 模拟插入确认过滤器、容量和特殊处理器逻辑确实允许放入。
            ItemStack simulatedRemainder;
            try {
                simulatedRemainder = handler.insertItem(index, input.copy(), true);
            } catch (RuntimeException exception) {
                continue;
            }
            if (simulatedRemainder == null || simulatedRemainder.getCount() >= input.getCount()) {
                continue;
            }

            candidates.add(new Candidate(index, sameItem, limit, count, Math.max(0, limit - count)));
        }

        // 按用户指定顺序排序，最后用原始槽位索引保证结果稳定。
        return candidates.stream().min(
                Comparator.comparing(Candidate::sameItem).reversed()
                        .thenComparing(Comparator.comparingInt(Candidate::limit).reversed())
                        .thenComparing(Comparator.comparingInt(Candidate::count).reversed())
                        .thenComparing(Comparator.comparingInt(Candidate::free).reversed())
                        .thenComparingInt(Candidate::index)
        ).orElse(null);
    }

    /**
     * 读取处理器报告的槽位容量，允许特殊存储突破物品自身的原版堆叠上限。
     */
    private static int effectiveStackLimit(IItemHandler handler, int index) {
        return Math.max(0, handler.getSlotLimit(index));
    }

    /**
     * 调用处理器自身的物品过滤规则，并将异常槽位视为不可用。
     */
    private static boolean isItemValid(IItemHandler handler, int index, ItemStack input) {
        try {
            return handler.isItemValid(index, input);
        } catch (RuntimeException exception) {
            return false;
        }
    }

    /**
     * 保存一个候选槽位的排序字段。
     */
    private record Candidate(int index, boolean sameItem, int limit, int count, int free) {
    }
}
