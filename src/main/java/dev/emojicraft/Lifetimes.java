package dev.emojicraft;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

final class Lifetimes<T> {
    private record Slot<T>(T value, long expires) {}
    private final Map<UUID, Slot<T>> active = new HashMap<>();
    private final Map<UUID, Long> cooldowns = new HashMap<>();
    private final Map<UUID, Long> attempts = new HashMap<>();
    private final Consumer<T> cleanup;

    Lifetimes(Consumer<T> cleanup) {
        this.cleanup = cleanup;
    }

    boolean admitAttempt(UUID id, long now) {
        Long next = attempts.get(id);
        if (next != null && next > now) {
            return false;
        }
        attempts.put(id, now + 250);
        return true;
    }

    long remaining(UUID id, long now) {
        return Math.max(0, cooldowns.getOrDefault(id, now) - now);
    }

    boolean hasRoom(UUID id, int limit) {
        return active.containsKey(id) || active.size() < limit;
    }

    void add(UUID id, T reaction, int durationSeconds, long now, int cooldownSeconds) {
        remove(id);
        active.put(id, new Slot<>(reaction, now + durationSeconds * 1000L));
        cooldowns.put(id, now + cooldownSeconds * 1000L);
    }

    void remove(UUID id) {
        Slot<T> removed = active.remove(id);
        if (removed != null) {
            cleanup.accept(removed.value());
        }
    }

    void tick(long now, java.util.function.Predicate<T> keep) {
        var iterator = active.values().iterator();
        while (iterator.hasNext()) {
            Slot<T> slot = iterator.next();
            if (now >= slot.expires() || !keep.test(slot.value())) {
                iterator.remove();
                cleanup.accept(slot.value());
            }
        }
        cooldowns.values().removeIf(end -> end <= now);
        attempts.values().removeIf(end -> end <= now);
    }

    void clearVisuals() {
        active.values().forEach(slot -> cleanup.accept(slot.value()));
        active.clear();
    }
}