package vn.astraguard;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * AstraGuard - phát hiện hack client / mod gian lận.
 * Mặc định CHỈ CẢNH BÁO cho nhân viên (không tự phạt) để tránh phạt oan; bật phạt trong config khi đã yên tâm.
 */
public final class AstraGuard extends JavaPlugin {

    private final Map<UUID, PlayerData> data = new HashMap<>();
    private Violations violations;
    private TranslationScanner scanner;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        violations = new Violations(this);

        scanner = new TranslationScanner(this);
        Bukkit.getPluginManager().registerEvents(scanner, this);
        Bukkit.getPluginManager().registerEvents(new ClientListener(this), this);
        Bukkit.getPluginManager().registerEvents(new MovementListener(this), this);
        Bukkit.getPluginManager().registerEvents(new CombatListener(this), this);

        PluginCommand cmd = getCommand("astraguard");
        if (cmd != null) {
            GuardCommand gc = new GuardCommand(this);
            cmd.setExecutor(gc);
            cmd.setTabCompleter(gc);
        }

        // VL giảm dần theo thời gian
        long period = 20L * 30L;
        Bukkit.getScheduler().runTaskTimer(this, () -> violations.decay(), period, period);

        // người chơi đang online lúc reload plugin
        for (Player p : Bukkit.getOnlinePlayers()) data(p);
        getLogger().info("AstraGuard da bat. Che do phat: " + (getConfig().getBoolean("punish.enabled", false) ? "BAT" : "chi canh bao"));
    }

    public Violations violations() {
        return violations;
    }

    TranslationScanner scanner() {
        return scanner;
    }

    public PlayerData data(Player p) {
        return data.computeIfAbsent(p.getUniqueId(), k -> new PlayerData(p.getName()));
    }

    public PlayerData peek(UUID id) {
        return data.get(id);
    }

    public void removeData(UUID id) {
        data.remove(id);
    }

    public void reloadAll() {
        reloadConfig();
    }

    // ---------------- config tiện ích ----------------

    public boolean enabled(String check) {
        return getConfig().getBoolean("checks." + check + ".enabled", true);
    }

    public double num(String check, String key, double def) {
        return getConfig().getDouble("checks." + check + "." + key, def);
    }

    /** Tìm loại hiệu ứng thuốc theo nhiều tên (tên đổi giữa các phiên bản Minecraft). */
    @SuppressWarnings("deprecation")
    public static PotionEffectType eff(String... names) {
        for (String n : names) {
            PotionEffectType t = PotionEffectType.getByName(n);
            if (t != null) return t;
        }
        return null;
    }

    /**
     * Có nên bỏ qua kiểm tra người chơi này lúc này không (tránh báo oan):
     * có quyền bypass, sáng tạo / quan sát, ping quá cao, server đang lag, vừa mới vào game.
     */
    public boolean skip(Player p, PlayerData d) {
        if (!getConfig().getBoolean("enabled", true)) return true;
        long now = System.currentTimeMillis();
        if (now >= d.nextPermCheck) {
            d.bypass = p.hasPermission("astraguard.bypass");
            d.nextPermCheck = now + 5000L;
        }
        if (d.bypass) return true;
        GameMode gm = p.getGameMode();
        if (gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR) return true;
        if (p.getPing() > getConfig().getInt("max-ping", 400)) return true;
        double[] tps = Bukkit.getTPS();
        if (tps.length > 0 && tps[0] < getConfig().getDouble("min-tps", 18.0)) return true;
        return now - d.joinTime < 3000L;
    }
}
