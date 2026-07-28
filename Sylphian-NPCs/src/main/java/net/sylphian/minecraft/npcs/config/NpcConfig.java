package net.sylphian.minecraft.npcs.config;

import com.github.retrooper.packetevents.protocol.entity.pose.EntityPose;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.sylphian.minecraft.npcs.item.ItemsBridge;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * Immutable holder for all NPC types, placements, and dialogues. Rebuilt on
 * reload and swapped by reference. Parsing is lenient: an invalid NPC, placement,
 * or dialogue entry is skipped and logged rather than aborting the load.
 *
 * @param npcs                        NPC types keyed by id
 * @param placements                  every placed NPC instance
 * @param dialogues                   dialogues keyed by id
 * @param viewRange                   render distance in blocks at which an NPC becomes visible to a player
 * @param eyeHeight                   assumed NPC eye height in blocks, used when rotating to look at a viewer
 * @param defaultInteractCooldownMillis default per-player interaction cooldown for NPCs that set none; 0 = none
 */
public record NpcConfig(
        Map<String, NpcDefinition> npcs,
        List<NpcPlacement> placements,
        Map<String, DialogueDefinition> dialogues,
        double viewRange,
        double eyeHeight,
        long defaultInteractCooldownMillis) {

    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private static final double DEFAULT_VIEW_RANGE = 48.0;
    private static final double DEFAULT_EYE_HEIGHT = 1.62;
    private static final int MAX_DIALOG_COLUMNS = 10;
    private static final MovementType DEFAULT_MOVEMENT_TYPE = MovementType.ROUTE;
    private static final double DEFAULT_MOVEMENT_SPEED = 2.0;

    private static final Map<String, EquipmentSlot> EQUIPMENT_SLOTS = Map.of(
            "head", EquipmentSlot.HEAD,
            "chest", EquipmentSlot.CHEST,
            "legs", EquipmentSlot.LEGS,
            "feet", EquipmentSlot.FEET,
            "hand", EquipmentSlot.HAND,
            "off-hand", EquipmentSlot.OFF_HAND,
            "offhand", EquipmentSlot.OFF_HAND);

    /**
     * Parses the whole NPC config.
     *
     * @param config the file configuration to read
     * @param logger the logger for warnings
     * @return the parsed, immutable holder
     */
    public static NpcConfig from(FileConfiguration config, Logger logger) {
        Map<String, NpcDefinition> npcs = parseNpcs(config.getConfigurationSection("npcs"), logger);
        Map<String, Snippet> snippets = parseSnippets(config.getConfigurationSection("snippets"), logger);
        Map<String, DialogueDefinition> dialogues =
                parseDialogues(config.getConfigurationSection("dialogues"), snippets, logger);
        List<NpcPlacement> placements = parsePlacements(config.getMapList("placements"), npcs.keySet(), logger);
        validateReferences(npcs, dialogues, logger);
        double viewRange = config.isSet("view-range") ? Math.max(1.0, config.getDouble("view-range")) : DEFAULT_VIEW_RANGE;
        double eyeHeight = config.isSet("eye-height") ? Math.max(0.0, config.getDouble("eye-height")) : DEFAULT_EYE_HEIGHT;
        long defaultCooldownMillis = secondsToMillis(config.getDouble("interact-cooldown-seconds", 0.0));
        return new NpcConfig(
                Collections.unmodifiableMap(npcs),
                Collections.unmodifiableList(placements),
                Collections.unmodifiableMap(dialogues),
                viewRange,
                eyeHeight,
                Math.max(0L, defaultCooldownMillis));
    }

    /** Converts a non-negative seconds value to milliseconds; a negative or unset value yields {@code -1}. */
    private static long secondsToMillis(double seconds) {
        return seconds > 0 ? Math.round(seconds * 1000.0) : (seconds == 0 ? 0L : -1L);
    }

    private static void validateReferences(
            Map<String, NpcDefinition> npcs, Map<String, DialogueDefinition> dialogues, Logger logger) {
        for (NpcDefinition npc : npcs.values()) {
            checkInteractionRefs(npc.interaction(), dialogues, "NPC '" + npc.id() + "'", logger);
        }
        for (DialogueDefinition dialogue : dialogues.values()) {
            for (DialogueNode node : dialogue.nodes().values()) {
                String where = "Dialogue '" + dialogue.id() + "' node '" + node.id() + "'";
                for (DialogueChoice choice : node.choices()) {
                    NpcAction action = choice.action();
                    if (action instanceof NpcAction.OpenDialogue(String dialogueId)) {
                        checkDialogueRef(dialogues, dialogueId, where, logger);
                    } else if (action instanceof NpcAction.GotoNode(String nodeId) && !dialogue.nodes().containsKey(nodeId)) {
                        logger.warning(where + " has 'goto: " + nodeId + "', which does not exist in this dialogue.");
                    }
                }
            }
        }
    }

    private static void checkInteractionRefs(
            @Nullable Interaction interaction, Map<String, DialogueDefinition> dialogues, String where, Logger logger) {
        if (interaction instanceof Interaction.Dialogue(String dialogueId)) {
            checkDialogueRef(dialogues, dialogueId, where, logger);
        } else if (interaction instanceof Interaction.Actions(List<NpcAction> actions)) {
            for (NpcAction action : actions) {
                if (action instanceof NpcAction.OpenDialogue(String dialogueId)) {
                    checkDialogueRef(dialogues, dialogueId, where, logger);
                }
            }
        }
    }

    private static void checkDialogueRef(
            Map<String, DialogueDefinition> dialogues, String dialogueId, String where, Logger logger) {
        if (!dialogues.containsKey(dialogueId)) {
            logger.warning(where + " references unknown dialogue '" + dialogueId + "'.");
        }
    }

    private static Map<String, NpcDefinition> parseNpcs(@Nullable ConfigurationSection section, Logger logger) {
        Map<String, NpcDefinition> npcs = new LinkedHashMap<>();
        if (section == null) {
            logger.warning("No 'npcs' section found in config.yml; no NPCs will be defined.");
            return npcs;
        }

        for (String id : section.getKeys(false)) {
            ConfigurationSection npc = section.getConfigurationSection(id);
            if (npc == null) {
                logger.warning("NPC '" + id + "' is not a section; skipping.");
                continue;
            }
            if (!id.matches("[a-z0-9._-]+")) {
                logger.warning("NPC '" + id + "' is not a valid id (allowed: a-z, 0-9, '.', '_', '-'); skipping.");
                continue;
            }

            String type = npc.getString("type");
            if (type == null || type.isBlank()) {
                logger.warning("NPC '" + id + "' has no 'type'; skipping.");
                continue;
            }

            Component name = npc.isString("name") ? MINI.deserialize(npc.getString("name", "")) : null;
            SkinSpec skin = parseSkin(npc.getConfigurationSection("skin"));
            boolean lookAtPlayers = npc.getBoolean("look-at-players", false);
            Map<EquipmentSlot, ItemStack> equipment =
                    parseEquipment(npc.getConfigurationSection("equipment"), id, logger);
            EntityPose pose = parsePose(npc.getString("pose"), id, logger);
            boolean swingOnInteract = npc.getBoolean("swing-on-interact", true);

            Interaction interaction = parseInteractSection(npc, "interact", id, logger);
            InteractionPolicy policy = parsePolicy(npc, id);

            npcs.put(id, new NpcDefinition(id, type.trim(), name, skin, lookAtPlayers, interaction,
                    equipment, pose, swingOnInteract, policy));
        }
        return npcs;
    }

    private static @Nullable SkinSpec parseSkin(@Nullable ConfigurationSection section) {
        if (section == null) return null;
        String player = section.getString("player");
        if (player != null && !player.isBlank()) {
            return new SkinSpec(null, null, player.trim());
        }
        String texture = section.getString("texture");
        String signature = section.getString("signature");
        if (texture != null && !texture.isBlank()) {
            return new SkinSpec(texture.trim(), signature == null ? "" : signature.trim(), null);
        }
        return null;
    }

    /** Parses {@code pose} to an {@link EntityPose}, warning and defaulting to {@code STANDING} when unset or unknown. */
    private static EntityPose parsePose(@Nullable String raw, String id, Logger logger) {
        if (raw == null || raw.isBlank()) return EntityPose.STANDING;
        try {
            return EntityPose.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            logger.warning("NPC '" + id + "' has unknown pose '" + raw.trim() + "'; using STANDING.");
            return EntityPose.STANDING;
        }
    }

    /** Parses an interaction section, warning if it is present but yields no dialogue or actions. */
    private static @Nullable Interaction parseInteractSection(
            ConfigurationSection npc, String key, String id, Logger logger) {
        ConfigurationSection section = npc.getConfigurationSection(key);
        if (section == null) return null;
        Interaction interaction = parseInteraction(section, id, logger);
        if (interaction == null) {
            logger.warning("NPC '" + id + "' has a '" + key
                    + "' section but no valid dialogue or actions; treating it as no-op.");
        }
        return interaction;
    }

    private static InteractionPolicy parsePolicy(ConfigurationSection npc, String id) {
        String permission = npc.getString("permission");
        if (permission != null && permission.isBlank()) permission = null;
        Component permissionMessage = npc.isString("permission-message")
                ? MINI.deserialize(npc.getString("permission-message", "")) : null;
        long cooldownMillis = npc.isSet("interact-cooldown-seconds")
                ? Math.max(0L, secondsToMillis(npc.getDouble("interact-cooldown-seconds"))) : -1L;
        Component cooldownMessage = npc.isString("cooldown-message")
                ? MINI.deserialize(npc.getString("cooldown-message", "")) : null;
        if (permission == null && permissionMessage == null && cooldownMillis == -1L && cooldownMessage == null) {
            return InteractionPolicy.NONE;
        }
        return new InteractionPolicy(permission == null ? null : permission.trim(),
                permissionMessage, cooldownMillis, cooldownMessage);
    }

    private static Map<EquipmentSlot, ItemStack> parseEquipment(
            @Nullable ConfigurationSection section, String id, Logger logger) {
        if (section == null) return Map.of();

        Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
        for (String slotName : section.getKeys(false)) {
            EquipmentSlot slot = EQUIPMENT_SLOTS.get(slotName.toLowerCase(Locale.ROOT));
            if (slot == null) {
                logger.warning("NPC '" + id + "' has unknown equipment slot '" + slotName + "'; skipping.");
                continue;
            }
            ItemStack item = resolveItem(section.getString(slotName), id, slotName, logger);
            if (item != null) {
                equipment.put(slot, item);
            }
        }
        return equipment.isEmpty() ? Map.of() : Collections.unmodifiableMap(equipment);
    }

    /** Resolves a vanilla {@code Material} or {@code namespace:id} custom item, or null (skip-and-log) if neither resolves. */
    private static @Nullable ItemStack resolveItem(@Nullable String ref, String id, String slotName, Logger logger) {
        if (ref == null || ref.isBlank()) {
            logger.warning("NPC '" + id + "' has no item for equipment slot '" + slotName + "'; skipping.");
            return null;
        }
        ref = ref.trim();

        Material material = Material.matchMaterial(ref);
        if (material != null && !material.isAir()) return new ItemStack(material);

        Optional<ItemStack> custom = ItemsBridge.resolve(ref);
        if (custom.isPresent()) return custom.get();

        logger.warning("NPC '" + id + "' has unresolved item '" + ref + "' for equipment slot '"
                + slotName + "'; skipping.");
        return null;
    }

    private static @Nullable Interaction parseInteraction(
            @Nullable ConfigurationSection section, String id, Logger logger) {
        if (section == null) return null;

        String dialogue = section.getString("dialogue");
        if (dialogue != null && !dialogue.isBlank()) {
            return new Interaction.Dialogue(qualify(dialogue.trim(), id));
        }

        List<NpcAction> actions = new ArrayList<>();
        for (String raw : section.getStringList("actions")) {
            NpcAction action = NpcAction.parse(raw);
            if (action == null) {
                logger.warning("NPC '" + id + "' has an unrecognised action '" + raw + "'; skipping that action.");
                continue;
            }
            if (action instanceof NpcAction.GotoNode || action instanceof NpcAction.Close) {
                logger.warning("NPC '" + id + "' interact action '" + raw
                        + "' only makes sense inside a dialogue choice; skipping that action.");
                continue;
            }
            actions.add(qualifyAction(action, id));
        }
        return actions.isEmpty() ? null : new Interaction.Actions(Collections.unmodifiableList(actions));
    }

    private static List<NpcPlacement> parsePlacements(
            List<Map<?, ?>> raw, java.util.Set<String> validNpcIds, Logger logger) {
        List<NpcPlacement> placements = new ArrayList<>();
        for (Map<?, ?> entry : raw) {
            String npcId = asString(entry.get("npc"));
            if (npcId == null) {
                logger.warning("A placement is missing 'npc'; skipping.");
                continue;
            }
            if (!validNpcIds.contains(npcId)) {
                logger.warning("Placement references unknown NPC '" + npcId + "'; skipping.");
                continue;
            }
            String dimension = asString(entry.get("dimension"));
            if (dimension == null) {
                logger.warning("Placement for NPC '" + npcId + "' is missing 'dimension'; skipping.");
                continue;
            }
            Double x = asDouble(entry.get("x"));
            Double y = asDouble(entry.get("y"));
            Double z = asDouble(entry.get("z"));
            if (x == null || y == null || z == null) {
                logger.warning("Placement for NPC '" + npcId + "' is missing x/y/z; skipping.");
                continue;
            }
            float yaw = asFloat(entry.get("yaw"), 0f);
            float pitch = asFloat(entry.get("pitch"), 0f);
            MovementSpec movement = parseMovement(entry.get("movement"), npcId, logger);
            Schedule schedule = parseSchedule(entry.get("schedule"), npcId, yaw, logger);
            placements.add(new NpcPlacement(npcId, dimension, x, y, z, yaw, pitch, movement, schedule));
        }
        return placements;
    }

    /** Parses a placement's {@code schedule} block, or null if absent or without a valid segment. */
    private static @Nullable Schedule parseSchedule(
            @Nullable Object raw, String npcId, float placementYaw, Logger logger) {
        if (!(raw instanceof Map<?, ?> map)) return null;
        if (!(map.get("segments") instanceof List<?> rawSegments)) {
            logger.warning("Placement for NPC '" + npcId + "' has a schedule with no 'segments'; ignoring it.");
            return null;
        }

        List<ScheduleSegment> segments = new ArrayList<>();
        for (Object element : rawSegments) {
            if (!(element instanceof Map<?, ?> segment)) {
                logger.warning("Placement for NPC '" + npcId + "' has a malformed schedule segment; skipping it.");
                continue;
            }
            ScheduleSegment parsed = parseSegment(segment, npcId, placementYaw, logger);
            if (parsed != null) segments.add(parsed);
        }
        if (segments.isEmpty()) {
            logger.warning("Placement for NPC '" + npcId + "' has a schedule with no valid segments; ignoring it.");
            return null;
        }

        String defaultSegment = asString(map.get("default-segment"));
        if (defaultSegment != null) {
            defaultSegment = defaultSegment.trim();
            String finalDefault = defaultSegment;
            if (segments.stream().noneMatch(s -> s.id().equals(finalDefault))) {
                logger.warning("Placement for NPC '" + npcId + "' schedule default-segment '" + defaultSegment
                        + "' matches no segment; ignoring the default.");
                defaultSegment = null;
            }
        }
        Component busyMessage = map.get("busy-message") instanceof String busy && !busy.isBlank()
                ? MINI.deserialize(busy) : null;
        return new Schedule(Collections.unmodifiableList(segments), defaultSegment, busyMessage);
    }

    private static @Nullable ScheduleSegment parseSegment(
            Map<?, ?> segment, String npcId, float placementYaw, Logger logger) {
        String id = asString(segment.get("id"));
        if (id == null || id.isBlank()) {
            logger.warning("Placement for NPC '" + npcId + "' has a schedule segment with no 'id'; skipping it.");
            return null;
        }
        id = id.trim();

        Integer fromTick = parseClock(segment.get("from"), npcId, id, "from", logger);
        Integer toTick = parseClock(segment.get("to"), npcId, id, "to", logger);
        if (fromTick == null || toTick == null) return null;

        boolean available = asBoolean(segment.get("available"), false);
        RestPose pose = parseRestPose(asString(segment.get("pose")), npcId, id, logger);
        Waypoint anchor = asWaypoint(segment.get("anchor"));
        float anchorYaw = asFloat(segment.get("anchor-yaw"), placementYaw);
        List<Waypoint> path = parseWaypoints(segment.get("path"), npcId, logger);
        List<Waypoint> waypoints = parseWaypoints(segment.get("waypoints"), npcId, logger);
        double speed = clampSpeed(asDouble(segment.get("speed")));
        boolean loop = asBoolean(segment.get("loop"), true);
        Component busyMessage = segment.get("busy-message") instanceof String busy && !busy.isBlank()
                ? MINI.deserialize(busy) : null;

        return new ScheduleSegment(id, fromTick, toTick, available, pose, anchor, anchorYaw,
                Collections.unmodifiableList(path), Collections.unmodifiableList(waypoints),
                speed, loop, busyMessage);
    }

    private static @Nullable Integer parseClock(
            @Nullable Object raw, String npcId, String segmentId, String key, Logger logger) {
        String value = asString(raw);
        if (value == null || value.isBlank()) {
            logger.warning("Placement for NPC '" + npcId + "' schedule segment '" + segmentId
                    + "' is missing '" + key + "'; skipping it.");
            return null;
        }
        try {
            return ScheduleClock.parseClock(value);
        } catch (IllegalArgumentException e) {
            logger.warning("Placement for NPC '" + npcId + "' schedule segment '" + segmentId
                    + "' has an invalid '" + key + "' time (" + e.getMessage() + "); skipping it.");
            return null;
        }
    }

    private static RestPose parseRestPose(@Nullable String raw, String npcId, String segmentId, Logger logger) {
        if (raw == null || raw.isBlank()) return RestPose.STAND;
        String value = raw.trim().toUpperCase(Locale.ROOT);
        RestPose pose = switch (value) {
            case "STAND", "STANDING" -> RestPose.STAND;
            case "SIT", "SITTING" -> RestPose.SIT;
            case "CROUCH", "CROUCHING", "SNEAK" -> RestPose.CROUCH;
            case "SLEEP", "SLEEPING" -> RestPose.SLEEP;
            case "SWIM", "SWIMMING" -> RestPose.SWIM;
            default -> null;
        };
        if (pose == null) {
            logger.warning("Placement for NPC '" + npcId + "' schedule segment '" + segmentId
                    + "' has unknown pose '" + raw.trim() + "'; using STAND.");
            return RestPose.STAND;
        }
        return pose;
    }

    private static @Nullable Waypoint asWaypoint(@Nullable Object raw) {
        if (!(raw instanceof Map<?, ?> point)) return null;
        Double x = asDouble(point.get("x"));
        Double y = asDouble(point.get("y"));
        Double z = asDouble(point.get("z"));
        return x == null || y == null || z == null ? null : new Waypoint(x, y, z);
    }

    /** Parses a placement's {@code movement} block, or null if absent or with fewer than two waypoints. */
    private static @Nullable MovementSpec parseMovement(@Nullable Object raw, String npcId, Logger logger) {
        if (!(raw instanceof Map<?, ?> map)) return null;
        MovementType type = parseMovementType(asString(map.get("type")), npcId, logger);
        double speed = clampSpeed(asDouble(map.get("speed")));
        boolean loop = asBoolean(map.get("loop"), true);
        List<Waypoint> waypoints = parseWaypoints(map.get("waypoints"), npcId, logger);
        if (waypoints.size() < 2) {
            if (!waypoints.isEmpty()) {
                logger.warning("Placement for NPC '" + npcId + "' has a movement route with fewer than two "
                        + "waypoints; the NPC will stay still.");
            }
            return null;
        }
        return new MovementSpec(type, speed, loop, Collections.unmodifiableList(waypoints));
    }

    private static MovementType parseMovementType(@Nullable String raw, String npcId, Logger logger) {
        if (raw == null || raw.isBlank()) return DEFAULT_MOVEMENT_TYPE;
        try {
            return MovementType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            logger.warning("Placement for NPC '" + npcId + "' has unknown movement type '" + raw.trim()
                    + "'; using ROUTE.");
            return DEFAULT_MOVEMENT_TYPE;
        }
    }

    private static double clampSpeed(@Nullable Double speed) {
        return speed == null || speed <= 0 ? DEFAULT_MOVEMENT_SPEED : speed;
    }

    private static List<Waypoint> parseWaypoints(@Nullable Object raw, String npcId, Logger logger) {
        if (!(raw instanceof List<?> list)) return List.of();
        List<Waypoint> waypoints = new ArrayList<>();
        for (Object element : list) {
            if (!(element instanceof Map<?, ?> point)) {
                logger.warning("Placement for NPC '" + npcId + "' has a malformed waypoint; skipping it.");
                continue;
            }
            Double wx = asDouble(point.get("x"));
            Double wy = asDouble(point.get("y"));
            Double wz = asDouble(point.get("z"));
            if (wx == null || wy == null || wz == null) {
                logger.warning("Placement for NPC '" + npcId + "' has a waypoint missing x/y/z; skipping it.");
                continue;
            }
            waypoints.add(new Waypoint(wx, wy, wz));
        }
        return waypoints;
    }

    private static Map<String, DialogueDefinition> parseDialogues(
            @Nullable ConfigurationSection section, Map<String, Snippet> snippets, Logger logger) {
        Map<String, DialogueDefinition> dialogues = new LinkedHashMap<>();
        if (section == null) return dialogues;

        for (String id : section.getKeys(false)) {
            ConfigurationSection dialogue = section.getConfigurationSection(id);
            if (dialogue == null) {
                logger.warning("Dialogue '" + id + "' is not a section; skipping.");
                continue;
            }
            ConfigurationSection nodesSection = dialogue.getConfigurationSection("nodes");
            if (nodesSection == null) {
                logger.warning("Dialogue '" + id + "' has no 'nodes'; skipping.");
                continue;
            }

            Map<String, DialogueNode> nodes = new LinkedHashMap<>();
            for (String nodeId : nodesSection.getKeys(false)) {
                ConfigurationSection nodeSection = nodesSection.getConfigurationSection(nodeId);
                if (nodeSection == null) continue;
                nodes.put(nodeId, parseNode(nodeId, nodeSection, id, snippets, logger));
            }
            if (nodes.isEmpty()) {
                logger.warning("Dialogue '" + id + "' has no valid nodes; skipping.");
                continue;
            }

            String entry = dialogue.getString("entry", nodes.keySet().iterator().next());
            if (!nodes.containsKey(entry)) {
                logger.warning("Dialogue '" + id + "' entry node '" + entry + "' does not exist; using the first node.");
                entry = nodes.keySet().iterator().next();
            }
            String title = dialogue.isString("title") ? dialogue.getString("title") : null;
            boolean closeWithEscape = dialogue.getBoolean("close-with-escape", true);
            int columns = clampColumns(dialogue.getInt("columns", 0));
            String exitLabel = dialogue.isString("exit-button") ? dialogue.getString("exit-button") : null;
            dialogues.put(id, new DialogueDefinition(
                    id, title, closeWithEscape, columns, exitLabel, entry, Collections.unmodifiableMap(nodes)));
        }
        return dialogues;
    }

    private static DialogueNode parseNode(
            String nodeId, ConfigurationSection section, String dialogueId,
            Map<String, Snippet> snippets, Logger logger) {
        int columns = clampColumns(section.getInt("columns", 0));
        int textWidth = Math.max(0, section.getInt("text-width", 0));

        List<String> lines = new ArrayList<>(section.getStringList("lines"));

        List<DialogueItemBody> items = new ArrayList<>();
        for (Map<?, ?> raw : section.getMapList("items")) {
            DialogueItemBody item = parseItemBody(raw, dialogueId, nodeId, logger);
            if (item != null) {
                items.add(item);
            }
        }

        String ownerPrefix = dialogueId.indexOf(':') >= 0 ? dialogueId.substring(0, dialogueId.indexOf(':')) : null;
        List<DialogueChoice> choices = parseChoices(
                section.getMapList("choices"), "Dialogue '" + dialogueId + "' node '" + nodeId + "'",
                ownerPrefix, logger);

        for (String snippetId : includeIds(section)) {
            Snippet snippet = snippets.get(snippetId);
            if (snippet == null) {
                logger.warning("Dialogue '" + dialogueId + "' node '" + nodeId
                        + "' includes unknown snippet '" + snippetId + "'; skipping the include.");
                continue;
            }
            lines.addAll(snippet.lines());
            choices.addAll(snippet.choices());
        }

        return new DialogueNode(nodeId, columns, textWidth,
                Collections.unmodifiableList(lines),
                Collections.unmodifiableList(items),
                Collections.unmodifiableList(choices));
    }

    private static List<String> includeIds(ConfigurationSection section) {
        if (section.isList("include")) {
            List<String> ids = new ArrayList<>();
            for (Object raw : section.getList("include", List.of())) {
                if (raw != null) ids.add(raw.toString());
            }
            return ids;
        }
        String single = section.getString("include");
        return single == null || single.isBlank() ? List.of() : List.of(single.trim());
    }

    private static List<DialogueChoice> parseChoices(
            List<Map<?, ?>> raw, String where, @Nullable String ownerPrefix, Logger logger) {
        List<DialogueChoice> choices = new ArrayList<>();
        for (Map<?, ?> entry : raw) {
            String label = asString(entry.get("label"));
            NpcAction action = NpcAction.parse(asString(entry.get("action")));
            if (label == null || action == null) {
                logger.warning(where + " has an invalid choice; skipping it.");
                continue;
            }
            String tooltip = asString(entry.get("tooltip"));
            int width = Math.max(0, asInt(entry.get("width"), 0));
            String showIf = asString(entry.get("show-if"));
            choices.add(new DialogueChoice(label, tooltip, width, qualifyAction(action, ownerPrefix), showIf));
        }
        return choices;
    }

    /**
     * Qualifies a bare dialogue reference with its owning NPC. A ref that already
     * carries an {@code npc:dialogue} prefix (or a null owner) is returned as-is.
     */
    private static String qualify(String dialogueRef, @Nullable String ownerPrefix) {
        if (ownerPrefix == null || dialogueRef.indexOf(':') >= 0) {
            return dialogueRef;
        }
        return ownerPrefix + ":" + dialogueRef;
    }

    private static NpcAction qualifyAction(NpcAction action, @Nullable String ownerPrefix) {
        if (action instanceof NpcAction.OpenDialogue(String dialogueId)) {
            return new NpcAction.OpenDialogue(qualify(dialogueId, ownerPrefix));
        }
        return action;
    }

    private static Map<String, Snippet> parseSnippets(@Nullable ConfigurationSection section, Logger logger) {
        Map<String, Snippet> snippets = new LinkedHashMap<>();
        if (section == null) return snippets;
        for (String id : section.getKeys(false)) {
            ConfigurationSection snippet = section.getConfigurationSection(id);
            if (snippet == null) continue;
            List<String> lines = new ArrayList<>(snippet.getStringList("lines"));
            List<DialogueChoice> choices = parseChoices(
                    snippet.getMapList("choices"), "Snippet '" + id + "'", null, logger);
            snippets.put(id, new Snippet(Collections.unmodifiableList(lines), Collections.unmodifiableList(choices)));
        }
        return snippets;
    }

    /** A reusable block of dialogue lines and choices, merged into a node via {@code include}. */
    private record Snippet(List<String> lines, List<DialogueChoice> choices) {
    }

    private static @Nullable DialogueItemBody parseItemBody(
            Map<?, ?> raw, String dialogueId, String nodeId, Logger logger) {
        String materialName = asString(raw.get("material"));
        Material material = materialName == null ? null : Material.matchMaterial(materialName);
        if (material == null) {
            logger.warning("Dialogue '" + dialogueId + "' node '" + nodeId
                    + "' has an item with an unknown material '" + materialName + "'; skipping it.");
            return null;
        }
        String text = asString(raw.get("text"));
        boolean showTooltip = asBoolean(raw.get("show-tooltip"), true);
        boolean showDecorations = asBoolean(raw.get("show-decorations"), true);
        int width = Math.max(0, asInt(raw.get("width"), 0));
        int height = Math.max(0, asInt(raw.get("height"), 0));
        return new DialogueItemBody(material, text, showTooltip, showDecorations, width, height);
    }

    private static int clampColumns(int columns) {
        return Math.clamp(columns, 0, MAX_DIALOG_COLUMNS);
    }

    private static @Nullable String asString(@Nullable Object value) {
        return value == null ? null : value.toString();
    }

    private static @Nullable Double asDouble(@Nullable Object value) {
        return value instanceof Number number ? number.doubleValue() : null;
    }

    private static int asInt(@Nullable Object value, int fallback) {
        return value instanceof Number number ? number.intValue() : fallback;
    }

    private static boolean asBoolean(@Nullable Object value, boolean fallback) {
        return value instanceof Boolean bool ? bool : fallback;
    }

    private static float asFloat(@Nullable Object value, float fallback) {
        return value instanceof Number number ? number.floatValue() : fallback;
    }
}
