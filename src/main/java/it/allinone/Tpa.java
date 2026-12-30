package it.allinone;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.*;

public final class Tpa implements CommandExecutor, Listener {
    private record Request(UUID from, boolean here, long expires) {}

    private final AllInOne plugin;
    /** destinatario -> (mittente -> richiesta), in ordine di arrivo */
    private final Map<UUID, LinkedHashMap<UUID, Request>> requests = new HashMap<>();

    Tpa(AllInOne plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return true;
        switch (command.getName()) {
            case "tpa" -> send(player, args, false);
            case "tpahere" -> send(player, args, true);
            case "tpaccept" -> answer(player, args, true);
            case "tpdeny" -> answer(player, args, false);
            case "tpacancel" -> {
                requests.values().forEach(map -> map.remove(player.getUniqueId()));
                player.sendMessage(AllInOne.ok("Richieste annullate."));
            }
        }
        return true;
    }

    private void send(Player player, String[] args, boolean here) {
        if (plugin.combat().blocked(player)) return;
        if (args.length != 1) {
            player.sendMessage(AllInOne.error("Uso: /" + (here ? "tpahere" : "tpa") + " <giocatore>"));
            return;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null || !player.canSee(target)) {
            player.sendMessage(AllInOne.error("Giocatore non trovato."));
            return;
        }
        if (target.equals(player)) {
            player.sendMessage(AllInOne.error("Non puoi inviare una richiesta a te stesso."));
            return;
        }
        int seconds = plugin.getConfig().getInt("tpa.scadenza-secondi", 60);
        LinkedHashMap<UUID, Request> map =
                requests.computeIfAbsent(target.getUniqueId(), id -> new LinkedHashMap<>());
        map.remove(player.getUniqueId());
        map.put(player.getUniqueId(),
                new Request(player.getUniqueId(), here, System.currentTimeMillis() + seconds * 1000L));

        player.sendMessage(AllInOne.ok("Richiesta inviata a " + target.getName() + "."));
        String text = here ? " vuole che ti teletrasporti da lui." : " vuole teletrasportarsi da te.";
        target.sendMessage(Component.text(player.getName(), AllInOne.ARANCIONE)
                .append(Component.text(text, NamedTextColor.WHITE)));
        target.sendMessage(button("[ACCETTA]", NamedTextColor.GREEN, "/tpaccept " + player.getName())
                .append(Component.text("   "))
                .append(button("[RIFIUTA]", NamedTextColor.RED, "/tpdeny " + player.getName())));
    }

    private Component button(String text, NamedTextColor color, String command) {
        return Component.text(text, color, TextDecoration.BOLD)
                .clickEvent(ClickEvent.runCommand(command))
                .hoverEvent(HoverEvent.showText(Component.text(command)));
    }

    private void answer(Player player, String[] args, boolean accept) {
        LinkedHashMap<UUID, Request> map = requests.get(player.getUniqueId());
        Request request = null;
        if (map != null) {
            map.values().removeIf(r -> r.expires() < System.currentTimeMillis());
            for (Request r : map.values()) {
                Player from = Bukkit.getPlayer(r.from());
                if (args.length == 0 || (from != null && from.getName().equalsIgnoreCase(args[0]))) {
                    request = r; // senza nome: vale la più recente
                }
            }
        }
        Player other = request == null ? null : Bukkit.getPlayer(request.from());
        if (other == null) {
            player.sendMessage(AllInOne.error("Nessuna richiesta attiva."));
            return;
        }
        if (!accept) {
            map.remove(request.from());
            player.sendMessage(AllInOne.ok("Richiesta rifiutata."));
            other.sendMessage(AllInOne.error(player.getName() + " ha rifiutato la richiesta."));
            return;
        }
        Player mover = request.here() ? player : other;
        Player destination = request.here() ? other : player;
        if (plugin.combat().isTagged(mover)) {
            player.sendMessage(AllInOne.error(mover.getName() + " è in combattimento!"));
            return;
        }
        map.remove(request.from());
        other.sendMessage(AllInOne.ok(player.getName() + " ha accettato la richiesta."));
        plugin.teleports().start(mover, () -> {
            if (destination.isOnline() && !destination.isDead()) {
                plugin.teleports().teleport(mover, destination.getLocation());
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        requests.remove(id);
        requests.values().forEach(map -> map.remove(id));
    }
}
