package io.github.ilongake.ribboneconomy.feature.horserace;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * レースコース（スタート地点・ゴール地点・任意の中継ウェイポイント）の管理。
 * keiba-course.yml に保存する。
 *
 * <p>馬は [スタート → ウェイポイント… → ゴール] の折れ線を辿って走る。
 * シミュレーション上の進行率（0.0〜1.0）を折れ線上の位置に変換する。</p>
 */
public class CourseManager {

    private final JavaPlugin plugin;
    private final File file;
    private Location start;
    private Location goal;
    private final List<Location> waypoints = new ArrayList<>();

    public CourseManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "keiba-course.yml");
        load();
    }

    /** コースが使用可能か（スタートとゴールが設定済みで同じワールド）。 */
    public boolean isReady() {
        return start != null && goal != null
                && start.getWorld() != null
                && start.getWorld().equals(goal.getWorld());
    }

    /** パスの全ポイント（スタート→ウェイポイント→ゴール）。未設定なら空。 */
    public List<Location> getPathPoints() {
        List<Location> points = new ArrayList<>();
        if (start == null || goal == null) {
            return points;
        }
        points.add(start);
        for (Location wp : waypoints) {
            if (wp != null && wp.getWorld() != null && wp.getWorld().equals(start.getWorld())) {
                points.add(wp);
            }
        }
        points.add(goal);
        return points;
    }

    /** パスの総延長（ブロック ≒ m）。 */
    public double getTotalLength() {
        List<Location> points = getPathPoints();
        double total = 0;
        for (int i = 1; i < points.size(); i++) {
            total += points.get(i).distance(points.get(i - 1));
        }
        return total;
    }

    /**
     * 進行率と横方向オフセット（ブロック）から位置を返す。
     * 向き（yaw）は進行方向に合わせて設定される。
     *
     * <p>fraction が 1.0 を超えた場合は、最終区間（最後のウェイポイント→ゴール）の
     * 方向へゴールを越えて延長した位置を返す。ゴール後の駆け抜け演出用。</p>
     *
     * @param fraction       進行率（1.0 = ゴール。1.0超はゴールの先への延長）
     * @param lateralOffset  進行方向に対して右方向へのオフセット（ゲートの横並び用）
     */
    public Location pointAt(double fraction, double lateralOffset) {
        List<Location> points = getPathPoints();
        if (points.isEmpty()) {
            return null;
        }
        if (points.size() == 1) {
            return points.get(0).clone();
        }
        double total = getTotalLength();
        double target = Math.max(0, fraction) * total;

        double walked = 0;
        for (int i = 1; i < points.size(); i++) {
            Location a = points.get(i - 1);
            Location b = points.get(i);
            double segLen = a.distance(b);
            if (walked + segLen >= target || i == points.size() - 1) {
                double segFraction = segLen == 0 ? 0 : (target - walked) / segLen;
                if (i == points.size() - 1) {
                    // 最終区間だけは 1.0 を超えて延長を許す（ゴール後の駆け抜け）
                    segFraction = Math.max(0, segFraction);
                } else {
                    segFraction = Math.max(0, Math.min(1.0, segFraction));
                }
                Location pos = a.clone().add(b.clone().subtract(a).multiply(segFraction));
                // 進行方向と横方向オフセット
                Vector dir = b.clone().subtract(a).toVector();
                dir.setY(0);
                if (dir.lengthSquared() > 0) {
                    dir.normalize();
                    Vector side = new Vector(-dir.getZ(), 0, dir.getX());
                    pos.add(side.multiply(lateralOffset));
                    pos.setYaw((float) Math.toDegrees(Math.atan2(-dir.getX(), dir.getZ())));
                }
                pos.setPitch(0);
                return pos;
            }
            walked += segLen;
        }
        return points.get(points.size() - 1).clone();
    }

    public void setStart(Location start) {
        this.start = start;
        save();
    }

    public void setGoal(Location goal) {
        this.goal = goal;
        save();
    }

    public void addWaypoint(Location waypoint) {
        waypoints.add(waypoint);
        save();
    }

    public void clearWaypoints() {
        waypoints.clear();
        save();
    }

    public Location getStart() {
        return start;
    }

    public Location getGoal() {
        return goal;
    }

    public List<Location> getWaypoints() {
        return waypoints;
    }

    // ============================================================
    // 永続化（DataManager と同じ YAML 方式）
    // ============================================================

    public void save() {
        FileConfiguration config = new YamlConfiguration();
        if (start != null) {
            writeLocation(config, "start", start);
        }
        if (goal != null) {
            writeLocation(config, "goal", goal);
        }
        List<String> wpList = new ArrayList<>();
        for (Location wp : waypoints) {
            wpList.add(serialize(wp));
        }
        config.set("waypoints", wpList);
        try {
            if (!file.getParentFile().exists()) {
                file.getParentFile().mkdirs();
            }
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("keiba-course.yml の保存に失敗: " + e.getMessage());
        }
    }

    public void load() {
        waypoints.clear();
        start = null;
        goal = null;
        if (!file.exists()) {
            return;
        }
        FileConfiguration config = YamlConfiguration.loadConfiguration(file);
        start = readLocation(config, "start");
        goal = readLocation(config, "goal");
        for (String s : config.getStringList("waypoints")) {
            Location loc = deserialize(s);
            if (loc != null) {
                waypoints.add(loc);
            }
        }
    }

    private void writeLocation(FileConfiguration config, String path, Location loc) {
        config.set(path, serialize(loc));
    }

    private Location readLocation(FileConfiguration config, String path) {
        String s = config.getString(path);
        return s == null ? null : deserialize(s);
    }

    private String serialize(Location loc) {
        return loc.getWorld().getName() + "," + loc.getX() + "," + loc.getY() + "," + loc.getZ();
    }

    private Location deserialize(String s) {
        try {
            String[] parts = s.split(",");
            World world = Bukkit.getWorld(parts[0]);
            if (world == null) {
                return null;
            }
            return new Location(world,
                    Double.parseDouble(parts[1]),
                    Double.parseDouble(parts[2]),
                    Double.parseDouble(parts[3]));
        } catch (Exception e) {
            return null;
        }
    }
}
