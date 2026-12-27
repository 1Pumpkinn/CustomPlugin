package net.rose.customplugin.feature.events;

import org.bukkit.Location;

import java.util.function.Consumer;

/** A timed event the server runs (a supply drop, a capture point). {@link EventManager} starts them on a timer; /event starts them by hand. */
public interface ServerEvent {

    /** The name used in /event ("supplydrop"). */
    String id();

    String displayName();

    /** The section under {@code events:} in config.yml ("supply-drop"). */
    String configKey();

    boolean isActive();

    /**
     * Starts the event.
     *
     * @param at    where it happens (the ground), or null for a random spot
     * @param reply told what happened, once: the success message or why it could not start
     */
    void start(Location at, Consumer<String> reply);

    /** Ends the event now, removing everything it put in the world. */
    void stop();

    /** One line for /event status. */
    String status();
}
