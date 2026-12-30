package it.allinone;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class Rtp implements CommandExecutor, Listener {
    private static final int ATTEMPTS = 60;
    private final AllInOne plugin;
    private final Set<UUID> searching = new HashSet<>();

    Rtp(AllInOne plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player) || plugin.combat().blocked(player)) return true;
        Menu menu = new Menu("rtp", "Teletrasporto casuale");
        boolean unlocked = hasPlaytime(player);
        int hours = plugin.getConfig().getInt("rtp.ore-per-nether-end", 3);
        String lock = unlocked ? "Clicca per teletrasportarti" : "Bloccato: servono " + hours + "h di gioco";
        menu.getInventory().setItem(Menu.SLOTS[0], Menu.item(Material.GRASS_BLOCK,
                "Overworld", NamedTextColor.GREEN, "Clicca per teletrasportarti"));
        menu.getInventory().setItem(Menu.SLOTS[1], Menu.item(Material.NETHERRACK,
                "Nether", NamedTextColor.RED, lock));
        menu.getInventory().setItem(Menu.SLOTS[2], Menu.item(Material.END_STONE,
                "End", NamedTextColor.LIGHT_PURPLE, lock));
        player.openInventory(menu.getInventory());
        return true;
    }

    private boolean hasPlaytime(Player player) {
        long needed = plugin.getConfig().getInt("rtp.ore-per-nether-end", 3) * 72000L; // tick
        return player.getStatistic(Statistic.PLAY_ONE_MINUTE) >= needed;
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof Menu) event.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Menu menu) || !menu.type.equals("rtp")) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        World.Environment env;
        if (event.getRawSlot() == Menu.SLOTS[0]) env = World.Environment.NORMAL;
        else if (event.getRawSlot() == Menu.SLOTS[1]) env = World.Environment.NETHER;
        else if (event.getRawSlot() == Menu.SLOTS[2]) env = World.Environment.THE_END;
        else return;

        player.closeInventory();
        if (env != World.Environment.NORMAL && !hasPlaytime(player)) {
            player.sendMessage(AllInOne.error("Ti servono "
                    + plugin.getConfig().getInt("rtp.ore-per-nether-end", 3) + " ore di gioco!"));
            return;
        }
        World world = Bukkit.getWorlds().stream()
                .filter(w -> w.getEnvironment() == env).findFirst().orElse(null);
        if (world == null) {
            player.sendMessage(AllInOne.error("Questa dimensione non è attiva sul server."));
            return;
        }
        plugin.teleports().start(player, () -> {
            if (!searching.add(player.getUniqueId())) return;
            player.sendMessage(AllInOne.ok("Cerco un posto sicuro..."));
            search(player, world, ATTEMPTS);
        });
    }

    private void search(Player player, World world, int left) {
        if (left <= 0 || !player.isOnline() || player.isDead() || plugin.combat().isTagged(player)) {
            searching.remove(player.getUniqueId());
            if (left <= 0) player.sendMessage(AllInOne.error("Nessun posto sicuro trovato, riprova."));
            return;
        }
        int radius = plugin.getConfig().getInt("rtp.raggio", 2000);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double angle = random.nextDouble(Math.PI * 2);
        double distance = Math.sqrt(random.nextDouble()) * radius;
        int x = (int) (Math.cos(angle) * distance);
        int z = (int) (Math.sin(angle) * distance);

        world.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk -> {
            Location location = safeSpot(world, x, z);
            if (location == null) {
                Bukkit.getScheduler().runTask(plugin, () -> search(player, world, left - 1));
                return;
            }
            searching.remove(player.getUniqueId());
            if (player.isOnline() && !player.isDead() && !plugin.combat().isTagged(player)) {
                plugin.teleports().teleport(player, location);
            }
        });
    }

    private Location safeSpot(World world, int x, int z) {
        if (!world.getWorldBorder().isInside(new Location(world, x, 64, z))) return null;
        if (world.getEnvironment() == World.Environment.NETHER) {
            for (int y = 100; y > 32; y--) { // sotto il tetto di bedrock
                Location spot = check(world, x, y, z);
                if (spot != null) return spot;
            }
            return null;
        }
        int y = world.getHighestBlockYAt(x, z);
        return y <= world.getMinHeight() ? null : check(world, x, y, z);
    }

    private Location check(World world, int x, int y, int z) {
        Block ground = world.getBlockAt(x, y, z);
        Block feet = ground.getRelative(0, 1, 0);
        Block head = ground.getRelative(0, 2, 0);
        Material type = ground.getType();
        if (!type.isSolid() || type == Material.MAGMA_BLOCK || type == Material.CACTUS
                || Tag.LEAVES.isTagged(type)) return null;
        if (!feet.isEmpty() && !feet.isPassable()) return null;
        if (feet.isLiquid() || head.isLiquid() || !head.isPassable()) return null;
        if (feet.getType() == Material.FIRE || feet.getType() == Material.POWDER_SNOW) return null;
        return new Location(world, x + 0.5, y + 1, z + 0.5);
    }
}
