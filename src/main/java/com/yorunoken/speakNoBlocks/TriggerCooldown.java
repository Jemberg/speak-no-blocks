package com.yorunoken.speakNoBlocks;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Limits how often each player can trigger block breaking. Only used from the server thread.
 */
public class TriggerCooldown {
    public enum Result {
        ALLOWED,
        /** The first ignored trigger of this cooldown, worth logging. */
        FIRST_IGNORED,
        /** Further ignored triggers, not logged so that spam can't flood the log. */
        IGNORED
    }

    private static class Entry {
        final long startedAt;
        boolean reported = false;

        Entry(long startedAt) {
            this.startedAt = startedAt;
        }
    }

    private final Map<UUID, Entry> entries = new HashMap<>();

    public Result tryTrigger(UUID player, long nowNanos, double cooldownSeconds) {
        Entry last = entries.get(player);

        if (last == null || (nowNanos - last.startedAt) / 1_000_000_000.0 >= cooldownSeconds) {
            entries.put(player, new Entry(nowNanos));
            return Result.ALLOWED;
        }

        if (last.reported) return Result.IGNORED;
        last.reported = true;
        return Result.FIRST_IGNORED;
    }

    public void forget(UUID player) {
        entries.remove(player);
    }
}
