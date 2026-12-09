package vn.astraguard;

import org.bukkit.Location;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Kiểm tra chiến đấu: AutoClicker (CPS + độ đều), Reach (tầm đánh), KillAura (góc lệch + đánh nhiều mục tiêu cùng lúc). */
final class CombatListener implements Listener {

    private final AstraGuard plugin;

    CombatListener(AstraGuard plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------
    //  AutoClicker
    // ------------------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSwing(PlayerAnimationEvent e) {
        if (e.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        if (!plugin.enabled("autoclicker")) return;
        Player p = e.getPlayer();
        PlayerData d = plugin.data(p);
        if (plugin.skip(p, d)) return;

        long now = System.currentTimeMillis();
        d.swings.addLast(now);
        while (!d.swings.isEmpty() && now - d.swings.peekFirst() > 1000L) d.swings.pollFirst();

        if (d.lastSwing != 0) {
            long gap = now - d.lastSwing;
            if (gap < 1000L) {
                d.intervals.addLast(gap);
                if (d.intervals.size() > 40) d.intervals.pollFirst();
            } else {
                d.intervals.clear();
            }
        }
        d.lastSwing = now;

        int cps = d.swings.size();
        double maxCps = plugin.num("autoclicker", "max-cps", 22);
        if (cps > maxCps) {
            plugin.violations().flag(p, "autoclicker", 1.0 + (cps - maxCps) * 0.5, cps + " CPS");
            return;
        }

        // độ đều: người thật bấm không bao giờ đều tăm tắp như máy
        int need = (int) plugin.num("autoclicker", "consistency-samples", 30);
        if (d.intervals.size() >= need && cps >= plugin.num("autoclicker", "consistency-min-cps", 10)) {
            double sum = 0;
            for (long g : d.intervals) sum += g;
            double mean = sum / d.intervals.size();
            double var = 0;
            for (long g : d.intervals) var += (g - mean) * (g - mean);
            double sd = Math.sqrt(var / d.intervals.size());
            if (sd < plugin.num("autoclicker", "min-stddev-ms", 4.0) && mean < 150.0) {
                plugin.violations().flag(p, "autoclicker", 2.0,
                        String.format(Locale.ROOT, "bấm đều bất thường (σ=%.1fms, %.1f CPS)", sd, 1000.0 / mean));
                d.intervals.clear();
            }
        }
    }

    // ------------------------------------------------------------------
    //  Reach / KillAura
    // ------------------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(e.getEntity() instanceof LivingEntity target) || target instanceof ArmorStand || target.equals(p)) return;
        PlayerData d = plugin.data(p);
        if (plugin.skip(p, d)) return;

        long now = System.currentTimeMillis();
        Location eye = p.getEyeLocation();
        BoundingBox box = target.getBoundingBox();

        if (plugin.enabled("reach")) reach(p, d, eye, box, now);
        if (plugin.enabled("killaura")) killaura(p, d, eye, box, target, now);
    }

    private void reach(Player p, PlayerData d, Location eye, BoundingBox box, long now) {
        double dist = distanceToBox(eye, box);
        double max = plugin.num("reach", "max", 3.6) + Math.min(0.6, p.getPing() / 1000.0 * 2.0);
        if (dist <= max) return;
        if (now - d.reachStrikeTime > 8000L) d.reachStrikes = 0;
        d.reachStrikes++;
        d.reachStrikeTime = now;
        if (d.reachStrikes >= 2) {
            plugin.violations().flag(p, "reach", 1.0 + (dist - max) * 3.0,
                    String.format(Locale.ROOT, "đánh từ %.2f block (tối đa %.2f)", dist, max));
        }
    }

    private void killaura(Player p, PlayerData d, Location eye, BoundingBox box, LivingEntity target, long now) {
        // 1) góc lệch giữa hướng nhìn và mục tiêu
        Vector toTarget = box.getCenter().subtract(eye.toVector());
        if (toTarget.lengthSquared() > 1.0) {
            double angle = Math.toDegrees(eye.getDirection().angle(toTarget));
            if (angle > plugin.num("killaura", "max-angle", 100.0)) {
                if (now - d.angleStrikeTime > 6000L) d.angleStrikes = 0;
                d.angleStrikes++;
                d.angleStrikeTime = now;
                if (d.angleStrikes >= 3) {
                    plugin.violations().flag(p, "killaura", 3.0,
                            String.format(Locale.ROOT, "đánh lệch hướng nhìn %.0f độ", angle));
                    d.angleStrikes = 0;
                }
            }
        }

        // 2) đánh nhiều mục tiêu khác nhau trong thời gian rất ngắn
        d.hitTimes.addLast(now);
        d.hitTargets.addLast(target.getUniqueId());
        while (!d.hitTimes.isEmpty() && now - d.hitTimes.peekFirst() > 600L) {
            d.hitTimes.pollFirst();
            d.hitTargets.pollFirst();
        }
        Set<UUID> distinct = new HashSet<>(d.hitTargets);
        int multi = (int) plugin.num("killaura", "multi-targets", 3);
        if (distinct.size() >= multi) {
            plugin.violations().flag(p, "killaura", 3.0, distinct.size() + " mục tiêu trong 0.6 giây");
            d.hitTimes.clear();
            d.hitTargets.clear();
        }
    }

    /** Khoảng cách từ điểm tới hộp va chạm gần nhất (0 nếu điểm nằm trong hộp). */
    private static double distanceToBox(Location p, BoundingBox b) {
        double dx = Math.max(Math.max(b.getMinX() - p.getX(), 0.0), p.getX() - b.getMaxX());
        double dy = Math.max(Math.max(b.getMinY() - p.getY(), 0.0), p.getY() - b.getMaxY());
        double dz = Math.max(Math.max(b.getMinZ() - p.getZ(), 0.0), p.getZ() - b.getMaxZ());
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
