package dev.fishysmp;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * /shop  - DonutSMP-style: category menu -> item grid (paged) -> quantity menu with Confirm / Cancel
 * /sell  - sell held item, /sell all - sell everything sellable
 */
public final class Shop implements CommandExecutor {
    record Category(String key, String name, Material icon, Map<Material, Double> items) {}

    private static final int[] CAT_SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
    private static final int[] GRID = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43};
    private static final int MAX_QTY = 2304; // 36 stacks of 64

    private final FishySMP plugin;
    private final Map<String, Category> categories = new LinkedHashMap<>();
    private final Map<Material, Double> prices = new HashMap<>();
    private double sellRatio;

    public Shop(FishySMP plugin) {
        this.plugin = plugin;
        load();
    }

    private void load() {
        FileConfiguration cfg = plugin.getConfig();
        sellRatio = cfg.getDouble("shop.sell-ratio", 0.5);
        ConfigurationSection cs = cfg.getConfigurationSection("shop.categories");
        if (cs == null) return;
        for (String key : cs.getKeys(false)) {
            ConfigurationSection c = cs.getConfigurationSection(key);
            if (c == null) continue;
            Material icon = Material.matchMaterial(c.getString("icon", "CHEST"));
            Map<Material, Double> items = new LinkedHashMap<>();
            ConfigurationSection is = c.getConfigurationSection("items");
            if (is != null) for (String k : is.getKeys(false)) {
                Material m = Material.matchMaterial(k);
                if (m == null || !m.isItem()) {
                    plugin.getLogger().warning("Shop: unknown item " + k);
                    continue;
                }
                items.put(m, is.getDouble(k));
                prices.putIfAbsent(m, is.getDouble(k));
            }
            categories.put(key, new Category(key, c.getString("name", key), icon == null ? Material.CHEST : icon, items));
        }
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (!(s instanceof Player p)) {
            s.sendMessage("Players only.");
            return true;
        }
        if (cmd.getName().equalsIgnoreCase("shop")) new MainMenu().open(p);
        else sell(p, a.length > 0 && a[0].equalsIgnoreCase("all"));
        return true;
    }

    private void sell(Player p, boolean all) {
        PlayerInventory inv = p.getInventory();
        double total = 0;
        int count = 0;
        if (all) {
            for (int i = 0; i < 36; i++) {
                ItemStack it = inv.getItem(i);
                if (it == null || it.hasItemMeta()) continue;
                Double price = prices.get(it.getType());
                if (price == null) continue;
                total += price * sellRatio * it.getAmount();
                count += it.getAmount();
                inv.setItem(i, null);
            }
        } else {
            ItemStack it = inv.getItemInMainHand();
            Double price = it.getType().isAir() || it.hasItemMeta() ? null : prices.get(it.getType());
            if (price != null) {
                total = price * sellRatio * it.getAmount();
                count = it.getAmount();
                inv.setItemInMainHand(null);
            }
        }
        if (count == 0) {
            Util.msg(p, "&cNothing sellable. Hold a shop item, or use &f/sell all&c.");
            return;
        }
        total = Util.round(total);
        plugin.store.add(p.getUniqueId(), total);
        Util.msg(p, "&aSold &f" + count + " &aitem(s) for &f" + Util.money(total) + "&a.");
    }

    private void buy(Player p, Material m, int amount, double each) {
        double total = Util.round(each * amount);
        if (!plugin.store.take(p.getUniqueId(), total)) {
            Util.msg(p, "&cYou need &f" + Util.money(total) + "&c (you have " + Util.money(plugin.store.bal(p.getUniqueId())) + ").");
            return;
        }
        Store.hand(p, new ItemStack(m, amount));
        Util.msg(p, "&aBought &f" + amount + "x " + Util.pretty(m) + " &afor &f" + Util.money(total) + "&a.");
    }

    // ---------------------------------------------------------------- menus

    private abstract class ShopMenu extends Menu {
        ShopMenu(int rows, Component title) {
            super(rows, title);
        }

        void border() {
            ItemStack glass = Util.icon(Material.GRAY_STAINED_GLASS_PANE, " ");
            int size = inv.getSize();
            for (int i = 0; i < size; i++) {
                if (i < 9 || i >= size - 9 || i % 9 == 0 || i % 9 == 8) set(i, glass, null);
            }
        }
    }

    private final class MainMenu extends ShopMenu {
        MainMenu() {
            super(5, Util.c("&8Shop"));
            border();
            int i = 0;
            for (Category c : categories.values()) {
                if (i >= CAT_SLOTS.length) break;
                set(CAT_SLOTS[i++], Util.icon(c.icon(), c.name(),
                                "&7" + c.items().size() + " items", "", "&eClick to browse"),
                        e -> new CategoryMenu(c, 0).open((Player) e.getWhoClicked()));
            }
        }
    }

    private final class CategoryMenu extends ShopMenu {
        CategoryMenu(Category cat, int page) {
            super(6, Util.c("&8Shop &7» ").append(Util.c(cat.name())));
            border();
            List<Map.Entry<Material, Double>> list = new ArrayList<>(cat.items().entrySet());
            int pages = Math.max(1, (list.size() + GRID.length - 1) / GRID.length);
            int pg = Math.max(0, Math.min(page, pages - 1));

            for (int i = 0; i < GRID.length; i++) {
                int idx = pg * GRID.length + i;
                if (idx >= list.size()) break;
                Material m = list.get(idx).getKey();
                double price = list.get(idx).getValue();
                set(GRID[i], Util.icon(m, "&f" + Util.pretty(m),
                                "&7Price: &a" + Util.money(price),
                                "",
                                "&eClick to purchase"),
                        e -> new BuyMenu((Player) e.getWhoClicked(), cat, m, price, pg).open((Player) e.getWhoClicked()));
            }

            set(49, Util.icon(Material.ARROW, "&eBack", "&7Page " + (pg + 1) + "/" + pages),
                    e -> new MainMenu().open((Player) e.getWhoClicked()));
            if (pg > 0) {
                set(45, Util.icon(Material.ARROW, "&ePrevious page"),
                        e -> new CategoryMenu(cat, pg - 1).open((Player) e.getWhoClicked()));
            }
            if (pg < pages - 1) {
                set(53, Util.icon(Material.ARROW, "&eNext page"),
                        e -> new CategoryMenu(cat, pg + 1).open((Player) e.getWhoClicked()));
            }
        }
    }

    /** Quantity picker: red = less, green = more, Confirm / Cancel at the bottom. */
    private final class BuyMenu extends ShopMenu {
        private final Player viewer;
        private final Category cat;
        private final Material mat;
        private final double price;
        private final int backPage;
        private int qty = 1;

        BuyMenu(Player viewer, Category cat, Material mat, double price, int backPage) {
            super(4, Util.c("&8Buy &7» &8" + Util.pretty(mat)));
            this.viewer = viewer;
            this.cat = cat;
            this.mat = mat;
            this.price = price;
            this.backPage = backPage;
            render();
        }

        private void adjust(int delta) {
            qty = Math.max(1, Math.min(MAX_QTY, qty + delta));
            render();
        }

        private void setQty(int q) {
            qty = Math.max(1, Math.min(MAX_QTY, q));
            render();
        }

        private void render() {
            clear();
            border();
            double total = Util.round(price * qty);
            double bal = plugin.store.bal(viewer.getUniqueId());

            int[] steps = {64, 10, 1};
            for (int i = 0; i < steps.length; i++) {
                int step = steps[i];
                set(10 + i, Util.icon(Material.RED_STAINED_GLASS_PANE, "&c-" + step), e -> adjust(-step));
                set(16 - i, Util.icon(Material.LIME_STAINED_GLASS_PANE, "&a+" + step), e -> adjust(step));
            }

            ItemStack shown = Util.icon(mat, "&f" + Util.pretty(mat),
                    "&7Quantity: &f" + qty,
                    "&7Price each: &a" + Util.money(price),
                    "&7Total: &a" + Util.money(total));
            shown.setAmount(Math.max(1, Math.min(qty, shown.getMaxStackSize())));
            set(13, shown, null);

            set(21, Util.icon(Material.PAPER, "&eSet to 1"), e -> setQty(1));
            set(23, Util.icon(Material.PAPER, "&eSet to 64"), e -> setQty(64));

            set(29, Util.icon(Material.RED_STAINED_GLASS_PANE, "&cCancel", "&7Back to the shop"),
                    e -> new CategoryMenu(cat, backPage).open(viewer));
            set(33, Util.icon(Material.LIME_STAINED_GLASS_PANE, "&aConfirm purchase",
                            "&7Cost: &a" + Util.money(total),
                            "&7Your balance: &f" + Util.money(bal)),
                    e -> {
                        buy(viewer, mat, qty, price);
                        render();
                    });
        }
    }
}
