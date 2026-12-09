package vn.astraguard;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Trạng thái theo dõi của từng người chơi (chỉ lưu trong bộ nhớ). */
final class PlayerData {

    final String name;

    // client
    String brand = null;
    final Set<String> channels = new LinkedHashSet<>();

    // thời điểm các sự kiện gần nhất (ms) - dùng để miễn trừ kiểm tra tránh báo oan
    long joinTime = System.currentTimeMillis();
    long lastTeleport = 0;
    long lastDamaged = 0;
    long lastVelocity = 0;
    long lastGlide = 0;
    long lastRiptide = 0;
    long lastVehicle = 0;
    long lastFlightToggle = 0;
    long lastGameMode = 0;

    // quyền bypass (cache vài giây cho nhẹ)
    boolean bypass = false;
    long nextPermCheck = 0;

    // di chuyển
    double winDist = 0;
    long winStart = 0;
    int speedStrikes = 0;
    int airTicks = 0;
    int hoverTicks = 0;
    double rise = 0;

    // chiến đấu
    final ArrayDeque<Long> swings = new ArrayDeque<>();
    final ArrayDeque<Long> intervals = new ArrayDeque<>();
    long lastSwing = 0;
    int reachStrikes = 0;
    long reachStrikeTime = 0;
    int angleStrikes = 0;
    long angleStrikeTime = 0;
    final ArrayDeque<Long> hitTimes = new ArrayDeque<>();
    final ArrayDeque<UUID> hitTargets = new ArrayDeque<>();

    // vi phạm
    final Map<String, Double> vl = new HashMap<>();
    final Map<String, Long> lastAlert = new HashMap<>();

    // nhân viên nhận cảnh báo?
    boolean alerts = true;

    PlayerData(String name) {
        this.name = name;
    }

    void resetMovement() {
        winDist = 0;
        winStart = 0;
        speedStrikes = 0;
        airTicks = 0;
        hoverTicks = 0;
        rise = 0;
    }
}
