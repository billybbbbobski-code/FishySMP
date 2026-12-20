package dev.fishysmp;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;

/** /balance /pay /baltop /eco */
public final class EcoCommands implements CommandExecutor, TabCompleter {
    private final FishySMP plugin;

    public EcoCommands(FishySMP plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        Store st = plugin.store;
        switch (cmd.getName().toLowerCase()) {
            case "balance" -> {
                UUID id;
                if (a.length > 0) {
                    id = st.find(a[0]);
                    if (id == null) { Util.msg(s, "&cUnknown player."); return true; }
                } else if (s instanceof Player p) {
                    id = p.getUniqueId();
                } else { s.sendMessage("Usage: /bal <player>"); return true; }
                double b = st.bal(id);
                Util.msg(s, "&f" + st.name(id) + "&7's balance: &a" + Util.money(b) + " &8(" + Util.full(b) + ")");
            }
            case "pay" -> {
                if (!(s instanceof Player p)) { s.sendMessage("Players only."); return true; }
                if (a.length < 2) { Util.msg(p, "&cUsage: /pay <player> <amount>"); return true; }
                UUID to = st.find(a[0]);
                if (to == null) { Util.msg(p, "&cUnknown player."); return true; }
                if (to.equals(p.getUniqueId())) { Util.msg(p, "&cYou can't pay yourself."); return true; }
                double amt;
                try { amt = Util.parseAmount(a[1]); } catch (NumberFormatException e) { Util.msg(p, "&cInvalid amount."); return true; }
                if (amt < 1) { Util.msg(p, "&cMinimum payment is $1."); return true; }
                if (!st.take(p.getUniqueId(), amt)) { Util.msg(p, "&cYou don't have enough money."); return true; }
                st.add(to, amt);
                Util.msg(p, "&aPaid &f" + Util.money(amt) + " &ato &f" + st.name(to) + "&a.");
                Player tp = Bukkit.getPlayer(to);
                if (tp != null) Util.msg(tp, "&a" + p.getName() + " &7sent you &a" + Util.money(amt) + "&7.");
            }
            case "baltop" -> {
                List<Map.Entry<UUID, Double>> top = st.allBalances().entrySet().stream()
                        .sorted(Map.Entry.<UUID, Double>comparingByValue().reversed()).limit(10).toList();
                Util.msg(s, "&6&lTop balances");
                int i = 1;
                for (Map.Entry<UUID, Double> e : top) {
                    Util.msg(s, "&e#" + i++ + " &f" + st.name(e.getKey()) + " &8- &a" + Util.money(e.getValue()));
                }
            }
            case "eco" -> {
                if (!s.hasPermission("fishysmp.admin")) { Util.msg(s, "&cNo permission."); return true; }
                if (a.length < 3) { Util.msg(s, "&cUsage: /eco <give|take|set> <player> <amount>"); return true; }
                UUID id = st.find(a[1]);
                if (id == null) { Util.msg(s, "&cUnknown player."); return true; }
                double amt;
                try { amt = Util.parseAmount(a[2]); } catch (NumberFormatException e) { Util.msg(s, "&cInvalid amount."); return true; }
                switch (a[0].toLowerCase()) {
                    case "give" -> st.add(id, amt);
                    case "take" -> st.set(id, st.bal(id) - amt);
                    case "set" -> st.set(id, amt);
                    default -> { Util.msg(s, "&cUsage: /eco <give|take|set> <player> <amount>"); return true; }
                }
                Util.msg(s, "&a" + st.name(id) + " now has &f" + Util.money(st.bal(id)) + "&a.");
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        String name = cmd.getName().toLowerCase();
        if (name.equals("eco") && a.length == 1) return filter(List.of("give", "take", "set"), a[0]);
        int playerArg = name.equals("eco") ? 2 : 1;
        if (a.length == playerArg && !name.equals("baltop")) {
            return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), a[a.length - 1]);
        }
        return List.of();
    }

    static List<String> filter(Collection<String> options, String prefix) {
        return options.stream().filter(o -> o.toLowerCase().startsWith(prefix.toLowerCase())).sorted().toList();
    }
}
