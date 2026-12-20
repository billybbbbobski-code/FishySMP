package dev.fishysmp;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

final class OrdersMenu extends Menu {
    private final FishySMP plugin;
    private final Player viewer;
    private final String filter;
    private final boolean mineOnly;
    private int page;

    OrdersMenu(FishySMP plugin, Player viewer, String filter, int page, boolean mineOnly) {
        super(6, Util.c(mineOnly ? "&8Your Orders" : "&8Orders" + (filter == null ? "" : " &7» " + filter)));
        this.plugin = plugin;
        this.viewer = viewer;
        this.filter = filter;
        this.page = page;
        this.mineOnly = mineOnly;
        render();
    }

    private void render() {
        clear();
        Stream<Store.Order> stream = plugin.store.orders.stream();
        if (mineOnly) stream = stream.filter(o -> o.owner.equals(viewer.getUniqueId()));
        if (filter != null) stream = stream.filter(o -> Util.pretty(o.mat).toLowerCase().contains(filter.toLowerCase()));
        // best-paying orders first
        List<Store.Order> all = stream.sorted(Comparator.comparingDouble((Store.Order o) -> o.each).reversed()).toList();

        int pages = Math.max(1, (all.size() + 44) / 45);
        page = Math.max(0, Math.min(page, pages - 1));

        for (int i = 0; i < 45; i++) {
            int idx = page * 45 + i;
            if (idx >= all.size()) break;
            Store.Order o = all.get(idx);
            boolean own = o.owner.equals(viewer.getUniqueId());
            ItemStack it = new ItemStack(o.mat, Math.min(64, Math.max(1, o.remaining)));
            ItemMeta meta = it.getItemMeta();
            meta.displayName(Util.c("&f" + Util.pretty(o.mat)));
            meta.lore(List.of(
                    Util.c("&7Wanted: &f" + o.remaining),
                    Util.c("&7Pays: &a" + Util.money(o.each) + " &7each"),
                    Util.c("&7Total left: &a" + Util.money(o.each * o.remaining)),
                    Util.c("&7Buyer: &f" + o.ownerName),
                    Util.c(""),
                    Util.c(own ? "&cClick to cancel (refund unfilled part)" : "&eClick to fill from your inventory")));
            it.setItemMeta(meta);
            set(i, it, e -> click(o.id));
        }

        ItemStack glass = Util.icon(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 45; i < 54; i++) set(i, glass, null);
        if (page > 0) set(45, Util.icon(Material.ARROW, "&ePrevious page"), e -> { page--; render(); });
        set(49, Util.icon(Material.PAPER, "&fPage " + (page + 1) + "/" + pages,
                "&7" + all.size() + " orders", "&7Create: &e/order <item> <amount> <priceEach>"), null);
        if (page < pages - 1) set(53, Util.icon(Material.ARROW, "&eNext page"), e -> { page++; render(); });
    }

    private void click(int id) {
        Store.Order o = plugin.store.order(id);
        if (o == null) {
            Util.msg(viewer, "&cThat order no longer exists.");
            render();
            return;
        }
        if (o.owner.equals(viewer.getUniqueId())) cancel(plugin, viewer, o);
        else fill(o);
        render();
    }

    static void cancel(FishySMP plugin, Player p, Store.Order o) {
        plugin.store.orders.remove(o);
        double refund = Util.round(o.each * o.remaining);
        plugin.store.add(o.owner, refund);
        Util.msg(p, "&aOrder cancelled. Refunded &f" + Util.money(refund) + "&a.");
    }

    private void fill(Store.Order o) {
        PlayerInventory inv = viewer.getInventory();
        int taken = 0;
        // storage slots only (0-35): never touches armor/offhand; only plain, unmodified items count
        for (int i = 0; i < 36 && taken < o.remaining; i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || it.getType() != o.mat || it.hasItemMeta()) continue;
            int t = Math.min(it.getAmount(), o.remaining - taken);
            taken += t;
            if (t == it.getAmount()) inv.setItem(i, null);
            else it.setAmount(it.getAmount() - t);
        }
        if (taken == 0) {
            Util.msg(viewer, "&cYou don't have any plain &f" + Util.pretty(o.mat) + "&c to deliver.");
            return;
        }
        double pay = Util.round(o.each * taken);
        plugin.store.add(viewer.getUniqueId(), pay);
        o.remaining -= taken;
        if (o.remaining <= 0) plugin.store.orders.remove(o);
        plugin.store.give(o.owner, new ItemStack(o.mat, taken));

        Util.msg(viewer, "&aDelivered &f" + taken + "x " + Util.pretty(o.mat) + " &aand earned &f" + Util.money(pay) + "&a.");
        Player owner = Bukkit.getPlayer(o.owner);
        if (owner != null) {
            Util.msg(owner, "&f" + viewer.getName() + " &afilled &f" + taken + "x " + Util.pretty(o.mat)
                    + " &aof your order" + (o.remaining <= 0 ? " &7(complete)" : " &7(" + o.remaining + " left)") + "&a.");
        }
    }
}
