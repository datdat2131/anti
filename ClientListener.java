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
        // dò mod bằng khóa dịch (không bị giả brand đánh lừa)
        if (plugin.scanner().enabled() && !p.hasPermission("astraguard.bypass")) {
            long delay = Math.max(20L, plugin.getConfig().getLong("client.translation-check.delay-ticks", 80L));
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline()) plugin.scanner().scan(p);
            }, delay);
        }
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

        boolean vanilla = d.brand.equalsIgnoreCase("vanilla");
        if (plugin.getConfig().getBoolean("client.notify-join", true)) {
            if (!vanilla || plugin.getConfig().getBoolean("client.notify-vanilla", false)) {
                plugin.violations().alertStaff("§7[AG] §f" + p.getName() + " §7dùng client: §e" + d.brand
                        + (vanilla ? "" : " §8(có mod)"));
            }
        }

        if (brand == null || plugin.skip(p, d)) return;
        String low = brand.toLowerCase(Locale.ROOT);

        // 1) danh sách đen / danh sách trắng
        if (plugin.enabled("client-brand")) {
            String mode = plugin.getConfig().getString("client.brand-mode", "blacklist").toLowerCase(Locale.ROOT);
            if (mode.equals("whitelist")) {
                boolean ok = false;
                for (String a : plugin.getConfig().getStringList("client.allowed-brands")) {
                    if (a != null && !a.isEmpty() && low.contains(a.toLowerCase(Locale.ROOT))) {
                        ok = true;
                        break;
                    }
                }
                if (!ok) {
                    plugin.violations().flag(p, "client-brand", plugin.num("client-brand", "vl", 10),
                            "brand không nằm trong danh sách cho phép: " + brand);
                    return;
                }
            } else {
                List<String> blocked = plugin.getConfig().getStringList("client.blocked-brands");
                for (String b : blocked) {
                    if (b != null && !b.isEmpty() && low.contains(b.toLowerCase(Locale.ROOT))) {
                        plugin.violations().flag(p, "client-brand", plugin.num("client-brand", "vl", 10), "brand=" + brand);
                        return;
                    }
                }
            }
        }

        // 2) giả brand: khai "vanilla" nhưng lại đăng ký kênh của mod
        if (vanilla && plugin.enabled("client-spoof") && p.getUniqueId().getMostSignificantBits() != 0L) {
            List<String> ignored = plugin.getConfig().getStringList("client.ignored-channels");
            StringBuilder modChannels = new StringBuilder();
            for (String ch : d.channels) {
                String c = ch.toLowerCase(Locale.ROOT);
                if (c.startsWith("minecraft:") || c.equals("minecraft:brand")) continue;
                boolean skip = false;
                for (String ig : ignored) {
                    if (ig != null && !ig.isEmpty() && c.contains(ig.toLowerCase(Locale.ROOT))) {
                        skip = true;
                        break;
                    }
                }
                if (skip) continue;
                if (modChannels.length() > 0) modChannels.append(", ");
                modChannels.append(ch);
            }
            if (modChannels.length() > 0) {
                plugin.violations().flag(p, "client-spoof", plugin.num("client-spoof", "vl", 10),
                        "khai brand vanilla nhưng có kênh mod: " + modChannels);
            }
        }
    }
}
