package ru.essde.claudeoptimizator;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public final class ClaudeOptimizator extends JavaPlugin implements Listener, TabExecutor {
    private static final long REQUEST_TICKS = 30L * 20L;
    private static final long WARMUP_TICKS = 5L * 20L;

    // Keyed by the player who must accept the request.
    private final Map<UUID, TeleportRequest> requests = new HashMap<>();
    // One active warmup per requesting player.
    private final Map<UUID, Warmup> warmups = new HashMap<>();

    @Override
    public void onEnable() {
        Objects.requireNonNull(getCommand("s")).setExecutor(this);
        Objects.requireNonNull(getCommand("tp")).setExecutor(this);
        Objects.requireNonNull(getCommand("tpd")).setExecutor(this);
        Objects.requireNonNull(getCommand("tpdelete")).setExecutor(this);
        Objects.requireNonNull(getCommand("tpc")).setExecutor(this);
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("ClaudeOptimizator enabled.");
    }

    @Override
    public void onDisable() {
        warmups.values().forEach(w -> w.task.cancel());
        requests.clear();
        warmups.clear();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);

        if (cmd.equals("s")) {
            if (!(sender instanceof Player staff)) {
                sender.sendMessage("Эту команду может использовать только игрок.");
                return true;
            }
            if (!staff.hasPermission("claudeoptimizator.s")) {
                staff.sendMessage("§cНедостаточно прав. Нужна OP или permission claudeoptimizator.s.");
                return true;
            }
            if (args.length != 1) {
                staff.sendMessage("§eИспользование: /s <ник>");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                staff.sendMessage("§cИгрок не найден или не в сети.");
                return true;
            }
            target.teleport(staff.getLocation());
            staff.sendMessage("§aИгрок " + target.getName() + " телепортирован к вам.");
            target.sendMessage("§aВас телепортировали к " + staff.getName() + ".");
            return true;
        }

        if (cmd.equals("tpd") || cmd.equals("tpdelete")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("Эту команду может использовать только игрок.");
                return true;
            }
            rejectRequest(player);
            return true;
        }

        if (cmd.equals("tpc")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("Эту команду может использовать только игрок.");
                return true;
            }
            acceptRequest(player);
            return true;
        }

        if (cmd.equals("tp")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("Эту команду может использовать только игрок.");
                return true;
            }
            if (args.length == 1 && args[0].equalsIgnoreCase("accept")) {
                acceptRequest(player);
            } else if (args.length == 0) {
                acceptRequest(player);
            } else if (args.length == 1) {
                sendRequest(player, args[0]);
            } else {
                player.sendMessage("§eИспользование: /tp <ник> или /tp accept");
            }
            return true;
        }
        return false;
    }

    private void sendRequest(Player requester, String targetName) {
        Player target = Bukkit.getPlayerExact(targetName);
        if (target == null) {
            requester.sendMessage("§cИгрок не найден или не в сети.");
            return;
        }
        if (target.equals(requester)) {
            requester.sendMessage("§cНельзя отправить запрос самому себе.");
            return;
        }
        TeleportRequest previous = requests.remove(target.getUniqueId());
        if (previous != null) {
            previous.expiry.cancel();
            Player oldRequester = Bukkit.getPlayer(previous.requester);
            if (oldRequester != null) oldRequester.sendMessage("§cВаш запрос отменён: получателю пришёл новый запрос.");
        }

        BukkitTask expiry = Bukkit.getScheduler().runTaskLater(this, () -> {
            TeleportRequest current = requests.get(target.getUniqueId());
            if (current != null && current.requester.equals(requester.getUniqueId())) {
                requests.remove(target.getUniqueId());
                requester.sendMessage("§cВремя ожидания запроса истекло (30 секунд).");
                target.sendMessage("§7Запрос на телепортацию от " + requester.getName() + " истёк.");
            }
        }, REQUEST_TICKS);

        requests.put(target.getUniqueId(), new TeleportRequest(requester.getUniqueId(), expiry));
        requester.sendMessage("§aЗапрос на телепортацию отправлен игроку " + target.getName() + ".");
        target.sendMessage("§e" + requester.getName() + " §fхочет телепортироваться к вам.");
        target.sendMessage("§a/tp accept §7или §a/tpc §7— принять; §c/tpd §7— отказать. Запрос действует 30 секунд.");
    }

    private void acceptRequest(Player target) {
        TeleportRequest request = requests.remove(target.getUniqueId());
        if (request == null) {
            target.sendMessage("§cУ вас нет ожидающих запросов.");
            return;
        }
        request.expiry.cancel();
        Player requester = Bukkit.getPlayer(request.requester);
        if (requester == null) {
            target.sendMessage("§cИгрок, отправивший запрос, вышел с сервера.");
            return;
        }
        cancelWarmup(requester.getUniqueId(), "§eПредыдущая телепортация отменена.");
        Location start = requester.getLocation().clone();
        Warmup warmup = new Warmup(start);
        warmups.put(requester.getUniqueId(), warmup);
        requester.sendMessage("§eЗапрос принят! Не двигайтесь 5 секунд — телепортация начнётся автоматически.");
        target.sendMessage("§aВы приняли запрос от " + requester.getName() + ".");
        warmup.task = Bukkit.getScheduler().runTaskLater(this, () -> {
            Warmup active = warmups.remove(requester.getUniqueId());
            if (active == null) return;
            if (!requester.isOnline() || !target.isOnline()) {
                if (requester.isOnline()) requester.sendMessage("§cТелепортация отменена: один из игроков вышел.");
                return;
            }
            requester.teleport(target.getLocation());
            requester.sendMessage("§aВы телепортированы к " + target.getName() + ".");
        }, WARMUP_TICKS);
    }

    private void rejectRequest(Player target) {
        TeleportRequest request = requests.remove(target.getUniqueId());
        if (request == null) {
            target.sendMessage("§cУ вас нет ожидающих запросов.");
            return;
        }
        request.expiry.cancel();
        Player requester = Bukkit.getPlayer(request.requester);
        target.sendMessage("§cЗапрос отклонён.");
        if (requester != null) requester.sendMessage("§c" + target.getName() + " отклонил ваш запрос на телепортацию.");
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) return;
        Warmup warmup = warmups.get(event.getPlayer().getUniqueId());
        if (warmup == null) return;

        // Looking around is allowed. Only a positional change cancels the warmup.
        if (from.getWorld() != to.getWorld() || from.getX() != to.getX()
                || from.getY() != to.getY() || from.getZ() != to.getZ()) {
            cancelWarmup(event.getPlayer().getUniqueId(), "§cТелепортация отменена: вы двигались.");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        TeleportRequest ownRequest = requests.remove(id);
        if (ownRequest != null) ownRequest.expiry.cancel();
        requests.entrySet().removeIf(entry -> {
            if (entry.getValue().requester.equals(id)) {
                entry.getValue().expiry.cancel();
                Player recipient = Bukkit.getPlayer(entry.getKey());
                if (recipient != null) recipient.sendMessage("§7Запрос отменён: игрок вышел с сервера.");
                return true;
            }
            return false;
        });
        cancelWarmup(id, null);
    }

    private void cancelWarmup(UUID playerId, String message) {
        Warmup warmup = warmups.remove(playerId);
        if (warmup != null) {
            warmup.task.cancel();
            Player player = Bukkit.getPlayer(playerId);
            if (player != null && message != null) player.sendMessage(message);
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equalsIgnoreCase("tp") && args.length == 1) {
            List<String> names = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (sender instanceof Player self && player.equals(self)) continue;
                if (player.getName().toLowerCase(Locale.ROOT).startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    names.add(player.getName());
                }
            }
            if ("accept".startsWith(args[0].toLowerCase(Locale.ROOT))) names.add("accept");
            return names;
        }
        return Collections.emptyList();
    }

    private record TeleportRequest(UUID requester, BukkitTask expiry) {}

    private static final class Warmup {
        private final Location start;
        private BukkitTask task;

        private Warmup(Location start) {
            this.start = start;
        }
    }
}