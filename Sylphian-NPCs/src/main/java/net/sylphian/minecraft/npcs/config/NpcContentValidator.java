package net.sylphian.minecraft.npcs.config;

import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Aggregates cross-reference and render-time problems in a loaded {@link NpcConfig}
 * into a single list. Placements referencing unknown NPCs and unknown materials are
 * already dropped (and warned) at parse time; this checks the references that survive
 * parsing: NPC to dialogue, and dialogue choice {@code goto}/{@code dialogue} targets,
 * plus cross-file duplicate ids, unknown entity types, skinless player NPCs, and
 * dialogue text that would fail to parse as MiniMessage when the screen opens.
 */
public final class NpcContentValidator {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    // Far enough that an author almost certainly meant a different spot, not a walk across the map.
    private static final double FAR_ANCHOR_BLOCKS = 128.0;

    private NpcContentValidator() {
    }

    /**
     * @param config     the parsed NPC config
     * @param duplicates duplicate ids reported by {@link ContentLoader}
     * @return every finding, ERRORs and WARNs, in discovery order
     */
    public static List<Issue> validate(NpcConfig config, List<ContentLoader.Duplicate> duplicates) {
        List<Issue> issues = new ArrayList<>();

        for (ContentLoader.Duplicate duplicate : duplicates) {
            issues.add(new Issue(Issue.Severity.WARN, duplicate.kind() + " '" + duplicate.id() + "'",
                    "defined in both " + duplicate.firstFile() + " and " + duplicate.secondFile()
                            + "; the first is used"));
        }

        for (NpcDefinition npc : config.npcs().values()) {
            String where = "NPC '" + npc.id() + "'";
            if (!npc.isPlayer() && !entityTypeKnown(npc.type())) {
                issues.add(new Issue(Issue.Severity.WARN, where,
                        "has unknown entity type '" + npc.type() + "'; its placements are skipped"));
            }
            if (npc.isPlayer() && npc.skin() == null) {
                issues.add(new Issue(Issue.Severity.WARN, where,
                        "is a PLAYER type with no skin; it renders with the default skin"));
            }
            requireInteractionDialogues(config, npc.interaction(), where, issues);
        }

        for (NpcPlacement placement : config.placements()) {
            checkSchedule(placement, issues);
        }

        for (DialogueDefinition dialogue : config.dialogues().values()) {
            String dialogueWhere = "dialogue '" + dialogue.id() + "'";
            requireMini(dialogue.title(), dialogueWhere + " title", issues);
            requireMini(dialogue.exitLabel(), dialogueWhere + " exit-button", issues);
            for (DialogueNode node : dialogue.nodes().values()) {
                String where = dialogueWhere + " node '" + node.id() + "'";
                for (String line : node.lines()) {
                    requireMini(line, where + " line", issues);
                }
                for (DialogueItemBody item : node.items()) {
                    requireMini(item.text(), where + " item text", issues);
                }
                for (DialogueChoice choice : node.choices()) {
                    requireMini(choice.label(), where + " choice label", issues);
                    requireMini(choice.tooltip(), where + " choice tooltip", issues);
                    switch (choice.action()) {
                        case NpcAction.OpenDialogue(String dialogueId) ->
                                requireDialogue(config, dialogueId, where, issues);
                        case NpcAction.GotoNode(String nodeId) -> {
                            if (!dialogue.nodes().containsKey(nodeId)) {
                                issues.add(new Issue(Issue.Severity.ERROR, where,
                                        "'goto: " + nodeId + "' does not exist in this dialogue"));
                            }
                        }
                        default -> {
                        }
                    }
                }
            }
        }
        return issues;
    }

    private static void checkSchedule(NpcPlacement placement, List<Issue> issues) {
        Schedule schedule = placement.schedule();
        if (schedule == null) return;
        String where = "NPC '" + placement.npcId() + "' schedule";
        if (placement.movement() != null) {
            issues.add(new Issue(Issue.Severity.WARN, where,
                    "is set alongside 'movement'; the schedule wins and 'movement' is ignored"));
        }
        Set<String> ids = new HashSet<>();
        for (ScheduleSegment segment : schedule.segments()) {
            if (!ids.add(segment.id())) {
                issues.add(new Issue(Issue.Severity.WARN, where,
                        "has a duplicate segment id '" + segment.id() + "'"));
            }
            checkSegment(placement, segment, where + " segment '" + segment.id() + "'", issues);
        }

        checkCoverage(schedule, where, issues);
        checkOverlaps(schedule, where, issues);
    }

