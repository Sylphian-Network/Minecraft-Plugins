package net.sylphian.minecraft.quests.support;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.sylphian.minecraft.quests.dialogue.DialogStyle;
import net.sylphian.minecraft.quests.dialogue.ScreenButton;
import net.sylphian.minecraft.quests.dialogue.ScreenRenderer;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Captures the screens the quest service shows, and lets a test click their buttons. */
public final class RecordingScreens implements ScreenRenderer {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    /**
     * One captured screen.
     *
     * @param title   the plain-text title
     * @param body    the plain-text body lines
     * @param buttons the buttons as shown
     */
    public record Screen(String title, List<String> body, List<ScreenButton> buttons) {

        /** @return the plain-text label of every button */
        public List<String> buttonLabels() {
            return buttons.stream().map(button -> PLAIN.serialize(button.label())).toList();
        }

        /** @return true if any body line contains {@code fragment} */
        public boolean bodyContains(String fragment) {
            return body.stream().anyMatch(line -> line.contains(fragment));
        }
    }

    private final List<Screen> shown = new ArrayList<>();

    @Override
    public void show(Player player, DialogStyle style, Component title,
                     List<Component> body, List<ScreenButton> buttons) {
        shown.add(new Screen(PLAIN.serialize(title),
                body.stream().map(PLAIN::serialize).toList(),
                List.copyOf(buttons)));
    }

    public List<Screen> shown() {
        return List.copyOf(shown);
    }

    public int count() {
        return shown.size();
    }

    public void clear() {
        shown.clear();
    }

    /** @return the most recently shown screen, or null if none was shown */
    public @Nullable Screen last() {
        return shown.isEmpty() ? null : shown.getLast();
    }

    /** @return the most recently shown screen, failing the test if none was shown */
    public Screen requireLast() {
        assertThat(shown).as("a screen should have been shown").isNotEmpty();
        return shown.getLast();
    }

    /**
     * Clicks a button on the most recent screen by its plain-text label.
     *
     * @param label the exact button label
     * @throws AssertionError if the latest screen has no such button
     */
    public void click(String label) {
        Screen screen = requireLast();
        for (ScreenButton button : screen.buttons()) {
            if (PLAIN.serialize(button.label()).equals(label)) {
                button.action().run();
                return;
            }
        }
        throw new AssertionError("No button '" + label + "' on screen '" + screen.title()
                + "'. Available: " + screen.buttonLabels());
    }
}
