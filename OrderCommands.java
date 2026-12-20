package dev.fishysmp;

import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Buy orders.
 *   /order <item> <amount> <priceEach>   create (money is held in escrow)
 *   /order cancel <id>                   cancel and refund the unfilled part
 *   /order list                          your orders
 *   /orders [search]                     browse all orders; click one to fill it from your inventory
 */
public final class OrderCommands implements CommandExecutor, TabCompleter {
    private final FishySMP plugin;

    public OrderCommands(FishySMP plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (!(s instanceof Player p)) {
            s.sendMessage("Players only.");
            return true;
        }
        if (cmd.getName().equalsIgnoreCase("orders")) {
            new OrdersMenu(plugin, p, a.length == 0 ? null : String.join(" ", a), 0, false).open(p);
            return true;
        }
        if (a.length == 0) {
            Util.msg(p, "&cUsage: /order <item> <amount> <priceEach>  &7| /order list | /order cancel <id> | /orders");
            return true;
        }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "list" -> new OrdersMenu(plugin, p, null, 0, true).open(p);
            case "cancel" -> {
                if (a.length < 2) { Util.msg(p, "&cUsage: /order cancel <id>"); return true; }
                try {
                    Store.Order o = plugin.store.order(Integer.parseInt(a[1]));
                    if (o == null || !o.owner.equals(p.getUniqueId())) Util.msg(p, "&cYou have no order with that id.");
                    else OrdersMenu.cancel(plugin, p, o);
                } catch (NumberFormatException e) {
                    Util.msg(p, "&cInvalid id.");
                }
            }
            case "create" -> create(p, Arrays.copyOfRange(a, 1, a.length));
            default -> create(p, a);
        }
        return true;
    }

    private void create(Player p, String[] a) {
        if (a.length < 3) {
            Util.msg(p, "&cUsage: /order <item> <amount> <priceEach>");
            return;
        }
        Material m = Material.matchMaterial(a[0]);
        if (m == null || m.isLegacy() || !m.isItem() || m.isAir()) {
            Util.msg(p, "&cUnknown item: &f" + a[0]);
            return;
        }
        int amount;
        double each;
        try {
            amount = Integer.parseInt(a[1]);
            each = Util.parseAmount(a[2]);
        } catch (NumberFormatException e) {
            Util.msg(p, "&cInvalid amount or price.");
            return;
        }
        int maxAmount = plugin.getConfig().getInt("orders.max-amount", 2304);
        if (amount < 1 || amount > maxAmount || each <= 0) {
            Util.msg(p, "&cAmount must be 1-" + maxAmount + " and price above 0.");
            return;
        }
        int maxOrders = plugin.getConfig().getInt("orders.max-orders", 10);
        long mine = plugin.store.orders.stream().filter(o -> o.owner.equals(p.getUniqueId())).count();
        if (mine >= maxOrders) {
            Util.msg(p, "&cYou can only have " + maxOrders + " active orders.");
            return;
        }
        double total = Util.round(each * amount);
        if (!plugin.store.take(p.getUniqueId(), total)) {
            Util.msg(p, "&cYou need &f" + Util.money(total) + " &cto place this order.");
            return;
        }
        Store.Order o = new Store.Order();
        o.id = plugin.store.newId();
        o.owner = p.getUniqueId();
        o.ownerName = p.getName();
        o.mat = m;
        o.remaining = amount;
        o.each = each;
        plugin.store.orders.add(o);
        Util.msg(p, "&aOrder placed: &f" + amount + "x " + Util.pretty(m) + " &aat &f" + Util.money(each)
                + " &aeach &7(" + Util.money(total) + " held). Items arrive in your inventory as people fill it.");
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        if (cmd.getName().equalsIgnoreCase("order")) {
            if (a.length == 1) {
                List<String> opts = new java.util.ArrayList<>(List.of("list", "cancel"));
                opts.addAll(materials(a[0]));
                return EcoCommands.filter(opts, a[0]).stream().limit(50).toList();
            }
        }
        return List.of();
    }

    private static List<String> materials(String prefix) {
        return Arrays.stream(Material.values())
                .filter(m -> !m.isLegacy() && m.isItem() && !m.isAir())
                .map(m -> m.name().toLowerCase(Locale.ROOT))
                .filter(n -> n.startsWith(prefix.toLowerCase(Locale.ROOT)))
                .limit(50).toList();
    }
}
