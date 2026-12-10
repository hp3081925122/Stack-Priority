package org.hp.stackpriority.insertion;

import com.mojang.logging.LogUtils;
import com.tom.storagemod.util.FilteredInventoryHandler;
import com.tom.storagemod.util.IProxy;
import com.tom.storagemod.util.MultiItemHandler;
import com.tom.storagemod.util.Priority;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import org.hp.stackpriority.access.StackPriorityMultiHandlerAccess;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 按固定优先级选择 Tom's Storage 1.20.1 网络中的实际槽位并执行剪枝插入：
 * 同类已有槽位优先（容量大 > 数量多 > 线缆优先级高 > 序号靠前）；
 * 空槽位先尊重 Tom's Storage 线缆优先级，再按槽位容量从大到小排序。
 */
public final class PriorityInsertion {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int STANDARD_STACK_LIMIT = 64;
    private static final Field FILTERED_PARENT_FIELD = findField(FilteredInventoryHandler.class, "parent");
    private static final Map<Class<?>, Optional<Field>> WRAPPER_FIELD_CACHE = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<Method>> STACK_LIMIT_METHOD_CACHE = new ConcurrentHashMap<>();

    private PriorityInsertion() {
    }

    /**
     * 将输入物品持续放入最优目标槽位，并返回无法放入的剩余物品。
     */
    public static ItemStack insert(IItemHandler handler, ItemStack input) {
        if (handler == null || input == null || input.isEmpty()) {
            return input == null ? ItemStack.EMPTY : input;
        }

        List<SubInventory> subInventories = collectSubInventories(handler);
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

        ItemStack remainder = input.copy();
        Set<Integer> blockedOrders = new HashSet<>();
        int maxAttempts = Math.min(Math.max(64, totalSlots * 2), 4096);
        int simulations = 0;

        for (int attempt = 0; attempt < maxAttempts && !remainder.isEmpty(); attempt++) {
            SearchResult search = findBestCandidate(subInventories, remainder, blockedOrders);
            simulations += search.simulations();
            Candidate candidate = search.best();
            if (candidate == null) {
                break;
            }

            // 仅按当前槽位真实可容纳剩余空间送入，防止溢出销毁升级（Void Upgrade）吞掉超出该槽容量的物品。
            int toInsert = Math.min(remainder.getCount(), candidate.free());
            if (toInsert <= 0) {
                blockedOrders.add(candidate.order());
                continue;
            }

            ItemStack insertedRemainder;
            try {
                insertedRemainder = candidate.sub().handler().insertItem(
                        candidate.slot(),
                        remainder.copyWithCount(toInsert),
                        false
                );
            } catch (RuntimeException exception) {
                LOGGER.debug("Priority insertion failed on slot {}: {}", candidate.slot(), exception.getMessage());
                blockedOrders.add(candidate.order());
                continue;
            }

            int left = insertedRemainder == null ? 0 : Math.max(0, insertedRemainder.getCount());
            int accepted = toInsert - left;
            if (accepted <= 0) {
                blockedOrders.add(candidate.order());
                continue;
            }

            remainder.shrink(Math.min(accepted, remainder.getCount()));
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

    /**
     * 直接展开 MultiItemHandler 为叶节点子处理器列表，避免逐槽线性定位开销并保留线缆连接器优先级。
     */
    private static List<SubInventory> collectSubInventories(IItemHandler root) {
        List<SubInventory> result = new ArrayList<>();
        Set<IItemHandler> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        collectRecursive(root, Priority.NORMAL, seen, result);
        return result;
    }

    private static void collectRecursive(
            IItemHandler current,
            Priority inheritedPriority,
            Set<IItemHandler> seen,
            List<SubInventory> out
    ) {
        if (current == null || !seen.add(current)) {
            return;
        }

        if (current instanceof MultiItemHandler multi) {
            StackPriorityMultiHandlerAccess priorityAccess = multi instanceof StackPriorityMultiHandlerAccess access
                    ? access
                    : null;
            for (LazyOptional<IItemHandler> optional : multi.getHandlers()) {
                if (optional == null || !optional.isPresent()) {
                    continue;
                }
                IItemHandler child = optional.orElse(null);
                if (child == null) {
                    continue;
                }
                Priority childPriority = inheritedPriority;
                if (priorityAccess != null) {
                    Priority recorded = priorityAccess.stackPriority$getPriority(child);
                    if (recorded != null && recorded != Priority.NORMAL) {
                        childPriority = recorded;
                    }
                }
                collectRecursive(child, childPriority, seen, out);
            }
            return;
        }

        if (current instanceof IProxy proxy) {
            IItemHandler delegated = null;
            try {
                delegated = proxy.get();
            } catch (RuntimeException ignored) {
            }
            if (delegated instanceof MultiItemHandler) {
                collectRecursive(delegated, inheritedPriority, seen, out);
                return;
            }
        }

        int slots;
        try {
            slots = current.getSlots();
        } catch (RuntimeException exception) {
            return;
        }
        if (slots <= 0) {
            return;
        }

        IItemHandler unwrapped = unwrapForStackLimit(current);
        Method stackLimitMethod = resolvePublicStackLimitMethod(unwrapped.getClass());
        out.add(new SubInventory(current, unwrapped, stackLimitMethod, inheritedPriority.ordinal(), slots));
    }

    /**
     * 边扫描边按严格偏序剪枝：只有理论上优于当前最优已确认候选的槽位，才调用 isItemValid 与模拟插入。
     */
    private static SearchResult findBestCandidate(
            List<SubInventory> subInventories,
            ItemStack input,
            Set<Integer> blockedOrders
    ) {
        Candidate best = null;
        int simulations = 0;
        int order = 0;
        int itemMaxStack = Math.max(1, input.getMaxStackSize());

        for (SubInventory sub : subInventories) {
            IItemHandler handler = sub.handler();
            int slots;
            try {
                slots = handler.getSlots();
            } catch (RuntimeException exception) {
                order += sub.slots();
                continue;
            }

            int cablePriority = sub.cablePriority();
            for (int slot = 0; slot < slots; slot++, order++) {
                if (blockedOrders.contains(order)) {
                    continue;
                }

                ItemStack current;
                try {
                    current = handler.getStackInSlot(slot);
                } catch (RuntimeException exception) {
                    continue;
                }
                if (current == null) {
                    current = ItemStack.EMPTY;
                }

                boolean empty = current.isEmpty();
                if (empty) {
                    // 已有确认可放入的同类槽位，或当前容器线缆优先级低于当前最优空槽，直接跳过不读容量也不模拟。
                    if (best != null && (best.sameItem() || cablePriority < best.cablePriority())) {
                        continue;
                    }
                    int limit = effectiveStackLimit(sub, slot, input, itemMaxStack);
                    if (limit <= 0) {
                        continue;
                    }
                    if (best != null && !isBetter(false, cablePriority, limit, 0, order, best)) {
                        continue;
                    }
                    if (!isItemValid(handler, slot, input)) {
                        continue;
                    }
                    int probeAmount = Math.min(input.getCount(), limit);
                    simulations++;
                    if (!simulateAccepts(handler, slot, input, probeAmount)) {
                        continue;
                    }
                    best = new Candidate(sub, slot, order, false, cablePriority, limit, 0, limit);
                    continue;
                }

                // 非空槽位：先快速比对物品类型，再按精确堆叠上限剪枝。
                if (!ItemHandlerHelper.canItemStacksStackRelaxed(current, input)) {
                    continue;
                }
                int count = current.getCount();
                int limit = effectiveStackLimit(sub, slot, input, itemMaxStack);
                int free = limit - count;
                if (free <= 0) {
                    continue;
                }
                if (best != null && !isBetter(true, cablePriority, limit, count, order, best)) {
                    continue;
                }

                int probeAmount = Math.min(input.getCount(), free);
                simulations++;
                if (!simulateAccepts(handler, slot, input, probeAmount)) {
                    continue;
                }
                best = new Candidate(sub, slot, order, true, cablePriority, limit, count, free);
            }
        }

        return new SearchResult(best, simulations);
    }

    /**
     * 比较新槽位是否严格优于当前最优槽位：
     * 1. 同类非空槽位恒优于空槽位；
     * 2. 同为同类槽位：容量降序 > 已有数量降序 > 线缆优先级降序 > 序号升序；
     * 3. 同为空槽位：线缆优先级降序 > 容量降序 > 序号升序。
     */
    private static boolean isBetter(
            boolean sameItem,
            int cablePriority,
            int limit,
            int count,
            int order,
            Candidate best
    ) {
        if (sameItem != best.sameItem()) {
            return sameItem;
        }
        if (sameItem) {
            if (limit != best.limit()) {
                return limit > best.limit();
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
        if (limit != best.limit()) {
            return limit > best.limit();
        }
        return order < best.order();
    }

    /**
     * 计算目标槽位对当前物品的真实最大堆叠上限，避免将 16 堆叠/不可堆叠已满槽误判为空余并触发销毁升级。
     */
    private static int effectiveStackLimit(SubInventory sub, int slot, ItemStack input, int itemMaxStack) {
        int rawLimit;
        try {
            rawLimit = Math.max(0, sub.handler().getSlotLimit(slot));
        } catch (RuntimeException exception) {
            return 0;
        }
        if (rawLimit <= 0) {
            return 0;
        }

        Method stackLimitMethod = sub.stackLimitMethod();
        if (stackLimitMethod != null) {
            try {
                Object result = stackLimitMethod.invoke(sub.unwrapped(), slot, input);
                if (result instanceof Integer exactLimit) {
                    return Math.max(0, Math.min(rawLimit, exactLimit));
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }

        if (rawLimit <= STANDARD_STACK_LIMIT) {
            return Math.min(rawLimit, itemMaxStack);
        }
        return rawLimit;
    }

    private static boolean isItemValid(IItemHandler handler, int slot, ItemStack input) {
        try {
            return handler.isItemValid(slot, input);
        } catch (RuntimeException exception) {
            return false;
        }
    }

    private static boolean simulateAccepts(IItemHandler handler, int slot, ItemStack input, int probeAmount) {
        if (probeAmount <= 0) {
            return false;
        }
        try {
            ItemStack remainder = handler.insertItem(slot, input.copyWithCount(probeAmount), true);
            return remainder != null && remainder.getCount() < probeAmount;
        } catch (RuntimeException exception) {
            return false;
        }
    }

    private static IItemHandler unwrapForStackLimit(IItemHandler handler) {
        IItemHandler current = handler;
        for (int depth = 0; depth < 8 && current != null; depth++) {
            if (current instanceof IProxy proxy) {
                try {
                    IItemHandler next = proxy.get();
                    if (next != null && next != current) {
                        current = next;
                        continue;
                    }
                } catch (RuntimeException ignored) {
                }
            }
            if (current instanceof FilteredInventoryHandler && FILTERED_PARENT_FIELD != null) {
                try {
                    Object parent = FILTERED_PARENT_FIELD.get(current);
                    if (parent instanceof IItemHandler next && next != current) {
                        current = next;
                        continue;
                    }
                } catch (IllegalAccessException | RuntimeException ignored) {
                }
            }
            Optional<Field> wrapperField = WRAPPER_FIELD_CACHE.computeIfAbsent(
                    current.getClass(),
                    PriorityInsertion::findWrapperHandlerField
            );
            if (wrapperField.isPresent()) {
                try {
                    Object wrapped = wrapperField.get().get(current);
                    if (wrapped instanceof IItemHandler next && next != current) {
                        current = next;
                        continue;
                    }
                } catch (IllegalAccessException | RuntimeException ignored) {
                }
            }
            break;
        }
        return current;
    }

    private static Optional<Field> findWrapperHandlerField(Class<?> clazz) {
        String[] candidates = {"inventoryHandler", "wrapped", "handler", "delegate"};
        for (String name : candidates) {
            Field field = findField(clazz, name);
            if (field != null && IItemHandler.class.isAssignableFrom(field.getType())) {
                return Optional.of(field);
            }
        }
        return Optional.empty();
    }

    private static Method resolvePublicStackLimitMethod(Class<?> clazz) {
        return STACK_LIMIT_METHOD_CACHE.computeIfAbsent(clazz, type -> {
            try {
                Method method = type.getMethod("getStackLimit", int.class, ItemStack.class);
                method.setAccessible(true);
                return Optional.of(method);
            } catch (NoSuchMethodException | RuntimeException ignored) {
                return Optional.empty();
            }
        }).orElse(null);
    }

    private static Field findField(Class<?> startClass, String name) {
        Class<?> current = startClass;
        while (current != null && current != Object.class) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            } catch (RuntimeException exception) {
                return null;
            }
        }
        return null;
    }

    private record SubInventory(
            IItemHandler handler,
            IItemHandler unwrapped,
            Method stackLimitMethod,
            int cablePriority,
            int slots
    ) {
    }

    private record Candidate(
            SubInventory sub,
            int slot,
            int order,
            boolean sameItem,
            int cablePriority,
            int limit,
            int count,
            int free
    ) {
    }

    private record SearchResult(Candidate best, int simulations) {
    }
}
