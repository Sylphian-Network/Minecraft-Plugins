package net.sylphian.minecraft.npcs.command.admin;

import dev.jorel.commandapi.arguments.Argument;
import dev.jorel.commandapi.arguments.ArgumentSuggestions;
import dev.jorel.commandapi.arguments.LiteralArgument;
import dev.jorel.commandapi.arguments.StringArgument;
import dev.jorel.commandapi.executors.CommandArguments;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.sylphian.minecraft.npcs.SylphianNPCs;
import net.sylphian.minecraft.npcs.command.SubCommand;
import net.sylphian.minecraft.npcs.config.NpcPlacement;
import net.sylphian.minecraft.npcs.config.Schedule;
import net.sylphian.minecraft.npcs.config.ScheduleClock;
import net.sylphian.minecraft.npcs.config.ScheduleSegment;
import net.sylphian.minecraft.npcs.config.Waypoint;
import net.sylphian.minecraft.npcs.movement.ScheduleStatus;
import org.bukkit.command.CommandSender;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * {@code /sylphian-npcs schedule [npc] [at <HH:MM>]}: reports what every scheduled NPC is doing
 * right now, or dry-runs segment selection at an authored time without touching world time.
 */
public final class ScheduleSubCommand implements SubCommand {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private final SylphianNPCs plugin;

    public ScheduleSubCommand(SylphianNPCs plugin) {
        this.plugin = plugin;
    }

    @Override
    public Argument<?> branch() {
        return new LiteralArgument("schedule")
                .executes((CommandSender sender, CommandArguments ignored) -> live(sender, null))
                .then(new StringArgument("npc")
                        .replaceSuggestions(ArgumentSuggestions.strings(_ -> scheduledIds()))
                        .executes((CommandSender sender, CommandArguments args) ->
                                live(sender, (String) Objects.requireNonNull(args.get("npc"))))
                        .then(new LiteralArgument("at")
                                .then(new StringArgument("time")
                                        .replaceSuggestions(ArgumentSuggestions.strings(
                                                "00:00", "06:00", "12:00", "18:00", "22:00"))
                                        .executes((CommandSender sender, CommandArguments args) ->
                                                dryRun(sender,
                                                        (String) Objects.requireNonNull(args.get("npc")),
                                                        (String) Objects.requireNonNull(args.get("time")))))));
    }

    private void live(CommandSender sender, @Nullable String npcId) {
        List<ScheduleStatus> statuses = plugin.scheduleStatus().stream()
                .filter(status -> npcId == null || status.npcId().equals(npcId))
                .toList();

        if (statuses.isEmpty()) {
            sender.sendMessage(MINI.deserialize(npcId == null
                    ? "<gold>No placed NPC declares a schedule."
                    : "<gold>No scheduled placement for <white>" + safe(npcId) + "<gold>."));
            return;
        }

        for (ScheduleStatus status : statuses) {
            sender.sendMessage(MINI.deserialize("<yellow>--- schedule: <white>" + safe(status.npcId())
                    + " <gray>(" + safe(status.dimension()) + ")<yellow> ---"));
            if (status.dayTick() < 0) {
                sender.sendMessage(MINI.deserialize("<red>  world not loaded, schedule is not running"));
                continue;
            }
            sender.sendMessage(MINI.deserialize("<gray>  time      <white>"
                    + ScheduleClock.formatTick(status.dayTick())
                    + " <dark_gray>(tick " + status.dayTick() + ")"));
            sender.sendMessage(MINI.deserialize("<gray>  segment   " + (status.segmentId() == null
                    ? "<red>none active"
                    : "<white>" + safe(status.segmentId()))));
            sender.sendMessage(MINI.deserialize("<gray>  phase     <white>" + status.phase()));
            sender.sendMessage(MINI.deserialize("<gray>  available " + yesNo(status.available())));
            sender.sendMessage(MINI.deserialize("<gray>  position  <white>" + point(status.x(), status.y(), status.z())));
            if (status.anchor() != null) {
                sender.sendMessage(MINI.deserialize("<gray>  anchor    <white>" + point(status.anchor())
                        + " <dark_gray>(" + distance(status.distanceToAnchor()) + " away)"));
            }
            sender.sendMessage(MINI.deserialize("<gray>  viewers   <white>" + status.viewers()));
        }
    }

