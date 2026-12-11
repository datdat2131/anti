package vn.astraguard;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** /astraguard (/ag): alerts, info, clients, clear, reload. */
final class GuardCommand implements CommandExecutor, TabCompleter {

    private final AstraGuard plugin;

    GuardCommand(AstraGuard plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        boolean admin = sender.hasPermission("astraguard.admin");
        boolean staff = admin || sender.hasPermission("astraguard.alerts");
        if (!staff) {
            sender.sendMessage("§cBạn không có quyền dùng lệnh này.");
            return true;
        }

        switch (sub) {
            case "alerts": {
                if (!(sender instanceof Player)) {
                    sender.sendMessage("Lệnh này chỉ dành cho người chơi.");
                    return true;
                }
                PlayerData d = plugin.data((Player) sender);
                d.alerts = !d.alerts;
                sender.sendMessage("§7[AG] Nhận cảnh báo: " + (d.alerts ? "§aBẬT" : "§cTẮT"));
                return true;
            }
            case "info": {
                if (args.length < 2) {
                    sender.sendMessage("§eDùng: /ag info <người chơi>");
                    return true;
                }
                Player t = Bukkit.getPlayerExact(args[1]);
                if (t == null) {
                    sender.sendMessage("§cNgười chơi không online.");
                    return true;
                }
                PlayerData d = plugin.data(t);
                sender.sendMessage("§6===== AstraGuard: " + t.getName() + " =====");
                sender.sendMessage("§7Client: §e" + (d.brand == null ? "(chưa biết)" : d.brand)
                        + " §7| Ping: §f" + t.getPing() + "ms");
                sender.sendMessage("§7Kênh mod: §f" + (d.channels.isEmpty() ? "(không)" : String.join(", ", d.channels)));
                sender.sendMessage("§7Mod hack đã dò thấy: " + (d.mods.isEmpty() ? "§a(không)" : "§c" + String.join(", ", d.mods)));
                boolean any = false;
                for (Map.Entry<String, Double> e : d.vl.entrySet()) {
                    if (e.getValue() <= 0.01) continue;
                    any = true;
                    sender.sendMessage("§7 • §c" + e.getKey() + " §7VL: §f" + String.format(Locale.ROOT, "%.1f", e.getValue()));
                }
                if (!any) sender.sendMessage("§aKhông có vi phạm nào đang tính.");
                return true;
            }
            case "scan": {
                if (!admin) {
                    sender.sendMessage("§cBạn không có quyền dùng lệnh này.");
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage("§eDùng: /ag scan <người chơi>  (hoặc /ag scanall)");
                    return true;
                }
                Player t = Bukkit.getPlayerExact(args[1]);
                if (t == null) {
                    sender.sendMessage("§cNgười chơi không online.");
                    return true;
                }
                plugin.data(t).mods.clear();
                sender.sendMessage(plugin.scanner().scan(t)
                        ? "§aĐang dò mod của " + t.getName() + "... kết quả sẽ báo trong vài giây."
                        : "§cKhông dò được (đang dò, người chơi Bedrock, hoặc chưa cấu hình khóa dịch).");
                return true;
            }
            case "scanall": {
                if (!admin) {
                    sender.sendMessage("§cBạn không có quyền dùng lệnh này.");
                    return true;
                }
                int n = 0;
                for (Player t : Bukkit.getOnlinePlayers()) {
                    if (t.hasPermission("astraguard.bypass")) continue;
                    plugin.data(t).mods.clear();
                    if (plugin.scanner().scan(t)) n++;
                }
                sender.sendMessage("§aĐang dò mod của §f" + n + " §angười chơi online...");
                return true;
            }
            case "clients": {
                sender.sendMessage("§6===== Client của người chơi đang online =====");
                for (Player p : Bukkit.getOnlinePlayers()) {
                    PlayerData d = plugin.data(p);
                    String brand = d.brand == null ? "?" : d.brand;
                    boolean vanilla = brand.equalsIgnoreCase("vanilla");
                    sender.sendMessage((vanilla ? "§7" : "§e") + p.getName() + "§8: §f" + brand
                            + (d.channels.isEmpty() ? "" : " §8[" + d.channels.size() + " kênh mod]"));
                }
                return true;
            }
            case "clear": {
                if (!admin) {
                    sender.sendMessage("§cBạn không có quyền dùng lệnh này.");
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage("§eDùng: /ag clear <người chơi>");
                    return true;
                }
                Player t = Bukkit.getPlayerExact(args[1]);
                if (t == null) {
                    sender.sendMessage("§cNgười chơi không online.");
                    return true;
                }
                plugin.data(t).vl.clear();
                sender.sendMessage("§aĐã xóa toàn bộ VL của " + t.getName() + ".");
                return true;
            }
            case "reload": {
                if (!admin) {
                    sender.sendMessage("§cBạn không có quyền dùng lệnh này.");
                    return true;
                }
                plugin.reloadAll();
                sender.sendMessage("§aĐã tải lại config.yml của AstraGuard.");
                return true;
            }
            default: {
                sender.sendMessage("§6===== AstraGuard =====");
                sender.sendMessage("§e/ag alerts §7- bật / tắt nhận cảnh báo");
                sender.sendMessage("§e/ag clients §7- xem client (brand) của mọi người chơi online");
                sender.sendMessage("§e/ag info <người chơi> §7- client, kênh mod, mod hack đã dò thấy, VL");
                if (admin) {
                    sender.sendMessage("§e/ag scan <người chơi> §7- dò mod bằng khóa dịch ngay (scanall = tất cả)");
                    sender.sendMessage("§e/ag clear <người chơi> §7- xóa VL");
                    sender.sendMessage("§e/ag reload §7- tải lại config");
                }
                return true;
            }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.addAll(Arrays.asList("alerts", "clients", "info", "scan", "scanall", "clear", "reload", "help"));
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("info") || args[0].equalsIgnoreCase("clear") || args[0].equalsIgnoreCase("scan"))) {
            for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        }
        String prefix = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(prefix));
        return out;
    }
}
