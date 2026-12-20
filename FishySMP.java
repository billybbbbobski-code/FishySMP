package dev.fishysmp;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

public final class FishySMP extends JavaPlugin implements Listener {
    public Store store;
    public AuctionManager auctions;
    public ScoreboardManager boards;
    public TpaCommands tpa;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Util.prefix = getConfig().getString("prefix", Util.prefix);

        store = new Store(this);
        store.load();
        auctions = new AuctionManager(this);
        boards = new ScoreboardManager(this);
        tpa = new TpaCommands(this);

        Shop shop = new Shop(this);
        reg("shop", shop);
        reg("sell", shop);

        EcoCommands eco = new EcoCommands(this);
        reg("balance", eco);
        reg("pay", eco);
        reg("baltop", eco);
        reg("eco", eco);

        reg("ah", new AhCommand(this));
        reg("rtp", new RtpCommand(this));

        AuctionCommand auction = new AuctionCommand(this);
        reg("auction", auction);
        reg("bid", auction);

        OrderCommands orders = new OrderCommands(this);
        reg("orders", orders);
        reg("order", orders);

        for (String c : new String[]{"tpa", "tpahere", "tpaccept", "tpdeny", "tpcancel"}) reg(c, tpa);
        reg("scoreboard", boards);

        Bukkit.getPluginManager().registerEvents(new MenuListener(), this);
        Bukkit.getPluginManager().registerEvents(this, this);

        // expire AH listings every 30s, autosave every 5 min
        Bukkit.getScheduler().runTaskTimer(this, () -> store.expireListings(), 600L, 600L);
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            store.flushAll();
            store.save();
        }, 6000L, 6000L);

        boards.start();
        for (Player p : Bukkit.getOnlinePlayers()) handleJoin(p); // /reload safety
    }

    @Override
    public void onDisable() {
        if (auctions != null) auctions.shutdown();
        if (store != null) {
            store.flushAll();
            store.save();
        }
    }

    private void reg(String name, CommandExecutor ex) {
        PluginCommand c = getCommand(name);
        if (c == null) {
            getLogger().warning("Command missing from plugin.yml: " + name);
            return;
        }
        c.setExecutor(ex);
        if (ex instanceof TabCompleter t) c.setTabCompleter(t);
    }

    private void handleJoin(Player p) {
        boolean first = !store.known(p.getUniqueId());
        store.seen(p);
        if (first) store.set(p.getUniqueId(), getConfig().getDouble("starting-balance", 1000));
        store.startSession(p.getUniqueId());
        store.deliver(p);
        boards.show(p);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        handleJoin(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        store.endSession(p.getUniqueId());
        boards.hide(p);
        tpa.clear(p);
    }
}