    private void dryRun(CommandSender sender, String npcId, String time) {
        int tick;
        try {
            tick = ScheduleClock.parseClock(time);
        } catch (IllegalArgumentException e) {
            sender.sendMessage(MINI.deserialize("<red>Invalid time: <gray>" + safe(e.getMessage())));
            return;
        }

        List<NpcPlacement> placements = plugin.currentConfig().placements().stream()
                .filter(placement -> placement.npcId().equals(npcId))
                .filter(placement -> placement.schedule() != null && !placement.schedule().segments().isEmpty())
                .toList();
        if (placements.isEmpty()) {
            sender.sendMessage(MINI.deserialize("<gold>No scheduled placement for <white>" + safe(npcId) + "<gold>."));
            return;
        }

        sender.sendMessage(MINI.deserialize("<yellow>--- <white>" + safe(npcId) + "<yellow> at <white>"
                + ScheduleClock.formatTick(tick) + " <dark_gray>(tick " + tick + ")<yellow> ---"));
        for (NpcPlacement placement : placements) {
            Schedule schedule = Objects.requireNonNull(placement.schedule());
            ScheduleSegment active = ScheduleClock.activeSegment(schedule.segments(), tick, schedule.defaultSegmentId());
            if (active == null) {
                sender.sendMessage(MINI.deserialize("<red>  no segment active<gray>: the NPC idles here, "
                        + "frozen and unavailable. Cover this time or set a default-segment."));
                continue;
            }
            boolean windowed = schedule.segments().stream()
                    .anyMatch(segment -> ScheduleClock.contains(segment.fromTick(), segment.toTick(), tick));
            sender.sendMessage(MINI.deserialize("<gray>  segment   <white>" + safe(active.id())
                    + " <dark_gray>(" + ScheduleClock.formatTick(active.fromTick())
                    + "-" + ScheduleClock.formatTick(active.toTick()) + ")"
                    + (windowed ? "" : " <gold>via default-segment")));
            sender.sendMessage(MINI.deserialize("<gray>  kind      <white>"
                    + (active.wander() ? "wander" : "stationed")));
            sender.sendMessage(MINI.deserialize("<gray>  available " + yesNo(active.available() && !active.wander())
                    + (active.available() && active.wander() ? " <gold>(ignored: wander segments are never available)" : "")));
            if (!active.wander()) {
                Waypoint anchor = active.anchor();
                sender.sendMessage(MINI.deserialize("<gray>  anchor    <white>" + (anchor == null
                        ? point(placement.x(), placement.y(), placement.z()) + " <dark_gray>(placement)"
                        : point(anchor))));
                sender.sendMessage(MINI.deserialize("<gray>  pose      <white>"
                        + active.pose().name().toLowerCase(Locale.ROOT)));
            }
        }
    }

    private String[] scheduledIds() {
        return plugin.currentConfig().placements().stream()
                .filter(placement -> placement.schedule() != null && !placement.schedule().segments().isEmpty())
                .map(NpcPlacement::npcId)
                .distinct()
                .toArray(String[]::new);
    }

    private static String yesNo(boolean value) {
        return value ? "<green>yes" : "<red>no";
    }

    private static String point(Waypoint waypoint) {
        return point(waypoint.x(), waypoint.y(), waypoint.z());
    }

    private static String point(double x, double y, double z) {
        return String.format("%.1f, %.1f, %.1f", x, y, z);
    }

    private static String distance(double blocks) {
        return String.format("%.1f blocks", blocks);
    }

    /** Escapes config-authored text so an id containing a tag cannot break the message. */
    private static String safe(@Nullable String text) {
        return text == null ? "" : MINI.escapeTags(text);
    }
}
