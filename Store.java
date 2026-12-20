package dev.fishysmp;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.*;

/** All persistent data: balances, playtime, AH listings, orders, undelivered items. */
public final class Store {
    public static final class Listing {
        public int id;
        public UUID seller;
        public String sellerName;
        public String item; // base64 ItemStack
        public Material mat;
        public double price;
        public long expires;
    }

    public static final class Order {
        public int id;
        public UUID owner;
        public String ownerName;
        public Material mat;
        public int remaining;
        public double each;
    }

    private final FishySMP plugin;
    private final File file;
    private final Map<UUID, Double> balances = new HashMap<>();
    private final Map<UUID, Long> playSeconds = new HashMap<>();
    private final Map<UUID, Long> sessionStart = new HashMap<>();
    private final Map<UUID, String> names = new HashMap<>();
    private final Map<UUID, List<String>> pending = new HashMap<>();
    public final Set<UUID> boardOff = new HashSet<>();
    public final List<Listing> listings = new ArrayList<>();
    public final List<Order> orders = new ArrayList<>();
    private int nextId = 1;

    public Store(FishySMP plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
    }

    // ---------- economy ----------
    public double bal(UUID id) { return balances.getOrDefault(id, 0.0); }
    public boolean known(UUID id) { return balances.containsKey(id); }
    public boolean has(UUID id, double a) { return bal(id) + 1e-9 >= a; }
    public void set(UUID id, double a) { balances.put(id, Util.round(Math.max(0, a))); }
    public void add(UUID id, double a) { set(id, bal(id) + a); }

    public boolean take(UUID id, double a) {
        if (!has(id, a)) return false;
        set(id, bal(id) - a);
        return true;
    }

    public Map<UUID, Double> allBalances() { return balances; }

    // ---------- names ----------
    public void seen(Player p) { names.put(p.getUniqueId(), p.getName()); }
    public String name(UUID id) { return names.getOrDefault(id, "Unknown"); }
    public Collection<String> allNames() { return names.values(); }

    public UUID find(String name) {
        Player p = Bukkit.getPlayerExact(name);
        if (p != null) return p.getUniqueId();
        for (Map.Entry<UUID, String> e : names.entrySet()) {
            if (e.getValue().equalsIgnoreCase(name)) return e.getKey();
        }
        return null;
    }

    // ---------- playtime ----------
    public void startSession(UUID id) { sessionStart.put(id, System.currentTimeMillis()); }

    public void flush(UUID id) {
        Long s = sessionStart.get(id);
        if (s == null) return;
        long secs = (System.currentTimeMillis() - s) / 1000;
        playSeconds.merge(id, secs, Long::sum);
        sessionStart.put(id, s + secs * 1000);
    }

    public void endSession(UUID id) {
        flush(id);
        sessionStart.remove(id);
    }

    public void flushAll() { new ArrayList<>(sessionStart.keySet()).forEach(this::flush); }

    public long playtime(UUID id) {
        long base = playSeconds.getOrDefault(id, 0L);
        Long s = sessionStart.get(id);
        return s == null ? base : base + (System.currentTimeMillis() - s) / 1000;
    }

    // ---------- items ----------
    public static String enc(ItemStack i) { return Base64.getEncoder().encodeToString(i.serializeAsBytes()); }
    public static ItemStack dec(String s) { return ItemStack.deserializeBytes(Base64.getDecoder().decode(s)); }

    public static void hand(Player p, ItemStack item) {
        p.getInventory().addItem(item).values()
                .forEach(left -> p.getWorld().dropItemNaturally(p.getLocation(), left));
    }

    /** Gives now if online, otherwise holds it until they join. */
    public void give(UUID id, ItemStack item) {
        Player p = Bukkit.getPlayer(id);
        if (p != null) {
            hand(p, item);
            return;
        }
        pending.computeIfAbsent(id, k -> new ArrayList<>()).add(enc(item));
    }

    public void deliver(Player p) {
        List<String> l = pending.remove(p.getUniqueId());
        if (l == null) return;
        for (String s : l) hand(p, dec(s));
        Util.msg(p, "&aYou received &f" + l.size() + " &aitem stack(s) from the market while you were away.");
    }

