package dev.fishysmp;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** /ah [search]   /ah sell <price> */
public final class AhCommand implements CommandExecutor {
    private final FishySMP plugin;

    public AhCommand(FishySMP plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (!(s instanceof Player p)) {
            s.sendMessage("Players only.");
            return true;
        }
        if (a.length >= 1 && (a[0].equalsIgnoreCase("sell") || a[0].equalsIgnoreCase("list"))) {
            sell(p, a);
            return true;
        }
        new AhMenu(plugin, p, a.length == 0 ? null : String.join(" ", a), 0).open(p);
        return true;
    }

    private void sell(Player p, String[] a) {
        if (a.length < 2) {
            Util.msg(p, "&cUsage: /ah sell <price>  &7(hold the item; supports 1.5k, 2m ...)");
            return;
        }
        double price;
        try {
            price = Util.parseAmount(a[1]);
        } catch (NumberFormatException e) {
            Util.msg(p, "&cInvalid price.");
            return;
        }
        double max = plugin.getConfig().getDouble("ah.max-price", 1e12);
        if (price <= 0 || price > max) {
            Util.msg(p, "&cPrice must be between $0.01 and " + Util.money(max) + ".");
            return;
        }
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            Util.msg(p, "&cHold the item you want to sell.");
            return;
        }
        int limit = plugin.getConfig().getInt("ah.max-listings", 20);
        long mine = plugin.store.listings.stream().filter(l -> l.seller.equals(p.getUniqueId())).count();
        if (mine >= limit) {
            Util.msg(p, "&cYou can only have " + limit + " active listings.");
            return;
        }
        Store.Listing l = new Store.Listing();
        l.id = plugin.store.newId();
        l.seller = p.getUniqueId();
        l.sellerName = p.getName();
        l.item = Store.enc(hand.clone());
        l.mat = hand.getType();
        l.price = price;
        l.expires = System.currentTimeMillis() + plugin.getConfig().getLong("ah.duration-hours", 48) * 3_600_000L;
        plugin.store.listings.add(l);
        p.getInventory().setItemInMainHand(null);
        Util.msg(p, "&aListed &f" + hand.getAmount() + "x " + Util.pretty(hand.getType()) + " &afor &f" + Util.money(price) + "&a.");
    }
}
