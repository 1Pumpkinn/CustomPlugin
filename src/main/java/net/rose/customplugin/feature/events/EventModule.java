package net.rose.customplugin.feature.events;

import net.rose.customplugin.feature.events.advent.PeppermintCandy;
import net.rose.customplugin.feature.events.capture.CapturePoint;
import net.rose.customplugin.feature.events.killtokenrain.KillTokenRain;
import net.rose.customplugin.feature.events.supplydrop.SupplyDrop;
import net.rose.customplugin.feature.events.ticket.EventTicket;
import net.rose.customplugin.feature.events.ticket.EventTicketCommand;
import net.rose.customplugin.feature.events.ticket.EventTicketListener;
import net.rose.customplugin.feature.spawn.SpawnZone;
import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;
import net.rose.customplugin.util.WeaponRewards;
import net.rose.customplugin.weapon.killtoken.KillToken;
import org.bukkit.plugin.java.JavaPlugin;

/** Server events (supply drop, capture the point, kill token rain) and the tickets that start them. */
public final class EventModule implements PluginModule {

    private final WeaponRewards weaponRewards;
    private final KillToken killToken;
    private final PeppermintCandy peppermintCandy;
    private final SpawnZone spawnZone;
    private EventManager manager;
    private KillTokenRain killTokenRain;

    public EventModule(WeaponRewards weaponRewards, KillToken killToken, PeppermintCandy peppermintCandy,
                       SpawnZone spawnZone) {
        this.weaponRewards = weaponRewards;
        this.killToken = killToken;
        this.peppermintCandy = peppermintCandy;
        this.spawnZone = spawnZone;
    }

    @Override
    public void enable(ModuleRegistrar registrar) {
        JavaPlugin plugin = registrar.plugin();
        // They start on their own (events.* in events.yml) or with /event.
        EventLocations locations = new EventLocations(plugin);
        manager = new EventManager(plugin);
        SupplyDrop supplyDrop = new SupplyDrop(plugin, locations, weaponRewards, killToken, peppermintCandy);
        registrar.listen(supplyDrop);
        manager.register(supplyDrop);
        CapturePoint capturePoint = new CapturePoint(plugin, locations, weaponRewards, killToken);
        registrar.listen(capturePoint);
        manager.register(capturePoint);
        killTokenRain = new KillTokenRain(plugin, killToken, spawnZone, locations);
        registrar.listen(killTokenRain);
        manager.register(killTokenRain);
        manager.start();
        registrar.bindWithTab("event", new EventCommand(manager, locations));

        // Event tickets: right-click one to start an event. /eventticket gives them out.
        EventTicket ticket = new EventTicket(plugin);
        registrar.listen(new EventTicketListener(plugin, ticket, manager));
        registrar.bindWithTab("eventticket", new EventTicketCommand(ticket, manager));
    }

    /** How many Kill Tokens a kill gives right now: more than 1 during a kill token rain. */
    public int tokensPerKill() {
        return killTokenRain == null ? 1 : killTokenRain.tokensPerKill();
    }

    @Override
    public void disable() {
        if (manager != null) manager.shutdown();
    }
}