    // ---------- ids / listings ----------
    public int newId() { return nextId++; }

    public Listing listing(int id) {
        for (Listing l : listings) if (l.id == id) return l;
        return null;
    }

    public Order order(int id) {
        for (Order o : orders) if (o.id == id) return o;
        return null;
    }

    public void expireListings() {
        long now = System.currentTimeMillis();
        Iterator<Listing> it = listings.iterator();
        while (it.hasNext()) {
            Listing l = it.next();
            if (l.expires > now) continue;
            it.remove();
            give(l.seller, dec(l.item));
            Player p = Bukkit.getPlayer(l.seller);
            if (p != null) Util.msg(p, "&cYour listing of &f" + Util.pretty(l.mat) + " &chas expired and was returned.");
        }
    }

    // ---------- persistence ----------
    public void load() {
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        nextId = y.getInt("next-id", 1);

        ConfigurationSection ps = y.getConfigurationSection("players");
        if (ps != null) for (String k : ps.getKeys(false)) {
            UUID id = UUID.fromString(k);
            balances.put(id, ps.getDouble(k + ".balance"));
            playSeconds.put(id, ps.getLong(k + ".playtime"));
            String n = ps.getString(k + ".name");
            if (n != null) names.put(id, n);
            List<String> p = ps.getStringList(k + ".pending");
            if (!p.isEmpty()) pending.put(id, new ArrayList<>(p));
        }
        for (String s : y.getStringList("scoreboard-off")) boardOff.add(UUID.fromString(s));

        ConfigurationSection ls = y.getConfigurationSection("listings");
        if (ls != null) for (String k : ls.getKeys(false)) {
            Material m = Material.matchMaterial(ls.getString(k + ".mat", ""));
            if (m == null) continue;
            Listing l = new Listing();
            l.id = Integer.parseInt(k);
            l.seller = UUID.fromString(ls.getString(k + ".seller"));
            l.sellerName = ls.getString(k + ".seller-name", "?");
            l.item = ls.getString(k + ".item");
            l.mat = m;
            l.price = ls.getDouble(k + ".price");
            l.expires = ls.getLong(k + ".expires");
            listings.add(l);
        }
        ConfigurationSection os = y.getConfigurationSection("orders");
        if (os != null) for (String k : os.getKeys(false)) {
            Material m = Material.matchMaterial(os.getString(k + ".mat", ""));
            if (m == null) continue;
            Order o = new Order();
            o.id = Integer.parseInt(k);
            o.owner = UUID.fromString(os.getString(k + ".owner"));
            o.ownerName = os.getString(k + ".owner-name", "?");
            o.mat = m;
            o.remaining = os.getInt(k + ".remaining");
            o.each = os.getDouble(k + ".each");
            orders.add(o);
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("next-id", nextId);

        Set<UUID> ids = new HashSet<>(balances.keySet());
        ids.addAll(names.keySet());
        ids.addAll(playSeconds.keySet());
        ids.addAll(pending.keySet());
        for (UUID id : ids) {
            String k = "players." + id;
            y.set(k + ".name", names.get(id));
            y.set(k + ".balance", bal(id));
            y.set(k + ".playtime", playSeconds.getOrDefault(id, 0L));
            List<String> p = pending.get(id);
            if (p != null && !p.isEmpty()) y.set(k + ".pending", p);
        }
        y.set("scoreboard-off", boardOff.stream().map(UUID::toString).toList());

        for (Listing l : listings) {
            String k = "listings." + l.id;
            y.set(k + ".seller", l.seller.toString());
            y.set(k + ".seller-name", l.sellerName);
            y.set(k + ".item", l.item);
            y.set(k + ".mat", l.mat.name());
            y.set(k + ".price", l.price);
            y.set(k + ".expires", l.expires);
        }
        for (Order o : orders) {
            String k = "orders." + o.id;
            y.set(k + ".owner", o.owner.toString());
            y.set(k + ".owner-name", o.ownerName);
            y.set(k + ".mat", o.mat.name());
            y.set(k + ".remaining", o.remaining);
            y.set(k + ".each", o.each);
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("Could not save data.yml: " + ex.getMessage());
        }
    }
}
