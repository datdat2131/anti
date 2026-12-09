package vn.astraguard;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.entity.Shulker;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerRiptideEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.event.vehicle.VehicleExitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Locale;

/**
 * Kiểm tra di chuyển: Speed (tốc độ ngang quá cao) và Fly (lơ lửng / bay lên quá cao).
 * Có miễn trừ cho: dịch chuyển, bị đánh văng, elytra, riptide, phương tiện, chế độ bay, nước, thang, mạng nhện, slime...
 */
final class MovementListener implements Listener {

    private static final PotionEffectType SPEED = AstraGuard.eff("SPEED");
    private static final PotionEffectType JUMP = AstraGuard.eff("JUMP_BOOST", "JUMP");
    private static final PotionEffectType LEVITATION = AstraGuard.eff("LEVITATION");
    private static final PotionEffectType SLOW_FALL = AstraGuard.eff("SLOW_FALLING");
    private static final PotionEffectType DOLPHIN = AstraGuard.eff("DOLPHINS_GRACE");

    private final AstraGuard plugin;

    MovementListener(AstraGuard plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------
    //  Ghi lại các sự kiện làm thay đổi chuyển động hợp lệ
    // ------------------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR)
    public void onTeleport(PlayerTeleportEvent e) {
        PlayerData d = plugin.data(e.getPlayer());
        d.lastTeleport = System.currentTimeMillis();
        d.resetMovement();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        PlayerData d = plugin.data(e.getPlayer());
        d.lastTeleport = System.currentTimeMillis();
        d.resetMovement();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent e) {
        PlayerData d = plugin.data(e.getPlayer());
        d.lastTeleport = System.currentTimeMillis();
        d.resetMovement();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onVelocity(PlayerVelocityEvent e) {
        plugin.data(e.getPlayer()).lastVelocity = System.currentTimeMillis();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p) plugin.data(p).lastDamaged = System.currentTimeMillis();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onGlide(EntityToggleGlideEvent e) {
        if (e.getEntity() instanceof Player p) plugin.data(p).lastGlide = System.currentTimeMillis();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRiptide(PlayerRiptideEvent e) {
        plugin.data(e.getPlayer()).lastRiptide = System.currentTimeMillis();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onFlightToggle(PlayerToggleFlightEvent e) {
        plugin.data(e.getPlayer()).lastFlightToggle = System.currentTimeMillis();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onGameMode(PlayerGameModeChangeEvent e) {
        PlayerData d = plugin.data(e.getPlayer());
        d.lastGameMode = System.currentTimeMillis();
        d.resetMovement();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onVehicleExit(VehicleExitEvent e) {
        if (e.getExited() instanceof Player p) plugin.data(p).lastVehicle = System.currentTimeMillis();
    }

    // ------------------------------------------------------------------
    //  Kiểm tra mỗi lần di chuyển
    // ------------------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        PlayerData d = plugin.data(p);
        if (plugin.skip(p, d)) {
            d.resetMovement();
            return;
        }
        Location from = e.getFrom();
        Location to = e.getTo();
        if (to == null || from.getWorld() != to.getWorld()) {
            d.resetMovement();
            return;
        }
        // chỉ xoay đầu: bỏ qua
        if (from.getX() == to.getX() && from.getY() == to.getY() && from.getZ() == to.getZ()) return;

        long now = System.currentTimeMillis();
        if (exempt(p, d, now)) {
            d.resetMovement();
            return;
        }
        if (plugin.enabled("speed")) speed(p, d, from, to, now);
        if (plugin.enabled("fly")) fly(p, d, from, to);
    }

    private boolean exempt(Player p, PlayerData d, long now) {
        if (p.getAllowFlight() || p.isFlying() || p.isGliding() || p.isRiptiding() || p.isInsideVehicle() || p.isDead()) {
            return true;
        }
        if (now - d.lastTeleport < 1500 || now - d.lastDamaged < 1200 || now - d.lastVelocity < 1200) return true;
        if (now - d.lastGlide < 2500 || now - d.lastRiptide < 3000 || now - d.lastVehicle < 1500) return true;
        if (now - d.lastFlightToggle < 2000 || now - d.lastGameMode < 2000) return true;
        return LEVITATION != null && p.hasPotionEffect(LEVITATION);
    }

    // ------------------------------------------------------------------
    //  Speed
    // ------------------------------------------------------------------

    private void speed(Player p, PlayerData d, Location from, Location to, long now) {
        double dist = Math.hypot(to.getX() - from.getX(), to.getZ() - from.getZ());
        if (d.winStart == 0) {
            d.winStart = now;
            d.winDist = dist;
            return;
        }
        long elapsed = now - d.winStart;
        if (elapsed > 2500) { // đứng yên quá lâu: mở cửa sổ đo mới
            d.winStart = now;
            d.winDist = dist;
            return;
        }
        d.winDist += dist;
        if (elapsed < 1000) return;

        double bps = d.winDist * 1000.0 / elapsed;
        d.winDist = 0;
        d.winStart = now;

        double max = plugin.num("speed", "max-bps", 9.0);
        max *= p.getWalkSpeed() / 0.2;
        if (SPEED != null) {
            PotionEffect pe = p.getPotionEffect(SPEED);
            if (pe != null) max *= 1.0 + 0.2 * (pe.getAmplifier() + 1);
        }
        if (DOLPHIN != null && p.hasPotionEffect(DOLPHIN)) max *= 1.4;
        if (onIce(to)) max *= plugin.num("speed", "ice-multiplier", 1.7);

        if (bps > max) {
            d.speedStrikes++;
            if (d.speedStrikes >= 2) {
                double add = Math.min(4.0, 1.0 + (bps - max) / max * 4.0);
                plugin.violations().flag(p, "speed", add,
                        String.format(Locale.ROOT, "%.1f b/s (tối đa %.1f)", bps, max));
            }
        } else {
            d.speedStrikes = Math.max(0, d.speedStrikes - 1);
        }
    }

    private boolean onIce(Location l) {
        Material m = l.clone().subtract(0, 0.5, 0).getBlock().getType();
        return m == Material.ICE || m == Material.PACKED_ICE || m == Material.BLUE_ICE || m == Material.FROSTED_ICE;
    }

    // ------------------------------------------------------------------
    //  Fly
    // ------------------------------------------------------------------

    private void fly(Player p, PlayerData d, Location from, Location to) {
        if ((SLOW_FALL != null && p.hasPotionEffect(SLOW_FALL)) || p.isSwimming() || supported(to)) {
            d.airTicks = 0;
            d.hoverTicks = 0;
            d.rise = 0;
            return;
        }
        d.airTicks++;
        double dy = to.getY() - from.getY();
        if (dy > 0) {
            d.rise += dy;
        } else if (dy < -0.1) {
            d.rise = 0;
        }
        if (Math.abs(dy) < 0.003) d.hoverTicks++;
        else d.hoverTicks = 0;

        int hover = (int) plugin.num("fly", "hover-ticks", 12);
        if (d.hoverTicks >= hover && d.airTicks > hover) {
            plugin.violations().flag(p, "fly", 2.0, "lơ lửng " + d.hoverTicks + " tick");
            d.hoverTicks = 0;
        }

        double maxRise = plugin.num("fly", "max-rise", 1.6);
        if (JUMP != null) {
            PotionEffect pe = p.getPotionEffect(JUMP);
            if (pe != null) maxRise += 0.9 * (pe.getAmplifier() + 1);
        }
        if (d.rise > maxRise) {
            plugin.violations().flag(p, "fly", 3.0,
                    String.format(Locale.ROOT, "bay lên %.2f block (tối đa %.2f)", d.rise, maxRise));
            d.rise = 0;
        }
    }

    private boolean special(Material m) {
        return Tag.CLIMBABLE.isTagged(m) || m == Material.COBWEB || m == Material.SWEET_BERRY_BUSH
                || m == Material.POWDER_SNOW || m == Material.BUBBLE_COLUMN || m == Material.SCAFFOLDING
                || m == Material.HONEY_BLOCK;
    }

    /** Người chơi đang có chỗ tựa hợp lệ (mặt đất, nước, thang, mạng nhện, slime, thuyền...) không. */
    private boolean supported(Location l) {
        World w = l.getWorld();
        if (w == null) return true;
        double x = l.getX();
        double y = l.getY();
        double z = l.getZ();
        int bx = (int) Math.floor(x);
        int by = (int) Math.floor(y);
        int bz = (int) Math.floor(z);

        // chân và đầu đang ở trong khối đặc biệt / chất lỏng
        for (int dy = 0; dy <= 1; dy++) {
            Block b = w.getBlockAt(bx, by + dy, bz);
            if (b.isLiquid() || special(b.getType())) return true;
        }
        // ngay dưới chân (tối đa 3 block): slime, giường, mật ong... có thể nảy người lên
        for (int dy = 1; dy <= 3; dy++) {
            Material m = w.getBlockAt(bx, by - dy, bz).getType();
            if (m == Material.SLIME_BLOCK || m == Material.HONEY_BLOCK || Tag.BEDS.isTagged(m)
                    || m == Material.POWDER_SNOW || m == Material.BUBBLE_COLUMN) {
                return true;
            }
        }
        // đứng trên / sát một khối cứng
        double[] offs = {-0.3, 0.0, 0.3};
        for (double ox : offs) {
            for (double oz : offs) {
                int cx = (int) Math.floor(x + ox);
                int cz = (int) Math.floor(z + oz);
                if (!w.getBlockAt(cx, (int) Math.floor(y - 0.2), cz).isPassable()) return true;
                if (!w.getBlockAt(cx, by, cz).isPassable()) return true;
            }
        }
        // đứng trên thuyền / xe goòng / shulker
        for (Entity en : w.getNearbyEntities(l.clone().add(0, -0.4, 0), 0.7, 0.6, 0.7)) {
            if (en instanceof Boat || en instanceof Shulker || en instanceof Minecart) return true;
        }
        return false;
    }
}
