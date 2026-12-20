package dev.fishysmp;

import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** /rtp opens a menu (Overworld / Nether / End). /rtp <overworld|nether|end> teleports directly. */
public final class RtpCommand implements CommandExecutor, TabCompleter {
    private final FishySMP plugin;
    private final Map<UUID, Long> cooldowns = new HashMap<>();
    private final Set<UUID> busy = new HashSet<>();

    public RtpCommand(FishySMP plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (!(s instanceof Player p)) {
            s.sendMessage("Players only.");
            return true;
        }
        if (a.length == 0) new RtpMenu().open(p);
        else rtp(p, a[0]);
        return true;
    }

    private static String key(World.Environment env) {
        return switch (env) {
            case NETHER -> "nether";
            case THE_END -> "end";
            default -> "overworld";
        };
    }

    public void rtp(Player p, String dim) {
        World.Environment env = switch (dim.toLowerCase(Locale.ROOT)) {
            case "overworld", "world", "normal" -> World.Environment.NORMAL;
            case "nether" -> World.Environment.NETHER;
            case "end", "the_end" -> World.Environment.THE_END;
            default -> null;
        };
        if (env == null) {
            Util.msg(p, "&cUsage: /rtp [overworld|nether|end]");
            return;
        }
        UUID id = p.getUniqueId();
        if (busy.contains(id)) {
            Util.msg(p, "&cAlready searching for a spot...");
            return;
        }
        long now = System.currentTimeMillis();
        Long until = cooldowns.get(id);
        if (until != null && until > now && !p.hasPermission("fishysmp.admin")) {
            Util.msg(p, "&cWait &f" + ((until - now + 999) / 1000) + "s &cbefore using /rtp again.");
            return;
        }
        World target = null;
        for (World w : Bukkit.getWorlds()) {
            if (w.getEnvironment() == env) {
                target = w;
                break;
            }
        }
        if (target == null) {
            Util.msg(p, "&cThat dimension isn't available on this server.");
            return;
        }
        busy.add(id);
        Util.msg(p, "&7Finding a safe spot in the &f" + key(env) + "&7...");
        attempt(p, target, env, 0);
    }

    private void attempt(Player p, World w, World.Environment env, int tries) {
        UUID id = p.getUniqueId();
        if (!p.isOnline()) {
            busy.remove(id);
            return;
        }
        if (tries >= 20) {
            busy.remove(id);
            Util.msg(p, "&cCouldn't find a safe spot. Try again.");
            return;
        }
        int[] xz = randomXZ(w, env);
        int x = xz[0];
        int z = xz[1];
        w.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    Location loc = safe(w, env, x, z);
                    if (loc == null) {
                        attempt(p, w, env, tries + 1);
                        return;
                    }
                    busy.remove(id);
                    long cd = plugin.getConfig().getLong("rtp.cooldown-seconds", 10);
                    cooldowns.put(id, System.currentTimeMillis() + cd * 1000L);
                    p.teleportAsync(loc);
                    Util.msg(p, "&aTeleported to &f" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + "&a.");
                })).exceptionally(ex -> {
            busy.remove(id);
            return null;
        });
    }

    private int[] randomXZ(World w, World.Environment env) {
        String k = key(env);
        double min = plugin.getConfig().getDouble("rtp." + k + ".min", 250);
        double max = plugin.getConfig().getDouble("rtp." + k + ".max", 5000);
        Location c = w.getWorldBorder().getCenter();
        max = Math.min(max, w.getWorldBorder().getSize() / 2 - 16);
        if (max <= min) min = 0;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double angle = r.nextDouble() * Math.PI * 2;
        double dist = Math.sqrt(r.nextDouble() * (max * max - min * min) + min * min);
        return new int[]{
                (int) Math.floor(c.getX() + Math.cos(angle) * dist),
                (int) Math.floor(c.getZ() + Math.sin(angle) * dist)};
    }

    private static boolean bad(Material m) {
        return switch (m) {
            case LAVA, WATER, CACTUS, MAGMA_BLOCK, FIRE, SOUL_FIRE, CAMPFIRE, SOUL_CAMPFIRE,
                 POWDER_SNOW, SWEET_BERRY_BUSH, BEDROCK -> true;
            default -> false;
        };
    }

    private Location safe(World w, World.Environment env, int x, int z) {
        if (!w.getWorldBorder().isInside(new Location(w, x, 64, z))) return null;

        if (env == World.Environment.NETHER) {
            for (int y = 120; y >= 33; y--) {
                Block floor = w.getBlockAt(x, y, z);
                if (!floor.getType().isSolid() || bad(floor.getType())) continue;
                Block b1 = w.getBlockAt(x, y + 1, z);
                Block b2 = w.getBlockAt(x, y + 2, z);
                if (!b1.isPassable() || !b2.isPassable() || b1.isLiquid() || b2.isLiquid()) continue;
                return new Location(w, x + 0.5, y + 1, z + 0.5);
            }
            return null;
        }

        int y = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        if (env == World.Environment.THE_END && y <= 0) return null;
        Block ground = w.getBlockAt(x, y, z);
        Material gm = ground.getType();
        if (ground.isLiquid() || bad(gm) || !(gm.isSolid() || gm == Material.SNOW)) return null;
        Block b1 = w.getBlockAt(x, y + 1, z);
        Block b2 = w.getBlockAt(x, y + 2, z);
        if (!b1.isPassable() || !b2.isPassable() || b1.isLiquid() || b2.isLiquid()) return null;
        return new Location(w, x + 0.5, y + 1, z + 0.5);
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length == 1) return EcoCommands.filter(List.of("overworld", "nether", "end"), a[0]);
        return List.of();
    }

    private final class RtpMenu extends Menu {
        RtpMenu() {
            super(3, Util.c("&8Random Teleport"));
            ItemStack glass = Util.icon(Material.GRAY_STAINED_GLASS_PANE, " ");
            for (int i = 0; i < 27; i++) set(i, glass, null);
            set(11, Util.icon(Material.GRASS_BLOCK, "&aOverworld", "&7Teleport to a random spot", "", "&eClick to teleport"),
                    e -> go(e, "overworld"));
            set(13, Util.icon(Material.NETHERRACK, "&cNether", "&7Teleport to a random spot", "", "&eClick to teleport"),
                    e -> go(e, "nether"));
            set(15, Util.icon(Material.END_STONE, "&dThe End", "&7Teleport to a random spot", "", "&eClick to teleport"),
                    e -> go(e, "end"));
        }

        private void go(InventoryClickEvent e, String dim) {
            Player p = (Player) e.getWhoClicked();
            p.closeInventory();
            rtp(p, dim);
        }
    }
}
