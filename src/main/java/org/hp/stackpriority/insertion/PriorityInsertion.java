package org.hp.stackpriority.insertion;

import com.mojang.logging.LogUtils;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 按固定优先级选择 Tom's Storage 网络中的实际槽位并执行事务插入。
 */
public final class PriorityInsertion {
    private static final Logger LOGGER = LogUtils.getLogger();

    private PriorityInsertion() {
    }

    /**
     * 将输入物品持续放入最优目标槽位，并返回无法放入的剩余物品。
     */
    public static ItemStack insert(ResourceHandler<ItemResource> handler, ItemStack input) {
        if (handler == null || input == null || input.isEmpty()) {
            return input == null ? ItemStack.EMPTY : input;
        }

        // ResourceHandler 使用资源和事务表达插入，输入堆叠只负责保存剩余数量。
        ItemResource resource = ItemResource.of(input);
        ItemStack remainder = input.copy();
        Set<Integer> blockedSlots = new HashSet<>();
        long attemptLimit = Math.max(1L, (long) handler.size() * 2L);
        int attempts = (int) Math.min(Integer.MAX_VALUE, attemptLimit);

        // 每次提交后重新读取槽位，确保堆叠数量和容量排序使用最新状态。
        for (int attempt = 0; attempt < attempts && !remainder.isEmpty(); attempt++) {
            Candidate candidate = findBestCandidate(handler, resource, remainder, blockedSlots);
            if (candidate == null) {
                break;
            }

            // 先以回滚事务确认当前候选槽位确实可以接收物品。
            int simulated = simulateInsert(handler, candidate.index(), resource, remainder.getCount());
            if (simulated <= 0) {
                blockedSlots.add(candidate.index());
                continue;
            }

            // 再以提交事务完成实际插入，遵守 26.1.2 Transfer API 的提交语义。
            int inserted = commitInsert(handler, candidate.index(), resource, Math.min(simulated, remainder.getCount()));
            if (inserted <= 0) {
                blockedSlots.add(candidate.index());
                continue;
            }

            // 只减少本次真实提交的数量，随后重新计算所有候选槽位。
            remainder = remainder.copyWithCount(remainder.getCount() - inserted);
            blockedSlots.clear();
        }

        return remainder;
    }

    /**
     * 找到当前输入物品对应的最高优先级槽位。
     */
    private static Candidate findBestCandidate(
            ResourceHandler<ItemResource> handler,
            ItemResource resource,
            ItemStack input,
            Set<Integer> blockedSlots
    ) {
        List<Candidate> candidates = new ArrayList<>();
        int size;
        try {
            size = handler.size();
        } catch (RuntimeException exception) {
            return null;
        }

        // 逐槽读取当前资源、数量和对输入资源生效的最大容量。
        for (int index = 0; index < size; index++) {
            if (blockedSlots.contains(index)) {
                continue;
            }

            ItemResource current;
            long count;
            long capacity;
            try {
                current = handler.getResource(index);
                count = Math.max(0L, handler.getAmountAsLong(index));
                capacity = Math.max(0L, handler.getCapacityAsLong(index, resource));
            } catch (RuntimeException exception) {
                // 单个动态或失效槽位不应阻断其他库存的放入操作。
                continue;
            }

            if (current == null) {
                current = ItemResource.EMPTY;
            }

            // 已有资源必须与输入物品及其组件完全相同。
            boolean sameItem = !current.isEmpty() && current.matches(input);
            if (!current.isEmpty() && !sameItem) {
                continue;
            }

            // 空槽先通过处理器自己的物品过滤规则。
            if (current.isEmpty() && !isValid(handler, index, resource)) {
                continue;
            }

            // 容量是本次排序的核心字段，允许特殊存储突破物品自身堆叠上限。
            if (capacity > input.getMaxStackSize()) {
                LOGGER.debug(
                        "Detected storage slot capacity above item stack size: handler={}, slot={}, capacity={}, current={}, incoming={}",
                        handler.getClass().getName(),
                        index,
                        capacity,
                        count,
                        input.getCount()
                );
            }
            if (capacity <= count) {
                continue;
            }

            // 通过回滚事务确认过滤器、容量和特殊库存逻辑都允许本次插入。
            int simulated = simulateInsert(handler, index, resource, input.getCount());
            if (simulated <= 0) {
                continue;
            }

            candidates.add(new Candidate(index, sameItem, capacity, count, capacity - count));
        }

        // 按用户指定顺序排序，最后用原始槽位索引保证结果稳定。
        return candidates.stream().min(
                Comparator.comparing(Candidate::sameItem).reversed()
                        .thenComparing(Comparator.comparingLong(Candidate::capacity).reversed())
                        .thenComparing(Comparator.comparingLong(Candidate::count).reversed())
                        .thenComparing(Comparator.comparingLong(Candidate::free).reversed())
                        .thenComparingInt(Candidate::index)
        ).orElse(null);
    }

    /**
     * 调用处理器自己的过滤规则，并将异常槽位视为不可用。
     */
    private static boolean isValid(ResourceHandler<ItemResource> handler, int index, ItemResource resource) {
        try {
            return handler.isValid(index, resource);
        } catch (RuntimeException exception) {
            return false;
        }
    }

    /**
     * 在根事务中模拟插入并自动回滚，不改变库存内容。
     */
    private static int simulateInsert(ResourceHandler<ItemResource> handler, int index, ItemResource resource, int amount) {
        try (Transaction transaction = Transaction.openRoot()) {
            return handler.insert(index, resource, amount, transaction);
        } catch (RuntimeException exception) {
            return 0;
        }
    }

    /**
     * 在根事务中插入并提交实际变化。
     */
    private static int commitInsert(ResourceHandler<ItemResource> handler, int index, ItemResource resource, int amount) {
        try (Transaction transaction = Transaction.openRoot()) {
            int inserted = handler.insert(index, resource, amount, transaction);
            if (inserted > 0) {
                transaction.commit();
            }
            return inserted;
        } catch (RuntimeException exception) {
            return 0;
        }
    }

    /**
     * 保存一个候选槽位的排序字段。
     */
    private record Candidate(int index, boolean sameItem, long capacity, long count, long free) {
    }
}
