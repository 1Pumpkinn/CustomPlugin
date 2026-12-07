package net.rose.customPlugin.weapon.collar;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** /mutecollar - the player wearing the collar turns its jingle off (or back on) for everyone. */
public final class MuteCollarCommand implements CommandExecutor {

    private final Collar collar;

    public MuteCollarCommand(Collar collar) {
        this.collar = collar;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only players can use /" + label, NamedTextColor.RED));
            return true;
        }
        Boolean muted = collar.toggleMute(player);
        if (muted == null) {
            player.sendMessage(Component.text("You aren't wearing a collar.", NamedTextColor.RED));
            return true;
        }
        player.sendMessage(Component.text("Your collar is now " + (muted ? "muted" : "jingling again"),
                muted ? NamedTextColor.GRAY : NamedTextColor.GOLD));
        return true;
    }
}
