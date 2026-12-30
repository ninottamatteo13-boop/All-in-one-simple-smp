package it.allinone;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.io.File;
import java.io.IOException;

public final class Homes implements CommandExecutor, Listener {
    private final AllInOne plugin;
    private final File file;
    private final YamlConfiguration data;

    Homes(AllInOne plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "homes.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossibile salvare homes.yml: " + e.getMessage());
        }
    }

    private String key(Player player, int number) {
        return player.getUniqueId() + "." + number;
    }

    private Location get(Player player, int number) {
        return data.getLocation(key(player, number));
    }

    private void set(Player player, int number, Location location) {
        data.set(key(player, number), location);
        save();
        player.sendMessage(location == null
                ? AllInOne.ok("Home " + number + " cancellata.")
                : AllInOne.ok("Home " + number + " impostata!"));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return true;
        if (command.getName().equals("home")) {
            if (!plugin.combat().blocked(player)) open(player);
            return true;
        }
        boolean delete = command.getName().equals("delhome");
        int number = args.length == 0 ? (delete ? 0 : firstFree(player)) : parse(args[0]);
        if (number < 1 || number > 3) {
            player.sendMessage(AllInOne.error("Scegli una home da 1 a 3."));
            return true;
        }
        set(player, number, delete ? null : player.getLocation());
        return true;
    }

    private int parse(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private int firstFree(Player player) {
        for (int i = 1; i <= 3; i++) if (get(player, i) == null) return i;
        return 0;
    }

    /** Letto grigio = libero, rosso = impostato; sotto, il colorante per cancellare. */
    private void open(Player player) {
        Menu menu = new Menu("homes", "Le tue Home");
        for (int i = 1; i <= 3; i++) {
            int slot = Menu.SLOTS[i - 1];
            Location home = get(player, i);
            if (home == null) {
                menu.getInventory().setItem(slot, Menu.item(Material.LIGHT_GRAY_BED,
                        "Home " + i, NamedTextColor.GRAY, "Non impostata", "Clicca per impostarla qui"));
            } else {
                String world = home.getWorld() == null ? "?" : home.getWorld().getName();
                menu.getInventory().setItem(slot, Menu.item(Material.RED_BED,
                        "Home " + i, AllInOne.ARANCIONE, "Mondo: " + world,
                        "X " + home.getBlockX() + "  Y " + home.getBlockY() + "  Z " + home.getBlockZ(),
                        "Clicca per teletrasportarti"));
                menu.getInventory().setItem(slot + 9, Menu.item(Material.RED_DYE,
                        "Cancella Home " + i, NamedTextColor.RED, "Shift + clic per cancellare"));
            }
        }
        player.openInventory(menu.getInventory());
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Menu menu) || !menu.type.equals("homes")) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        for (int i = 1; i <= 3; i++) {
            int slot = Menu.SLOTS[i - 1];
            Location home = get(player, i);
            if (event.getRawSlot() == slot) {
                player.closeInventory();
                if (plugin.combat().blocked(player)) return;
                if (home == null) set(player, i, player.getLocation());
                else if (home.getWorld() != null) {
                    plugin.teleports().start(player, () -> plugin.teleports().teleport(player, home));
                }
            } else if (event.getRawSlot() == slot + 9 && home != null && event.isShiftClick()) {
                set(player, i, null);
                player.closeInventory();
            }
        }
    }
}
