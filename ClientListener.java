package vn.astraguard;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;

import java.util.List;
import java.util.Locale;

/**
 * Kiểm tra client: tên client (brand) và các kênh plugin-message mà mod đăng ký.
 * Lưu ý: nhiều hack client giả brand thành "vanilla" nên đây chỉ là lớp kiểm tra phụ.
 */
final class ClientListener implements Listener {

    private final AstraGuard plugin;

    ClientListener(AstraGuard plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        final Player p = e.getPlayer();
        PlayerData d = plugin.data(p);
        d.joinTime = System.currentTimeMillis();
        // client gửi brand ngay sau khi vào; đợi 3 giây cho chắc
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) checkBrand(p);
        }, 60L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.removeData(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onChannel(PlayerRegisterChannelEvent e) {
        Player p = e.getPlayer();
        PlayerData d = plugin.data(p);
        String channel = e.getChannel();
        if (channel == null) return;
        if (d.channels.size() < 60) d.channels.add(channel);

        if (!plugin.enabled("client-channel") || plugin.skip(p, d)) return;
        String low = channel.toLowerCase(Locale.ROOT);
        for (String blocked : plugin.getConfig().getStringList("client.blocked-channels")) {
            if (blocked != null && !blocked.isEmpty() && low.contains(blocked.toLowerCase(Locale.ROOT))) {
                plugin.violations().flag(p, "client-channel", plugin.num("client-channel", "vl", 10), "kênh=" + channel);
                return;
            }
        }
    }

    private void checkBrand(Player p) {
        PlayerData d = plugin.data(p);
        String brand = p.getClientBrandName();
        d.brand = brand == null ? "?" : brand;

        if (plugin.getConfig().getBoolean("client.notify-join", true)) {
            boolean vanilla = d.brand.equalsIgnoreCase("vanilla");
            if (!vanilla || plugin.getConfig().getBoolean("client.notify-vanilla", false)) {
                plugin.violations().alertStaff("§7[AG] §f" + p.getName() + " §7dùng client: §e" + d.brand);
            }
        }

        if (!plugin.enabled("client-brand") || brand == null || plugin.skip(p, d)) return;
        String low = brand.toLowerCase(Locale.ROOT);
        List<String> blocked = plugin.getConfig().getStringList("client.blocked-brands");
        for (String b : blocked) {
            if (b != null && !b.isEmpty() && low.contains(b.toLowerCase(Locale.ROOT))) {
                plugin.violations().flag(p, "client-brand", plugin.num("client-brand", "vl", 10), "brand=" + brand);
                return;
            }
        }
    }
}
