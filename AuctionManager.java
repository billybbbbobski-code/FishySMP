package dev.fishysmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayDeque;
import java.util.UUID;

/** Timed bidding auctions with a queue. Bids are held in escrow and refunded when outbid. */
public final class AuctionManager {
    static final class Auction {
        final UUID seller;
        final String sellerName;
        final ItemStack item;
        final double start;
        final int seconds;
        double bid;
        UUID bidder;
        String bidderName;
        long ends;

        Auction(UUID seller, String sellerName, ItemStack item, double start, int seconds) {
            this.seller = seller;
            this.sellerName = sellerName;
            this.item = item;
            this.start = start;
            this.seconds = seconds;
        }
    }

    private final FishySMP plugin;
    private final ArrayDeque<Auction> queue = new ArrayDeque<>();
    private Auction current;
    private long lastWarn = -1;

    public AuctionManager(FishySMP plugin) {
        this.plugin = plugin;
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    private boolean isSeller(UUID id) {
        return (current != null && current.seller.equals(id)) || queue.stream().anyMatch(a -> a.seller.equals(id));
    }

    public void start(Player p, double price, int seconds) {
        if (isSeller(p.getUniqueId())) {
            Util.msg(p, "&cYou already have an auction running or queued.");
            return;
        }
        if (queue.size() >= plugin.getConfig().getInt("auction.max-queue", 5)) {
            Util.msg(p, "&cThe auction queue is full. Try again soon.");
            return;
        }
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            Util.msg(p, "&cHold the item you want to auction.");
            return;
        }
        Auction a = new Auction(p.getUniqueId(), p.getName(), hand.clone(), price, seconds);
        p.getInventory().setItemInMainHand(null);
        if (current == null) {
            begin(a);
        } else {
            queue.add(a);
            Util.msg(p, "&aYour auction is queued &7(position " + queue.size() + ")&a.");
        }
    }

    private void begin(Auction a) {
        current = a;
        a.ends = System.currentTimeMillis() + a.seconds * 1000L;
        lastWarn = -1;
        Component msg = Util.c(Util.prefix + "&e" + a.sellerName + " &7is auctioning ")
                .append(a.item.displayName())
                .append(Util.c(" &7x" + a.item.getAmount() + " &8| &7start &a" + Util.money(a.start)
                        + " &8| &7" + a.seconds + "s &8| &e/bid <amount>"))
                .clickEvent(ClickEvent.suggestCommand("/bid "));
        Bukkit.broadcast(msg);
    }

    public void bid(Player p, double amount) {
        if (current == null) {
            Util.msg(p, "&cThere is no active auction.");
            return;
        }
        UUID id = p.getUniqueId();
        if (current.seller.equals(id)) {
            Util.msg(p, "&cYou can't bid on your own auction.");
            return;
        }
        double inc = plugin.getConfig().getDouble("auction.min-increment-percent", 5) / 100.0;
        double min = current.bidder == null ? current.start : Util.round(current.bid + Math.max(1, current.bid * inc));
        if (amount < min) {
            Util.msg(p, "&cMinimum bid is &f" + Util.money(min) + "&c.");
            return;
        }
        Store st = plugin.store;
        if (id.equals(current.bidder)) {
            // raising your own bid: refund the old hold, then re-take the new amount
            st.add(id, current.bid);
            if (!st.take(id, amount)) {
                st.take(id, current.bid);
                Util.msg(p, "&cYou don't have enough money.");
                return;
            }
        } else {
            if (!st.take(id, amount)) {
                Util.msg(p, "&cYou don't have enough money.");
                return;
            }
            if (current.bidder != null) {
                st.add(current.bidder, current.bid);
                Player old = Bukkit.getPlayer(current.bidder);
                if (old != null) Util.msg(old, "&cYou were outbid by &f" + p.getName() + " &cand got your &f"
                        + Util.money(current.bid) + " &cback.");
            }
        }
        current.bid = amount;
        current.bidder = id;
        current.bidderName = p.getName();
        if (current.ends - System.currentTimeMillis() < 10_000) current.ends = System.currentTimeMillis() + 10_000; // anti-snipe
        Bukkit.broadcast(Util.c(Util.prefix + "&e" + p.getName() + " &7bid &a" + Util.money(amount) + " &7on &f"
                + Util.pretty(current.item.getType()) + "&7."));
    }

