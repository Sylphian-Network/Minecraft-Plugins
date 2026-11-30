package net.sylphian.minecraft.quests.support;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A headless {@link Player} backed by a dynamic proxy, recording the calls the quest
 * service makes. Only the handful of methods the service touches are implemented;
 * everything else returns a type-appropriate default.
 */
public final class FakePlayer {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final UUID uuid = UUID.randomUUID();
    private final String name;
    private final List<String> actionBars = new ArrayList<>();
    private final Player proxy;

    private World world;
    private int dialogsClosed;

    public FakePlayer(String name) {
        this.name = name;
        this.world = FakeWorld.of("world");
        this.proxy = (Player) Proxy.newProxyInstance(
                Player.class.getClassLoader(), new Class<?>[]{Player.class}, this::invoke);
    }

    public Player player() {
        return proxy;
    }

    public UUID uuid() {
        return uuid;
    }

    /** @return every action bar sent so far, as plain text */
    public List<String> actionBars() {
        return List.copyOf(actionBars);
    }

    /** @return the most recent action bar as plain text, or null if none was sent */
    public String lastActionBar() {
        return actionBars.isEmpty() ? null : actionBars.getLast();
    }

    public int dialogsClosed() {
        return dialogsClosed;
    }

    public void moveTo(World destination) {
        this.world = destination;
    }

    public World world() {
        return world;
    }

    public void clearActionBars() {
        actionBars.clear();
    }

    private Object invoke(Object ignoredProxy, Method method, Object[] args) {
        return switch (method.getName()) {
            case "getUniqueId" -> uuid;
            case "getName" -> name;
            case "getWorld" -> world;
            case "isOnline" -> true;
            case "closeDialog" -> {
                dialogsClosed++;
                yield null;
            }
            case "sendActionBar" -> {
                if (args != null && args.length == 1 && args[0] instanceof Component component) {
                    actionBars.add(PLAIN.serialize(component));
                }
                yield null;
            }
            case "equals" -> args != null && args.length == 1 && args[0] == proxy;
            case "hashCode" -> uuid.hashCode();
            case "toString" -> "FakePlayer(" + name + ")";
            default -> Defaults.forType(method.getReturnType());
        };
    }

    /** A headless {@link World} exposing only a key and a name. */
    public static final class FakeWorld {

        private FakeWorld() {
        }

        /** @return a world whose key is {@code minecraft:<name>} and whose name is {@code name} */
        public static World of(String name) {
            return of(NamespacedKey.minecraft(name), name);
        }

        /** @return a world with an explicit key, as a custom dimension would have */
        public static World of(String namespace, String key, String name) {
            return of(new NamespacedKey(namespace, key), name);
        }

        private static World of(NamespacedKey key, String name) {
            return (World) Proxy.newProxyInstance(
                    World.class.getClassLoader(), new Class<?>[]{World.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "getKey" -> key;
                        case "getName" -> name;
                        case "equals" -> args != null && args.length == 1 && args[0] == proxy;
                        case "hashCode" -> key.hashCode();
                        case "toString" -> "FakeWorld(" + name + ")";
                        default -> Defaults.forType(method.getReturnType());
                    });
        }
    }
}
