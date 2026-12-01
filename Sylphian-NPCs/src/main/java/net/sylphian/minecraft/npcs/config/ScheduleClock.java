package net.sylphian.minecraft.npcs.config;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure time helpers for NPC schedules: converts an in-game {@code "HH:MM"} clock to a Minecraft
 * day tick and selects the active segment for a given time. Holds no Bukkit state, so it is
 * unit-testable on its own. Minecraft day ticks run 0-23999 where 06:00 (dawn) is tick 0.
 */
public final class ScheduleClock {

    public static final int TICKS_PER_DAY = 24000;
    private static final int TICKS_PER_HOUR = 1000;
    private static final int DAWN_OFFSET_TICKS = 6000;

    private ScheduleClock() {
    }

    /**
     * A half-open {@code [fromTick, toTick)} slice of the day that does not wrap past midnight.
     *
     * @param fromTick the start tick, inclusive
     * @param toTick   the end tick, exclusive
     */
    public record Window(int fromTick, int toTick) {}

    /**
     * Parses an in-game 24-hour {@code "HH:MM"} clock to a day tick in {@code [0, 24000)}.
     *
     * @param clock the clock string, e.g. {@code "13:30"}
     * @return the day tick
     * @throws IllegalArgumentException if the format or range is invalid
     */
    public static int parseClock(String clock) {
        String trimmed = clock.trim();
        int colon = trimmed.indexOf(':');
        if (colon < 0) {
            throw new IllegalArgumentException("expected HH:MM, got '" + clock + "'");
        }
        int hour;
        int minute;
        try {
            hour = Integer.parseInt(trimmed.substring(0, colon).trim());
            minute = Integer.parseInt(trimmed.substring(colon + 1).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("expected HH:MM, got '" + clock + "'");
        }
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
            throw new IllegalArgumentException("hour must be 0-23 and minute 0-59, got '" + clock + "'");
        }
        int minuteTicks = Math.round(minute * (TICKS_PER_HOUR / 60.0f));
        int raw = hour * TICKS_PER_HOUR + minuteTicks - DAWN_OFFSET_TICKS;
        return Math.floorMod(raw, TICKS_PER_DAY);
    }

    /**
     * Formats a day tick as an in-game 24-hour {@code "HH:MM"} clock, the inverse of
     * {@link #parseClock(String)}. Minutes are truncated, never rounded up to 60.
     *
     * @param tick the day tick
     * @return the clock string, e.g. {@code "13:30"}
     */
    public static String formatTick(int tick) {
        int raw = Math.floorMod(tick + DAWN_OFFSET_TICKS, TICKS_PER_DAY);
        int hour = raw / TICKS_PER_HOUR;
        int minute = (raw % TICKS_PER_HOUR) * 60 / TICKS_PER_HOUR;
        return String.format("%02d:%02d", hour, minute);
    }

    /** @return true if {@code now} falls in the {@code [from, to)} window, handling overnight wrap */
    public static boolean contains(int from, int to, int now) {
        if (from == to) return false;
        return from < to ? now >= from && now < to : now >= from || now < to;
    }

    /**
     * Finds the stretches of the day no segment window covers. A schedule with an uncovered stretch
     * and no default segment leaves the NPC idle for it.
     *
     * @param segments the schedule's segments
     * @return the uncovered windows, at most one of which wraps past midnight; empty when the day is
     *         fully covered
     */
    public static List<Window> uncovered(List<ScheduleSegment> segments) {
        List<Window> covered = new ArrayList<>();
        for (ScheduleSegment segment : segments) {
            covered.addAll(pieces(segment.fromTick(), segment.toTick()));
        }
        if (covered.isEmpty()) return List.of(new Window(0, TICKS_PER_DAY));

        covered.sort(Comparator.comparingInt(Window::fromTick));
        List<Window> gaps = new ArrayList<>();
        int cursor = 0;
        for (Window window : covered) {
            if (window.fromTick() > cursor) gaps.add(new Window(cursor, window.fromTick()));
            cursor = Math.max(cursor, window.toTick());
        }
        if (cursor < TICKS_PER_DAY) gaps.add(new Window(cursor, TICKS_PER_DAY));

        // A gap touching both ends of the day is one window wrapping midnight, not two.
        if (gaps.size() > 1) {
            Window first = gaps.getFirst();
            Window last = gaps.getLast();
            if (first.fromTick() == 0 && last.toTick() == TICKS_PER_DAY) {
                gaps.removeLast();
                gaps.set(0, new Window(last.fromTick(), first.toTick()));
            }
        }
        return List.copyOf(gaps);
    }

    /**
     * @param fromA the first window's start tick
     * @param toA   the first window's end tick
     * @param fromB the second window's start tick
     * @param toB   the second window's end tick
     * @return true if the two windows share any tick; an empty window overlaps nothing
     */
    public static boolean overlaps(int fromA, int toA, int fromB, int toB) {
        for (Window a : pieces(fromA, toA)) {
            for (Window b : pieces(fromB, toB)) {
                if (a.fromTick() < b.toTick() && b.fromTick() < a.toTick()) return true;
            }
        }
        return false;
    }

    /** Splits a window into the one or two non-wrapping pieces it covers; empty when it covers nothing. */
    private static List<Window> pieces(int fromTick, int toTick) {
        int from = Math.floorMod(fromTick, TICKS_PER_DAY);
        int to = Math.floorMod(toTick, TICKS_PER_DAY);
        if (from == to) return List.of();
        return from < to
                ? List.of(new Window(from, to))
                : List.of(new Window(from, TICKS_PER_DAY), new Window(0, to));
    }

    /**
     * Selects the active segment for a day tick: the first segment whose window contains {@code now},
     * else the {@code defaultId} segment, else null.
     *
     * @param segments  the schedule's segments in priority order
     * @param now       the current day tick
     * @param defaultId the fallback segment id, or null
     * @return the active segment, or null if none match and no valid default exists
     */
    public static @Nullable ScheduleSegment activeSegment(
            List<ScheduleSegment> segments, int now, @Nullable String defaultId) {
        for (ScheduleSegment segment : segments) {
            if (contains(segment.fromTick(), segment.toTick(), now)) {
                return segment;
            }
        }
        if (defaultId != null) {
            for (ScheduleSegment segment : segments) {
                if (segment.id().equals(defaultId)) {
                    return segment;
                }
            }
        }
        return null;
    }
}
