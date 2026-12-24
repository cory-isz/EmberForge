package emberforge.ingamepanel.citest;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.plugin.java.JavaPlugin;

/** Only for the CI test server, never shipped: "paneltest PLAYER deny NODE" and "paneltest PLAYER reset". */
public final class PanelTestHelper extends JavaPlugin {
    private PermissionAttachment held;

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        Player p = Bukkit.getPlayerExact(args[0]);
        if (held != null) { held.remove(); held = null; }
        if (args[1].equals("deny")) held = p.addAttachment(this, args[2], false);
        getLogger().info("paneltest " + String.join(" ", args));
        return true;
    }
}
