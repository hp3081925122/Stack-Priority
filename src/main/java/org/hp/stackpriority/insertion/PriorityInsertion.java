package org.hp.stackpriority.insertion;

import com.mojang.logging.LogUtils;
import com.tom.storagemod.inventory.IInventoryAccess;
import com.tom.storagemod.inventory.MultiInventoryAccess;
import com.tom.storagemod.util.Priority;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * 按固定优先级选择 Tom's Storage 26.1.2 网络中的实际槽位并执行剪枝事务插入：
 * 同类已有槽位优先（容量大 > 数量多 > 线缆优先级高 > 序号靠前）；
 * 空槽位先尊重 Tom's Storage 线缆优先级，再按槽位容量从大到小排序。
 */
public final class PriorityInsertion {
    private static final Logger LOGGER = LogUtils.getLogger();

    private PriorityInsertion() {
    }

    /**
     * 通过 Tom's Storage 网络访问器执行优先级插入，保留各线缆连接器的原生优先级并避免扁平索引开销。
     */
    public static ItemStack insert(IInventoryAccess rootAccess, ItemStack input) {
        if (rootAccess == null || input == null || input.isEmpty()) {
            return input == null ? ItemStack.EMPTY : input;
        }
        List<SubInventory> subInventories = collectSubInventories(rootAccess);
        return insertIntoSubInventories(subInventories, input);
    }

    /**
     * 兼容直接传入单个 ResourceHandler 的回退入口。
     */
    public static ItemStack insert(ResourceHandler<ItemResource> handler, ItemStack input) {
        if (handler == null || input == null || input.isEmpty()) {
            return input == null ? ItemStack.EMPTY : input;
        }
        int slots;
        try {
            slots = handler.size();
        } catch (RuntimeException exception) {
            return input.copy();
        }
        if (slots <= 0) {
            return input.copy();
        }
        return insertIntoSubInventories(List.of(new SubInventory(handler, Priority.NORMAL.ordinal(), slots)), input);
    }

