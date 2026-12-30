package net.rose.customplugin.weapon.disc;

import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

/** Tracks airborne discs and hats, one per player. */
public final class DiscFlights {

    private final Map<UUID, ZeusDiscFlight> flights = new HashMap<>();

    public boolean isFlying(Player player) {
        return flights.containsKey(player.getUniqueId());
    }

    /** Starts and tracks a flight. {@code launcher} receives the end callback. */
    public void launch(Player player, Function<Consumer<ZeusDiscFlight>, ZeusDiscFlight> launcher) {
        UUID id = player.getUniqueId();
        flights.put(id, launcher.apply(flight -> flights.remove(id, flight)));
    }

    /** Returns the player's disc immediately. */
    public void end(Player player) {
        ZeusDiscFlight flight = flights.get(player.getUniqueId());
        if (flight != null) flight.end();
    }

    /** Returns all discs on shutdown. */
    public void endAll() {
        for (ZeusDiscFlight flight : new ArrayList<>(flights.values())) {
            flight.end();
        }
    }
}