    public void info(CommandSender s) {
        if (current == null) {
            Util.msg(s, "&7No active auction. Start one with &e/auction start <price> [seconds]&7.");
            return;
        }
        long left = Math.max(0, (current.ends - System.currentTimeMillis()) / 1000);
        Util.msg(s, "&6" + current.item.getAmount() + "x " + Util.pretty(current.item.getType()) + " &7by &f" + current.sellerName
                + " &8| &7" + (current.bidder == null ? "starting at &a" + Util.money(current.start)
                : "top bid &a" + Util.money(current.bid) + " &7by &f" + current.bidderName)
                + " &8| &7" + left + "s left &8| &7queued: &f" + queue.size());
    }

    public void cancel(Player p) {
        boolean admin = p.hasPermission("fishysmp.admin");
        if (current != null && (current.seller.equals(p.getUniqueId()) || admin)) {
            if (current.bidder != null && !admin) {
                Util.msg(p, "&cYou can't cancel an auction that already has bids.");
                return;
            }
            abort(current);
            current = null;
            Util.msg(p, "&aAuction cancelled.");
            return;
        }
        Auction mine = queue.stream().filter(a -> a.seller.equals(p.getUniqueId())).findFirst().orElse(null);
        if (mine != null) {
            queue.remove(mine);
            plugin.store.give(mine.seller, mine.item);
            Util.msg(p, "&aQueued auction cancelled and item returned.");
        } else {
            Util.msg(p, "&cYou have no auction to cancel.");
        }
    }

    private void abort(Auction a) {
        if (a.bidder != null) plugin.store.add(a.bidder, a.bid);
        plugin.store.give(a.seller, a.item);
    }

    private void tick() {
        if (current == null) {
            Auction next = queue.poll();
            if (next != null) begin(next);
            return;
        }
        long left = (current.ends - System.currentTimeMillis()) / 1000;
        if (left <= 0) {
            finish();
        } else if ((left == 30 || left == 10 || left == 5) && lastWarn != left) {
            lastWarn = left;
            Bukkit.broadcast(Util.c(Util.prefix + "&7Auction for &f" + Util.pretty(current.item.getType()) + " &7ends in &e"
                    + left + "s &7- " + (current.bidder == null ? "no bids yet" : "top bid &a" + Util.money(current.bid))
                    + " &8| &e/bid <amount>"));
        }
    }

    private void finish() {
        Auction a = current;
        current = null;
        String what = a.item.getAmount() + "x " + Util.pretty(a.item.getType());
        if (a.bidder == null) {
            plugin.store.give(a.seller, a.item);
            Bukkit.broadcast(Util.c(Util.prefix + "&7Auction for &f" + what + " &7ended with no bids."));
            return;
        }
        double tax = plugin.getConfig().getDouble("auction.tax-percent", 5) / 100.0;
        plugin.store.add(a.seller, Util.round(a.bid * (1 - tax)));
        plugin.store.give(a.bidder, a.item);
        Bukkit.broadcast(Util.c(Util.prefix + "&e" + a.bidderName + " &7won &f" + what + " &7for &a" + Util.money(a.bid)
                + " &7(seller: &f" + a.sellerName + "&7)."));
    }

    /** Called on shutdown: refund everything so nothing is lost. */
    public void shutdown() {
        if (current != null) {
            abort(current);
            current = null;
        }
        for (Auction a : queue) plugin.store.give(a.seller, a.item);
        queue.clear();
    }
}
