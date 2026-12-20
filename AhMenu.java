package dev.fishysmp;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class AhMenu extends Menu {
    private final FishySMP plugin;
    private final Player viewer;
    private final String filter;
    private int page;

    AhMenu(FishySMP plugin, Player viewer, String filter, int page) {
        super(6, Util.c("&8Auction House" + (filter == null ? "" : " &7» " + filter)));
        this.plugin = plugin;
        this.viewer = viewer;
        this.filter = filter;
        this.page = page;
        render();
    }

    private void render() {
        clear();
        long now = System.currentTimeMillis();
        List<Store.Listing> all = plugin.store.listings.stream()
                .filter(l -> filter == null || Util.pretty(l.mat).toLowerCase().contains(filter.toLowerCase()))
                .sorted(Comparator.comparingLong((Store.Listing l) -> l.expires).reversed())
                .toList();
        int pages = Math.max(1, (all.size() + 44) / 45);
        page = Math.max(0, Math.min(page, pages - 1));

        for (int i = 0; i < 45; i++) {
            int idx = page * 45 + i;
            if (idx >= all.size()) break;
            Store.Listing l = all.get(idx);
            boolean own = l.seller.equals(viewer.getUniqueId());

            ItemStack it = Store.dec(l.item);
            ItemMeta meta = it.getItemMeta();
            List<Component> lore = meta.hasLore() ? new ArrayList<>(meta.lore()) : new ArrayList<>();
            lore.add(Component.empty());
            lore.add(Util.c("&7Price: &a" + Util.money(l.price)));
            lore.add(Util.c("&7Seller: &f" + l.sellerName));
            lore.add(Util.c("&7Expires in: &f" + Util.duration((l.expires - now) / 1000)));
            lore.add(Util.c(own ? "&cClick to cancel your listing" : "&eClick to buy"));
            meta.lore(lore);
            it.setItemMeta(meta);
            set(i, it, e -> click(l.id));
        }

        ItemStack glass = Util.icon(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 45; i < 54; i++) set(i, glass, null);
        if (page > 0) set(45, Util.icon(Material.ARROW, "&ePrevious page"), e -> { page--; render(); });
        set(49, Util.icon(Material.PAPER, "&fPage " + (page + 1) + "/" + pages,
                "&7" + all.size() + " listings", "&7Sell: &e/ah sell <price>", "&7Search: &e/ah <item>"), null);
        if (page < pages - 1) set(53, Util.icon(Material.ARROW, "&eNext page"), e -> { page++; render(); });
    }

    private void click(int id) {
        Store st = plugin.store;
        Store.Listing l = st.listing(id);
        if (l == null) {
            Util.msg(viewer, "&cThat listing is no longer available.");
            render();
            return;
        }
        if (l.seller.equals(viewer.getUniqueId())) {
            st.listings.remove(l);
            st.give(viewer.getUniqueId(), Store.dec(l.item));
            Util.msg(viewer, "&aListing cancelled and item returned.");
            render();
            return;
        }
        if (!st.take(viewer.getUniqueId(), l.price)) {
            Util.msg(viewer, "&cYou need &f" + Util.money(l.price) + "&c.");
            return;
        }
        st.listings.remove(l);
        double tax = plugin.getConfig().getDouble("ah.tax-percent", 5) / 100.0;
        st.add(l.seller, Util.round(l.price * (1 - tax)));

        ItemStack item = Store.dec(l.item);
        Store.hand(viewer, item);
        String what = item.getAmount() + "x " + Util.pretty(l.mat);
        Util.msg(viewer, "&aBought &f" + what + " &afor &f" + Util.money(l.price) + "&a.");
        Player seller = Bukkit.getPlayer(l.seller);
        if (seller != null) {
            Util.msg(seller, "&f" + viewer.getName() + " &abought your &f" + what + " &afor &f" + Util.money(l.price) + "&a.");
        }
        render();
    }
}
