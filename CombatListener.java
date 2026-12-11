package vn.astraguard;

import org.bukkit.FluidCollisionMode;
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
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Kiểm tra chiến đấu:
 *  - AutoClicker: CPS + độ đều của nhịp bấm.
 *  - Reach: tầm đánh (tính từ mắt tới hộp va chạm gần nhất).
 *  - Hitbox: đòn đánh mà tia nhìn KHÔNG chạm hộp va chạm thật của mục tiêu (hack phóng to hitbox).
 *  - KillAura: góc lệch tới điểm gần nhất, đánh nhiều mục tiêu cùng lúc, đánh xuyên block,
 *    xoay đầu giật rồi trả về (aim snap), tỉ lệ trúng gần như tuyệt đối / đánh không vung tay.
 */
final class CombatListener implements Listener {

    private final AstraGuard plugin;

    CombatListener(AstraGuard plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------
    //  Theo dõi xoay đầu (để bắt aim snap)
    // ------------------------------------------------------------------

    private static double normalize(double a) {
        while (a > 180.0) a -= 360.0;
        while (a < -180.0) a += 360.0;
        return a;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRotate(PlayerMoveEvent e) {
        Location from = e.getFrom();
        Location to = e.getTo();
        if (to == null) return;
        double dyaw = normalize(to.getYaw() - from.getYaw());
        if (Math.abs(dyaw) < 0.01) return;
        if (!plugin.enabled("killaura")) return;

        Player p = e.getPlayer();
        PlayerData d = plugin.data(p);
        long now = System.currentTimeMillis();
        d.yawDeltas.addLast(new double[]{now, dyaw});
        while (!d.yawDeltas.isEmpty() && now - (long) d.yawDeltas.peekFirst()[0] > 400L) d.yawDeltas.pollFirst();

        if (!d.pendingSnap) return;
        if (now - d.snapTime > 250L) {
            d.pendingSnap = false;
            return;
        }
        double back = plugin.num("killaura", "snap-back-yaw", 45.0);
        // vừa giật đầu về phía mục tiêu để đánh, rồi lại giật NGƯỢC trả về ngay: đặc trưng của aura xoay đầu giả
        if (Math.signum(dyaw) == -Math.signum(d.snapDelta) && Math.abs(dyaw) >= back && !plugin.skip(p, d)) {
            d.pendingSnap = false;
            if (now - d.snapStrikeTime > 15000L) d.snapStrikes = 0;
            d.snapStrikes++;
            d.snapStrikeTime = now;
            if (d.snapStrikes >= 3) {
                plugin.violations().flag(p, "killaura", 3.0,
                        String.format(Locale.ROOT, "giật đầu %.0f° để đánh rồi trả về %.0f°", Math.abs(d.snapDelta), Math.abs(dyaw)));
                d.snapStrikes = 0;
            }
        }
    }

    // ------------------------------------------------------------------
    //  AutoClicker + đếm vung tay
    // ------------------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSwing(PlayerAnimationEvent e) {
        if (e.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        Player p = e.getPlayer();
        PlayerData d = plugin.data(p);
        long now = System.currentTimeMillis();

        // đếm vung tay trong cửa sổ 12 giây (để tính tỉ lệ trúng)
        if (d.ratioStart == 0 || now - d.ratioStart > 12000L) {
            d.ratioStart = now;
            d.ratioSwings = 0;
            d.ratioHits = 0;
        }
        d.ratioSwings++;

        if (!plugin.enabled("autoclicker") || plugin.skip(p, d)) return;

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
    //  Đòn đánh: Reach / Hitbox / KillAura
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
        if (plugin.enabled("hitbox")) hitbox(p, d, eye, box, now);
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

    /**
     * Hitbox: người chơi thật chỉ đánh được khi tia nhìn chạm hộp va chạm của mục tiêu. Hack "Hitbox" phóng to hộp ở phía client
     * nên đòn đánh lọt cả khi tia nhìn đi lệch khỏi hộp thật. Cho dung sai theo ping vì mục tiêu có thể vừa di chuyển.
     */
    private void hitbox(Player p, PlayerData d, Location eye, BoundingBox box, long now) {
        double tol = plugin.num("hitbox", "tolerance", 0.35)
                + Math.min(plugin.num("hitbox", "ping-extra-max", 0.8), p.getPing() / 1000.0 * 5.6);
        double reachMax = plugin.num("reach", "max", 3.6) + 1.5;
        BoundingBox expanded = box.clone().expand(tol);
        RayTraceResult hit = expanded.rayTrace(eye.toVector(), eye.getDirection(), reachMax);
        if (hit != null) return;

        if (now - d.hitboxStrikeTime > 10000L) d.hitboxStrikes = 0;
        d.hitboxStrikes++;
        d.hitboxStrikeTime = now;
        int need = (int) plugin.num("hitbox", "strikes", 3);
        if (d.hitboxStrikes >= need) {
            plugin.violations().flag(p, "hitbox", 2.5,
                    String.format(Locale.ROOT, "đánh trúng dù tia nhìn lệch khỏi hộp va chạm (dung sai %.2f)", tol));
            d.hitboxStrikes = 0;
        }
    }

    private void killaura(Player p, PlayerData d, Location eye, BoundingBox box, LivingEntity target, long now) {
        Vector eyeVec = eye.toVector();
        Vector near = nearestPoint(eyeVec, box);
        Vector toNear = near.clone().subtract(eyeVec);
        double distNear = toNear.length();

        // 1) góc lệch giữa hướng nhìn và điểm gần nhất của mục tiêu
        if (distNear > 0.8) {
            double angle = Math.toDegrees(eye.getDirection().angle(toNear));
            if (angle > plugin.num("killaura", "max-angle", 75.0)) {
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

        // 2) đánh xuyên block (không có đường nhìn tới mục tiêu)
        if (distNear > 1.0 && p.getWorld() == target.getWorld()) {
            RayTraceResult wall = p.getWorld().rayTraceBlocks(eye, toNear.clone().normalize(), distNear - 0.15,
                    FluidCollisionMode.NEVER, true);
            if (wall != null && wall.getHitBlock() != null) {
                if (now - d.wallStrikeTime > 10000L) d.wallStrikes = 0;
                d.wallStrikes++;
                d.wallStrikeTime = now;
                if (d.wallStrikes >= (int) plugin.num("killaura", "wall-strikes", 3)) {
                    plugin.violations().flag(p, "killaura", 3.0, "đánh xuyên block (" + wall.getHitBlock().getType() + ")");
                    d.wallStrikes = 0;
                }
            }
        }

        // 3) đánh nhiều mục tiêu khác nhau trong thời gian rất ngắn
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

        // 4) aim snap: ngay trước đòn đánh có cú giật đầu lớn -> theo dõi xem có giật ngược trả về không
        double snapPre = plugin.num("killaura", "snap-yaw", 70.0);
        double maxDelta = 0;
        double signed = 0;
        for (double[] rec : d.yawDeltas) {
            if (now - (long) rec[0] <= 150L && Math.abs(rec[1]) > Math.abs(maxDelta)) {
                maxDelta = rec[1];
                signed = rec[1];
            }
        }
        if (Math.abs(maxDelta) >= snapPre) {
            d.pendingSnap = true;
            d.snapTime = now;
            d.snapDelta = signed;
        }

        // 5) tỉ lệ trúng gần như tuyệt đối khi đánh người chơi / đánh mà không vung tay
        if (target instanceof Player) {
            d.ratioHits++;
            int minHits = (int) plugin.num("killaura", "ratio-min-hits", 14);
            if (d.ratioHits >= minHits) {
                double ratio = d.ratioSwings == 0 ? 2.0 : (double) d.ratioHits / d.ratioSwings;
                if (d.ratioHits > d.ratioSwings + 2) {
                    plugin.violations().flag(p, "killaura", 3.0,
                            d.ratioHits + " đòn trúng nhưng chỉ " + d.ratioSwings + " lần vung tay (đánh không vung tay)");
                    d.ratioHits = 0;
                    d.ratioSwings = 0;
                } else if (ratio > plugin.num("killaura", "ratio-max", 0.93)) {
                    plugin.violations().flag(p, "killaura", 2.0,
                            String.format(Locale.ROOT, "trúng %d/%d đòn (%.0f%%) - chính xác bất thường",
                                    d.ratioHits, d.ratioSwings, ratio * 100));
                    d.ratioHits = 0;
                    d.ratioSwings = 0;
                }
            }
        }
    }

    // ------------------------------------------------------------------
    //  Tiện ích hình học
    // ------------------------------------------------------------------

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static Vector nearestPoint(Vector p, BoundingBox b) {
        return new Vector(clamp(p.getX(), b.getMinX(), b.getMaxX()),
                clamp(p.getY(), b.getMinY(), b.getMaxY()),
                clamp(p.getZ(), b.getMinZ(), b.getMaxZ()));
    }

    /** Khoảng cách từ điểm tới hộp va chạm gần nhất (0 nếu điểm nằm trong hộp). */
    private static double distanceToBox(Location p, BoundingBox b) {
        double dx = Math.max(Math.max(b.getMinX() - p.getX(), 0.0), p.getX() - b.getMaxX());
        double dy = Math.max(Math.max(b.getMinY() - p.getY(), 0.0), p.getY() - b.getMaxY());
        double dz = Math.max(Math.max(b.getMinZ() - p.getZ(), 0.0), p.getZ() - b.getMaxZ());
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
