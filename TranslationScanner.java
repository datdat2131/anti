package vn.astraguard;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dò MOD đang cài trên máy người chơi bằng KHÓA DỊCH (translation key):
 * server mở một cái đe có tên vật phẩm là một khóa dịch của mod (vd "key.meteor-client.open-gui").
 * Máy người chơi tự dịch khóa này bằng file ngôn ngữ của các mod đã cài rồi gửi tên đã dịch về server.
 * Mod có cài -> nhận lại chữ đã dịch ("Open GUI"); không cài -> nhận lại đúng khóa gốc.
 * Cách này KHÔNG bị giả brand / giả kênh đánh lừa. Người chơi sẽ thấy cái đe nháy lên rất nhanh khi bị dò.
 */
final class TranslationScanner implements Listener {

    private static final class Probe {
        final String name;
        final String key;

        Probe(String name, String key) {
            this.name = name;
            this.key = key;
        }
    }

    private static final class Session {
        final Player player;
        final List<Probe> probes;
        int index = 0;
        int token = 0;
        int retries = 0;
        boolean waiting = false;
        Inventory inv = null;

        Session(Player player, List<Probe> probes) {
            this.player = player;
            this.probes = probes;
        }
    }

    private final AstraGuard plugin;
    private final Map<UUID, Session> sessions = new HashMap<>();

    TranslationScanner(AstraGuard plugin) {
        this.plugin = plugin;
    }

    boolean enabled() {
        return plugin.getConfig().getBoolean("client.translation-check.enabled", true);
    }

    /** Đọc danh sách "Tên mod|khóa dịch" từ config. */
    private List<Probe> probes() {
        List<Probe> out = new ArrayList<>();
        for (String raw : plugin.getConfig().getStringList("client.translation-check.keys")) {
            if (raw == null || raw.isBlank()) continue;
            int i = raw.indexOf('|');
            String name = i > 0 ? raw.substring(0, i).trim() : raw.trim();
            String key = i > 0 ? raw.substring(i + 1).trim() : raw.trim();
            if (!key.isEmpty()) out.add(new Probe(name, key));
        }
        return out;
    }

    boolean running(Player p) {
        return sessions.containsKey(p.getUniqueId());
    }

    /** Bắt đầu dò một người chơi. @return false nếu không dò được (đang dò, người chơi Bedrock, không có khóa nào). */
    boolean scan(Player p) {
        if (!p.isOnline() || running(p)) return false;
        // người chơi Bedrock (Floodgate) không có mod Java và không dò được bằng cách này
        if (p.getUniqueId().getMostSignificantBits() == 0L) return false;
        List<Probe> probes = probes();
        if (probes.isEmpty()) return false;
        Session s = new Session(p, probes);
        sessions.put(p.getUniqueId(), s);
        next(s);
        return true;
    }

    private void next(final Session s) {
        final Player p = s.player;
        if (sessions.get(p.getUniqueId()) != s) return;
        if (!p.isOnline()) {
            sessions.remove(p.getUniqueId());
            return;
        }
        if (s.index >= s.probes.size()) {
            sessions.remove(p.getUniqueId());
            return;
        }
        // đang mở một giao diện khác: đợi một chút rồi thử lại (tối đa ~10 lần)
        if (p.getOpenInventory().getType() != InventoryType.CRAFTING) {
            if (++s.retries > 10) {
                sessions.remove(p.getUniqueId());
                return;
            }
            Bukkit.getScheduler().runTaskLater(plugin, () -> next(s), 20L);
            return;
        }

        Probe pr = s.probes.get(s.index);
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Component.translatable(pr.key));
        it.setItemMeta(meta);

        Inventory inv = Bukkit.createInventory(null, InventoryType.ANVIL);
        inv.setItem(0, it);
        s.inv = inv;
        s.waiting = true;
        final int token = ++s.token;
        p.openInventory(inv);

        long timeout = Math.max(5L, plugin.getConfig().getLong("client.translation-check.timeout-ticks", 20L));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (sessions.get(p.getUniqueId()) != s || !s.waiting || s.token != token) return;
            // client không trả lời (cũ / Bedrock / bị chặn): bỏ qua khóa này
            s.waiting = false;
            p.closeInventory();
            s.index++;
            Bukkit.getScheduler().runTaskLater(plugin, () -> next(s), 2L);
        }, timeout);
    }

    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepare(PrepareAnvilEvent e) {
        if (!(e.getView().getPlayer() instanceof Player p)) return;
        final Session s = sessions.get(p.getUniqueId());
        if (s == null || !s.waiting || s.inv == null) return;
        if (!e.getView().getTopInventory().equals(s.inv)) return;
        e.setResult(null); // không cho lấy vật phẩm ra

        String text = e.getInventory().getRenameText();
        if (text == null || text.isEmpty()) return; // lần tính toán lúc vừa mở, chưa có chữ

        Probe pr = s.probes.get(s.index);
        s.waiting = false;
        if (!text.equals(pr.key)) {
            // khóa đã được dịch -> mod có thật trên máy người chơi
            PlayerData d = plugin.data(p);
            if (d.mods.add(pr.name)) {
                plugin.violations().flag(p, "mod-detected", plugin.num("mod-detected", "vl", 20),
                        pr.name + " (" + pr.key + " -> \"" + text + "\")");
            }
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (sessions.get(p.getUniqueId()) != s) return;
            p.closeInventory();
            s.index++;
            Bukkit.getScheduler().runTaskLater(plugin, () -> next(s), 2L);
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        Session s = sessions.get(p.getUniqueId());
        if (s != null && s.inv != null && e.getView().getTopInventory().equals(s.inv)) e.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player p)) return;
        Session s = sessions.get(p.getUniqueId());
        if (s == null || s.inv == null || !e.getView().getTopInventory().equals(s.inv)) return;
        if (s.waiting) {
            // người chơi tự đóng giao diện trước khi có kết quả: bỏ qua khóa này
            s.waiting = false;
            s.index++;
            Bukkit.getScheduler().runTaskLater(plugin, () -> next(s), 5L);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        sessions.remove(e.getPlayer().getUniqueId());
    }
}