    private static void checkSegment(
            NpcPlacement placement, ScheduleSegment segment, String where, List<Issue> issues) {
        if (segment.waypoints().size() == 1) {
            issues.add(new Issue(Issue.Severity.WARN, where,
                    "has a single waypoint; it will settle in place (a wander needs 2 or more)"));
        }
        if (segment.fromTick() == segment.toTick()) {
            issues.add(new Issue(Issue.Severity.ERROR, where,
                    "has 'from' equal to 'to', so its window is empty and it never activates; "
                            + "for a whole day use one segment plus 'default-segment'"));
        }
        if (segment.wander()) {
            if (segment.available()) {
                issues.add(new Issue(Issue.Severity.WARN, where,
                        "sets 'available: true' on a wander segment; a wandering NPC is never available"));
            }
            if (segment.pose() != RestPose.STAND) {
                issues.add(new Issue(Issue.Severity.WARN, where,
                        "sets 'pose: " + segment.pose().name().toLowerCase(Locale.ROOT)
                                + "' on a wander segment; a rest pose only applies once settled"));
            }
        } else if (segment.anchor() != null) {
            double distance = distance(segment.anchor(), placement);
            if (distance > FAR_ANCHOR_BLOCKS) {
                issues.add(new Issue(Issue.Severity.WARN, where,
                        "has an anchor " + Math.round(distance) + " blocks from the placement; "
                                + "the NPC walks the whole way when this segment starts"));
            }
        }
    }

    private static void checkCoverage(Schedule schedule, String where, List<Issue> issues) {
        if (schedule.defaultSegmentId() != null) return;
        for (ScheduleClock.Window gap : ScheduleClock.uncovered(schedule.segments())) {
            issues.add(new Issue(Issue.Severity.WARN, where,
                    "covers no segment from " + ScheduleClock.formatTick(gap.fromTick())
                            + " to " + ScheduleClock.formatTick(gap.toTick())
                            + "; the NPC idles there, frozen and unavailable. Extend a window or set "
                            + "'default-segment'"));
        }
    }

    private static void checkOverlaps(Schedule schedule, String where, List<Issue> issues) {
        List<ScheduleSegment> segments = schedule.segments();
        for (int i = 0; i < segments.size(); i++) {
            ScheduleSegment earlier = segments.get(i);
            for (int j = i + 1; j < segments.size(); j++) {
                ScheduleSegment later = segments.get(j);
                if (ScheduleClock.overlaps(earlier.fromTick(), earlier.toTick(),
                        later.fromTick(), later.toTick())) {
                    issues.add(new Issue(Issue.Severity.WARN, where,
                            "has overlapping segments '" + earlier.id() + "' and '" + later.id()
                                    + "'; '" + earlier.id() + "' wins for the whole overlap"));
                }
            }
        }
    }

    private static double distance(Waypoint anchor, NpcPlacement placement) {
        double dx = anchor.x() - placement.x();
        double dy = anchor.y() - placement.y();
        double dz = anchor.z() - placement.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static void requireInteractionDialogues(
            NpcConfig config, @Nullable Interaction interaction, String where, List<Issue> issues) {
        switch (interaction) {
            case Interaction.Dialogue(String dialogueId) -> requireDialogue(config, dialogueId, where, issues);
            case Interaction.Actions(List<NpcAction> actions) -> {
                for (NpcAction action : actions) {
                    if (action instanceof NpcAction.OpenDialogue(String dialogueId)) {
                        requireDialogue(config, dialogueId, where, issues);
                    }
                }
            }
            case null -> {
            }
        }
    }

    private static void requireDialogue(NpcConfig config, String dialogueId, String where, List<Issue> issues) {
        if (!config.dialogues().containsKey(dialogueId)) {
            issues.add(new Issue(Issue.Severity.ERROR, where, "references unknown dialogue '" + dialogueId + "'"));
        }
    }

    private static void requireMini(@Nullable String raw, String where, List<Issue> issues) {
        if (raw == null || raw.isBlank()) return;
        try {
            MINI.deserialize(raw);
        } catch (RuntimeException e) {
            issues.add(new Issue(Issue.Severity.ERROR, where, "has invalid MiniMessage: " + e.getMessage()));
        }
    }

    /** Mirrors the renderer's type resolution: a plain or {@code minecraft:}-prefixed entity name. */
    private static boolean entityTypeKnown(String type) {
        String name = type.toLowerCase(Locale.ROOT);
        return EntityTypes.getByName(name) != null || EntityTypes.getByName("minecraft:" + name) != null;
    }
}
