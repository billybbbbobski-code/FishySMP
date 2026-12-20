package dev.fishysmp;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;

/** /auction start <price> [seconds] | bid <amount> | info | cancel      and  /bid <amount> */
public final class AuctionCommand implements CommandExecutor, TabCompleter {
    private final FishySMP plugin;

    public AuctionCommand(FishySMP plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        AuctionManager am = plugin.auctions;
        if (cmd.getName().equalsIgnoreCase("bid")) {
            if (!(s instanceof Player p)) { s.sendMessage("Players only."); return true; }
            bid(p, a, 0);
            return true;
        }
        if (a.length == 0 || a[0].equalsIgnoreCase("info")) {
            am.info(s);
            if (a.length == 0) Util.msg(s, "&7Usage: &e/auction start <price> [seconds]&7, &e/bid <amount>&7, &e/auction cancel");
            return true;
        }
        if (!(s instanceof Player p)) { s.sendMessage("Players only."); return true; }
        switch (a[0].toLowerCase()) {
            case "start" -> {
                if (a.length < 2) { Util.msg(p, "&cUsage: /auction start <startingPrice> [seconds]"); return true; }
                try {
                    double price = Util.parseAmount(a[1]);
                    int def = plugin.getConfig().getInt("auction.default-seconds", 60);
                    int max = plugin.getConfig().getInt("auction.max-seconds", 600);
                    int secs = a.length > 2 ? Integer.parseInt(a[2]) : def;
                    if (price <= 0) { Util.msg(p, "&cStarting price must be above 0."); return true; }
                    if (secs < 10 || secs > max) { Util.msg(p, "&cDuration must be 10-" + max + " seconds."); return true; }
                    am.start(p, price, secs);
                } catch (NumberFormatException e) {
                    Util.msg(p, "&cInvalid price or duration.");
                }
            }
            case "bid" -> bid(p, a, 1);
            case "cancel" -> am.cancel(p);
            default -> Util.msg(p, "&cUsage: /auction <start|bid|info|cancel>");
        }
        return true;
    }

    private void bid(Player p, String[] a, int idx) {
        if (a.length <= idx) { Util.msg(p, "&cUsage: /bid <amount>"); return; }
        try {
            plugin.auctions.bid(p, Util.parseAmount(a[idx]));
        } catch (NumberFormatException e) {
            Util.msg(p, "&cInvalid amount.");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        if (cmd.getName().equalsIgnoreCase("auction") && a.length == 1) {
            return EcoCommands.filter(List.of("start", "bid", "info", "cancel"), a[0]);
        }
        return List.of();
    }
}
