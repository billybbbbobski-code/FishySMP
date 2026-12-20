package dev.fishysmp;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import org.bukkit.Bukkit;
import org.bukkit.Statistic;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Sidebar: money, kills, deaths, playtime, online. Lines are configurable in config.yml. */
public final class ScoreboardManager implements CommandExecutor {
    private final FishySMP plugin;
    private final Map<UUID, Scoreboard> boards = new HashMap<>();

    public ScoreboardManager(FishySMP plugin) {
        this.plugin = plugin;
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) update(p);
        }, 20L, 20L);
    }

    private List<String> lines() {
        return plugin.getConfig().getStringList("scoreboard.lines");
    }

    public void show(Player p) {
        if (plugin.store.boardOff.contains(p.getUniqueId())) return;
        List<String> lines = lines();
        Scoreboard sb = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective o = sb.registerNewObjective("fishysmp", Criteria.DUMMY,
                Util.c(plugin.getConfig().getString("scoreboard.title", "&6&lFISHYSMP")));
        o.setDisplaySlot(DisplaySlot.SIDEBAR);
        o.numberFormat(NumberFormat.blank()); // hide the red score numbers

        int n = Math.min(lines.size(), 15);
        for (int i = 0; i < n; i++) {
            Team t = sb.registerNewTeam("l" + i);
            String entry = "\u00a7" + Integer.toHexString(i) + "\u00a7r"; // unique invisible entry per line
            t.addEntry(entry);
            o.getScore(entry).setScore(n - i);
        }
        boards.put(p.getUniqueId(), sb);
        p.setScoreboard(sb);
        update(p);
    }

    public void hide(Player p) {
        boards.remove(p.getUniqueId());
        if (p.isOnline()) p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
    }

    private void update(Player p) {
        Scoreboard sb = boards.get(p.getUniqueId());
        if (sb == null) return;
        List<String> lines = lines();
        int n = Math.min(lines.size(), 15);
        for (int i = 0; i < n; i++) {
            Team t = sb.getTeam("l" + i);
            if (t != null) t.prefix(Util.c(fill(p, lines.get(i))));
        }
    }

    private String fill(Player p, String s) {
        UUID id = p.getUniqueId();
        return s.replace("{money}", Util.money(plugin.store.bal(id)))
                .replace("{kills}", String.valueOf(p.getStatistic(Statistic.PLAYER_KILLS)))
                .replace("{deaths}", String.valueOf(p.getStatistic(Statistic.DEATHS)))
                .replace("{playtime}", Util.duration(plugin.store.playtime(id)))
                .replace("{online}", String.valueOf(Bukkit.getOnlinePlayers().size()))
                .replace("{max}", String.valueOf(Bukkit.getMaxPlayers()))
                .replace("{player}", p.getName());
    }

    /** /scoreboard toggles it on or off */
    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (!(s instanceof Player p)) {
            s.sendMessage("Players only.");
            return true;
        }
        UUID id = p.getUniqueId();
        if (plugin.store.boardOff.remove(id)) {
            show(p);
            Util.msg(p, "&aScoreboard enabled.");
        } else {
            plugin.store.boardOff.add(id);
            hide(p);
            Util.msg(p, "&7Scoreboard disabled. Use &e/sb &7to turn it back on.");
        }
        return true;
    }
}