    private static ItemStack insertIntoSubInventories(List<SubInventory> subInventories, ItemStack input) {
        if (subInventories.isEmpty()) {
            return input.copy();
        }

        int totalSlots = 0;
        for (SubInventory sub : subInventories) {
            totalSlots += sub.slots();
        }
        if (totalSlots <= 0) {
            return input.copy();
        }

        ItemResource resource = ItemResource.of(input);
        ItemStack remainder = input.copy();
        Set<Integer> blockedOrders = new HashSet<>();
        int maxAttempts = Math.min(Math.max(64, totalSlots * 2), 4096);
        int simulations = 0;

        for (int attempt = 0; attempt < maxAttempts && !remainder.isEmpty(); attempt++) {
            SearchResult search = findBestCandidate(subInventories, resource, remainder, blockedOrders);
            simulations += search.simulations();
            Candidate candidate = search.best();
            if (candidate == null) {
                break;
            }

            // 仅提交不超过本次已模拟接收且不超过该槽真实剩余空间的数量，避免重复模拟与溢出销毁风险。
            long capped = Math.min(candidate.free(), Math.min(candidate.simulatedAccepted(), remainder.getCount()));
            int toInsert = (int) Math.min(Integer.MAX_VALUE, Math.max(0L, capped));
            if (toInsert <= 0) {
                blockedOrders.add(candidate.order());
                continue;
            }

            int inserted = commitInsert(candidate.sub().handler(), candidate.slot(), resource, toInsert);
            if (inserted <= 0) {
                blockedOrders.add(candidate.order());
                continue;
            }

            int nextCount = Math.max(0, remainder.getCount() - inserted);
            remainder = nextCount <= 0 ? ItemStack.EMPTY : remainder.copyWithCount(nextCount);
            blockedOrders.clear();
        }

        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug(
                    "Stack priority insert finished: item={}, incoming={}, remaining={}, subInvs={}, totalSlots={}, simulations={}",
                    input.getItem(),
                    input.getCount(),
                    remainder.getCount(),
                    subInventories.size(),
                    totalSlots,
                    simulations
            );
        }
        return remainder;
    }

    private static List<SubInventory> collectSubInventories(IInventoryAccess root) {
        List<SubInventory> result = new ArrayList<>();
        Set<IInventoryAccess> seenAccess = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<ResourceHandler<ItemResource>> seenHandlers = Collections.newSetFromMap(new IdentityHashMap<>());
        collectRecursive(root, Priority.NORMAL, seenAccess, seenHandlers, result);
        return result;
    }

    private static void collectRecursive(
            IInventoryAccess access,
            Priority inheritedPriority,
            Set<IInventoryAccess> seenAccess,
            Set<ResourceHandler<ItemResource>> seenHandlers,
            List<SubInventory> out
    ) {
        if (access == null || !seenAccess.add(access)) {
            return;
        }

        Priority ownPriority = Priority.IPriority.get(access);
        Priority effectivePriority = ownPriority != null && ownPriority != Priority.NORMAL
                ? ownPriority
                : inheritedPriority;

        if (access instanceof MultiInventoryAccess multi) {
            for (IInventoryAccess child : multi.getConnected()) {
                collectRecursive(child, effectivePriority, seenAccess, seenHandlers, out);
            }
            return;
        }

        ResourceHandler<ItemResource> handler;
        try {
            handler = access.getPlatformHandler();
        } catch (RuntimeException exception) {
            return;
        }
        if (handler == null || !seenHandlers.add(handler)) {
            return;
        }

        int slots;
        try {
            slots = handler.size();
        } catch (RuntimeException exception) {
            return;
        }
        if (slots <= 0) {
            return;
        }

        out.add(new SubInventory(handler, effectivePriority.ordinal(), slots));
    }

    private static SearchResult findBestCandidate(
            List<SubInventory> subInventories,
            ItemResource resource,
            ItemStack input,
            Set<Integer> blockedOrders
    ) {
        Candidate best = null;
        int simulations = 0;
        int order = 0;

        for (SubInventory sub : subInventories) {
            ResourceHandler<ItemResource> handler = sub.handler();
            int slots;
            try {
                slots = handler.size();
            } catch (RuntimeException exception) {
                order += sub.slots();
                continue;
            }

            int cablePriority = sub.cablePriority();
            for (int slot = 0; slot < slots; slot++, order++) {
                if (blockedOrders.contains(order)) {
                    continue;
                }

                ItemResource current;
                long count;
                try {
                    current = handler.getResource(slot);
                    count = Math.max(0L, handler.getAmountAsLong(slot));
                } catch (RuntimeException exception) {
                    continue;
                }
                if (current == null) {
                    current = ItemResource.EMPTY;
                }

                if (current.isEmpty() || count == 0L) {
                    if (best != null && (best.sameItem() || cablePriority < best.cablePriority())) {
                        continue;
                    }
                    long capacity = readCapacity(handler, slot, resource);
                    if (capacity <= 0L) {
                        continue;
                    }
                    if (best != null && !isBetter(false, cablePriority, capacity, 0L, order, best)) {
                        continue;
                    }
                    if (!isValid(handler, slot, resource)) {
                        continue;
                    }
                    int probeAmount = (int) Math.min(input.getCount(), capacity);
                    simulations++;
                    int simulated = simulateInsert(handler, slot, resource, probeAmount);
                    if (simulated <= 0) {
                        continue;
                    }
                    best = new Candidate(sub, slot, order, false, cablePriority, capacity, 0L, capacity, simulated);
                    continue;
                }

                if (!current.equals(resource)) {
                    continue;
                }
                long capacity = readCapacity(handler, slot, resource);
                long free = capacity - count;
                if (free <= 0L) {
                    continue;
                }
                if (best != null && !isBetter(true, cablePriority, capacity, count, order, best)) {
                    continue;
                }

                int probeAmount = (int) Math.min(input.getCount(), free);
                simulations++;
                int simulated = simulateInsert(handler, slot, resource, probeAmount);
                if (simulated <= 0) {
                    continue;
                }
                best = new Candidate(sub, slot, order, true, cablePriority, capacity, count, free, simulated);
            }
        }

        return new SearchResult(best, simulations);
    }

    /**
     * 严格偏序比较：
     * 1. 同类非空槽恒优于空槽；
     * 2. 同为同类槽：容量降序 > 数量降序 > 线缆优先级降序 > 序号升序；
     * 3. 同为空槽：线缆优先级降序 > 容量降序 > 序号升序。
     */
    private static boolean isBetter(
            boolean sameItem,
            int cablePriority,
            long capacity,
            long count,
            int order,
            Candidate best
    ) {
        if (sameItem != best.sameItem()) {
            return sameItem;
        }
        if (sameItem) {
            if (capacity != best.capacity()) {
                return capacity > best.capacity();
            }
            if (count != best.count()) {
                return count > best.count();
            }
            if (cablePriority != best.cablePriority()) {
                return cablePriority > best.cablePriority();
            }
            return order < best.order();
        }
        if (cablePriority != best.cablePriority()) {
            return cablePriority > best.cablePriority();
        }
        if (capacity != best.capacity()) {
            return capacity > best.capacity();
        }
        return order < best.order();
    }

    private static long readCapacity(ResourceHandler<ItemResource> handler, int slot, ItemResource resource) {
        try {
            return Math.max(0L, handler.getCapacityAsLong(slot, resource));
        } catch (RuntimeException exception) {
            return 0L;
        }
    }

    private static boolean isValid(ResourceHandler<ItemResource> handler, int slot, ItemResource resource) {
        try {
            return handler.isValid(slot, resource);
        } catch (RuntimeException exception) {
            return false;
        }
    }

    /**
     * 在当前活跃事务下打开子事务（无活跃事务时自动成为根事务）并自动回滚，兼容嵌套事务上下文。
     */
    private static int simulateInsert(ResourceHandler<ItemResource> handler, int slot, ItemResource resource, int amount) {
        if (amount <= 0) {
            return 0;
        }
        try (Transaction transaction = Transaction.open(Transaction.getCurrentOpenedTransaction())) {
            return handler.insert(slot, resource, amount, transaction);
        } catch (RuntimeException exception) {
            LOGGER.debug("Simulated priority insert failed on slot {}: {}", slot, exception.getMessage());
            return 0;
        }
    }

    /**
     * 在当前活跃事务下提交实际插入变化，兼容嵌套事务上下文。
     */
    private static int commitInsert(ResourceHandler<ItemResource> handler, int slot, ItemResource resource, int amount) {
        if (amount <= 0) {
            return 0;
        }
        try (Transaction transaction = Transaction.open(Transaction.getCurrentOpenedTransaction())) {
            int inserted = handler.insert(slot, resource, amount, transaction);
            if (inserted > 0) {
                transaction.commit();
            }
            return inserted;
        } catch (RuntimeException exception) {
            LOGGER.debug("Committed priority insert failed on slot {}: {}", slot, exception.getMessage());
            return 0;
        }
    }

    private record SubInventory(ResourceHandler<ItemResource> handler, int cablePriority, int slots) {
    }

    private record Candidate(
            SubInventory sub,
            int slot,
            int order,
            boolean sameItem,
            int cablePriority,
            long capacity,
            long count,
            long free,
            int simulatedAccepted
    ) {
    }

    private record SearchResult(Candidate best, int simulations) {
    }
}
