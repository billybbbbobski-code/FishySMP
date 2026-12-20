package dev.fishysmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;

/** /tpa /tpahere /tpaccept /tpdeny /tpcancel (with expiry and a stand-still warmup) */
public final class TpaCommands implements CommandExecutor, TabCompleter {
    record Req(UUID from, UUID to, boolean here, long expires) {}

    private final FishySMP plugin;
    // target -> (sender -> request)
    private final Map<UUID, Map<UUID, Req>> incoming = new HashMap<>();

    public TpaCommands(FishySMP plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (!(s instanceof Player p)) {
            s.sendMessage("Players only.");
            return true;
        }
        switch (cmd.getName().toLowerCase()) {
            case "tpa" -> request(p, a, false);
            case "tpahere" -> request(p, a, true);
            case "tpaccept" -> respond(p, a, true);
            case "tpdeny" -> respond(p, a, false);
            case "tpcancel" -> cancel(p);
        }
        return true;
    }

    private void request(Player p, String[] a, boolean here) {
        if (a.length < 1) {
            Util.msg(p, "&cUsage: /" + (here ? "tpahere" : "tpa") + " <player>");
            return;
        }
        Player t = Bukkit.getPlayerExact(a[0]);
        if (t == null) { Util.msg(p, "&cThat player isn't online."); return; }
        if (t.equals(p)) { Util.msg(p, "&cYou can't teleport to yourself."); return; }

        long timeout = plugin.getConfig().getLong("tpa.timeout-seconds", 60);
        incoming.computeIfAbsent(t.getUniqueId(), k -> new LinkedHashMap<>())
                .put(p.getUniqueId(), new Req(p.getUniqueId(), t.getUniqueId(), here, System.currentTimeMillis() + timeout * 1000));

        Util.msg(p, "&aRequest sent to &f" + t.getName() + "&a. It expires in &f" + timeout + "s&a.");
        Component m = Util.c(Util.prefix + "&f" + p.getName() + " &7"
                        + (here ? "wants you to teleport to them. " : "wants to teleport to you. "))
                .append(Util.c("&a&l[ACCEPT]").clickEvent(ClickEvent.runCommand("/tpaccept " + p.getName())))
                .append(Component.space())
                .append(Util.c("&c&l[DENY]").clickEvent(ClickEvent.runCommand("/tpdeny " + p.getName())));
        t.sendMessage(m);
    }

    private void respond(Player p, String[] a, boolean accept) {
        Map<UUID, Req> m = incoming.get(p.getUniqueId());
        long now = System.currentTimeMillis();
        if (m != null) m.values().removeIf(r -> r.expires() < now);
        if (m == null || m.isEmpty()) {
            Util.msg(p, "&cYou have no pending teleport requests.");
            return;
        }
        Req r = null;
        if (a.length > 0) {
            UUID id = plugin.store.find(a[0]);
            if (id != null) r = m.get(id);
            if (r == null) { Util.msg(p, "&cNo pending request from that player."); return; }
        } else {
            for (Req x : m.values()) r = x; // most recent
        }
        m.remove(r.from());
        Player from = Bukkit.getPlayer(r.from());
        if (from == null) { Util.msg(p, "&cThat player went offline."); return; }

        if (!accept) {
            Util.msg(p, "&cDenied the request from &f" + from.getName() + "&c.");
            Util.msg(from, "&f" + p.getName() + " &cdenied your teleport request.");
            return;
        }
        Util.msg(p, "&aAccepted the request from &f" + from.getName() + "&a.");
        Util.msg(from, "&f" + p.getName() + " &aaccepted your teleport request.");
        Player mover = r.here() ? p : from;
        Player dest = r.here() ? from : p;
        teleport(mover, dest);
    }

    private void cancel(Player p) {
        boolean any = false;
        for (Map<UUID, Req> m : incoming.values()) any |= m.remove(p.getUniqueId()) != null;
        Util.msg(p, any ? "&aYour outgoing teleport requests were cancelled." : "&cYou have no outgoing requests.");
    }

    private void teleport(Player mover, Player dest) {
        int warmup = plugin.getConfig().getInt("tpa.warmup-seconds", 0);
        if (warmup <= 0) {
            mover.teleportAsync(dest.getLocation());
            Util.msg(mover, "&aTeleported!");
            return;
        }
        var start = mover.getLocation();
        Util.msg(mover, "&7Teleporting in &f" + warmup + "s&7. Don't move!");
        new BukkitRunnable() {
            int left = warmup;

            @Override
            public void run() {
                if (!mover.isOnline() || !dest.isOnline()) { cancel(); return; }
                var now = mover.getLocation();
                if (!now.getWorld().equals(start.getWorld()) || now.distanceSquared(start) > 0.5) {
                    Util.msg(mover, "&cTeleport cancelled because you moved.");
                    cancel();
                    return;
                }
                if (--left <= 0) {
                    mover.teleportAsync(dest.getLocation());
                    Util.msg(mover, "&aTeleported!");
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    public void clear(Player p) {
        incoming.remove(p.getUniqueId());
        incoming.values().forEach(m -> m.remove(p.getUniqueId()));
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length == 1 && !cmd.getName().equalsIgnoreCase("tpcancel")) {
            return EcoCommands.filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), a[0]);
        }
        return List.of();
    }
}
