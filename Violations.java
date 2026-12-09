package vn.astraguard;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Cộng điểm vi phạm (VL), cảnh báo nhân viên, ghi log và phạt khi vượt ngưỡng (nếu bật). */
public final class Violations {

    private final AstraGuard plugin;
    private final Object logLock = new Object();

    Violations(AstraGuard plugin) {
        this.plugin = plugin;
    }

    /** Ghi nhận một nghi vấn. 'add' là số VL cộng thêm. */
    public void flag(Player p, String check, double add, String info) {
        PlayerData d = plugin.data(p);
        double now = d.vl.merge(check, add, Double::sum);
        long t = System.currentTimeMillis();

        String line = String.format(Locale.ROOT, "%s %s VL=%.1f %s (ping %dms)", p.getName(), check, now, info, p.getPing());
        writeLog(line);

        // cảnh báo nhân viên (tối đa 1 lần / 1.5 giây cho mỗi người + mỗi loại)
        Long last = d.lastAlert.get(check);
        if (last == null || t - last >= 1500L) {
            d.lastAlert.put(check, t);
            String msg = "§c[AG] §f" + p.getName() + " §7nghi §c" + check + " §7(VL §c"
                    + String.format(Locale.ROOT, "%.1f", now) + "§7) §8" + info + " §8| " + p.getPing() + "ms";
            alertStaff(msg);
        }

        // phạt khi vượt ngưỡng
        if (plugin.getConfig().getBoolean("punish.enabled", false)) {
            double limit = plugin.num(check, "punish-vl", 0);
            if (limit > 0 && now >= limit) {
                d.vl.put(check, 0.0);
                List<String> cmds = plugin.getConfig().getStringList("checks." + check + ".commands");
                for (String raw : cmds) {
                    if (raw == null || raw.isBlank()) continue;
                    String cmd = raw.replace("{player}", p.getName()).replace("{check}", check);
                    if (cmd.startsWith("/")) cmd = cmd.substring(1);
                    try {
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
                    } catch (Exception ex) {
                        plugin.getLogger().warning("Lenh phat loi: " + cmd + " (" + ex.getMessage() + ")");
                    }
                }
                writeLog(p.getName() + " " + check + " DA BI PHAT (VL>=" + limit + ")");
            }
        }
    }

    public void alertStaff(String msg) {
        for (Player s : Bukkit.getOnlinePlayers()) {
            if (!s.hasPermission("astraguard.alerts")) continue;
            PlayerData sd = plugin.data(s);
            if (sd.alerts) s.sendMessage(msg);
        }
        Bukkit.getConsoleSender().sendMessage(msg);
    }

    /** Giảm VL dần: mỗi 30 giây trừ vl-decay điểm cho mỗi loại. */
    void decay() {
        double dec = plugin.getConfig().getDouble("vl-decay", 1.0);
        for (Player p : Bukkit.getOnlinePlayers()) {
            PlayerData d = plugin.peek(p.getUniqueId());
            if (d == null) continue;
            for (Map.Entry<String, Double> e : d.vl.entrySet()) {
                e.setValue(Math.max(0.0, e.getValue() - dec));
            }
        }
    }

    private void writeLog(String line) {
        if (!plugin.getConfig().getBoolean("log-file", true)) return;
        final String text = "[" + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()) + "] " + line + System.lineSeparator();
        final File file = new File(plugin.getDataFolder(), "violations.log");
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            synchronized (logLock) {
                try {
                    if (file.getParentFile() != null) file.getParentFile().mkdirs();
                    Files.writeString(file.toPath(), text, StandardCharsets.UTF_8,
                            StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                } catch (IOException ignored) {
                    // không ghi được log thì bỏ qua
                }
            }
        });
    }
}
