package io.github.ilongake.ribboneconomy.feature.ownerboss;

import io.github.ilongake.ribboneconomy.feature.party.PartyManager;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * ワールドオーナーボスダンジョンの入口
 *
 * 設定は plugins/RPGEconomy/ownerboss.yml に保存される。
 * ・owner-name … ボスになるプレイヤー名
 * ・prefloor-mob … 前層で湧かせる MythicMobs のモブID（実在するIDに書き換える）
 * ・waves.<難易度> … 層ごとの敵の数
 * ・locations.start / locations.boss … /syovu setspawn で登録
 */
public class OwnerBossFeature {

    private final JavaPlugin plugin;
    private final PartyManager party;
    private final File configFile;
    private final YamlConfiguration config;

    public OwnerBossFeature(JavaPlugin plugin, PartyManager party) {
        this.plugin = plugin;
        this.party = party;
        this.configFile = new File(plugin.getDataFolder(), "ownerboss.yml");
        this.config = YamlConfiguration.loadConfiguration(configFile);
        applyDefaults();
    }

    public void register() {
        OwnerBossManager manager = new OwnerBossManager(plugin, this, party);
        plugin.getServer().getPluginManager().registerEvents(manager, plugin);
        if (plugin.getCommand("syovu") != null) {
            plugin.getCommand("syovu").setExecutor(manager);
        }
        manager.startTicker();
    }

    private void applyDefaults() {

        boolean changed = false;

        if (!config.contains("owner-name")) {
            config.set("owner-name", "syovu");
            changed = true;
        }
        if (!config.contains("prefloor-mob")) {
            config.set("prefloor-mob", "WeakMob");
            changed = true;
        }
        if (!config.contains("room-radius")) {
            config.set("room-radius", 12);
            changed = true;
        }

        if (!config.contains("stage-mobs.1")) {
            config.set("stage-mobs.1", "SyoveZombie");
            changed = true;
        }
        if (!config.contains("stage-mobs.2")) {
            config.set("stage-mobs.2", "SyoveSkeleton");
            changed = true;
        }
        if (!config.contains("stage-mobs.3")) {
            config.set("stage-mobs.3", "SyoveSpider");
            changed = true;
        }
        if (!config.contains("stage-mobs.4")) {
            config.set("stage-mobs.4", "SyoveEnderman");
            changed = true;
        }
        if (!config.contains("stage-names.1")) {
            config.set("stage-names.1", "ダンジョンゾンビ");
            changed = true;
        }
        if (!config.contains("stage-names.2")) {
            config.set("stage-names.2", "ダンジョンスケルトン");
            changed = true;
        }
        if (!config.contains("stage-names.3")) {
            config.set("stage-names.3", "ダンジョンスパイダー");
            changed = true;
        }
        if (!config.contains("stage-names.4")) {
            config.set("stage-names.4", "ダンジョンエンダーマン");
            changed = true;
        }
        if (!config.contains("stage-count")) {
            config.set("stage-count", 10);
            changed = true;
        }

        if (changed) {
            save();
        }
    }

    private void save() {
        try {
            config.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().warning("ownerboss.yml の保存に失敗: " + e.getMessage());
        }
    }

    public String ownerName() {
        return config.getString("owner-name", "syovu");
    }

    public String prefloorMob() {
        return config.getString("prefloor-mob", "WeakMob");
    }

    public int roomRadius() {
        return config.getInt("room-radius", 12);
    }

    /**
     * ボス部屋の範囲内かどうか
     * 座標範囲（room-pos1 / room-pos2）が設定されていれば直方体で判定、
     * 未設定なら boss 地点からの半径で判定する。
     */
    public boolean bossRoomContains(Location loc) {

        Location pos1 = config.getLocation("locations.room-pos1");
        Location pos2 = config.getLocation("locations.room-pos2");

        if (pos1 != null && pos2 != null && pos1.getWorld() != null) {
            if (!pos1.getWorld().equals(loc.getWorld())) {
                return false;
            }
            double minX = Math.min(pos1.getX(), pos2.getX());
            double maxX = Math.max(pos1.getX(), pos2.getX());
            double minY = Math.min(pos1.getY(), pos2.getY());
            double maxY = Math.max(pos1.getY(), pos2.getY());
            double minZ = Math.min(pos1.getZ(), pos2.getZ());
            double maxZ = Math.max(pos1.getZ(), pos2.getZ());
            return loc.getX() >= minX && loc.getX() <= maxX + 1
                    && loc.getY() >= minY && loc.getY() <= maxY + 1
                    && loc.getZ() >= minZ && loc.getZ() <= maxZ + 1;
        }

        Location boss = locationOf("boss");
        return boss != null
                && boss.getWorld() != null
                && boss.getWorld().equals(loc.getWorld())
                && loc.distance(boss) <= roomRadius();
    }

    public void saveRoomCorner(String key, Location location) {
        config.set("locations." + key, location);
        save();
    }

    public String stageMob(int stage) {
        return config.getString("stage-mobs." + stage, "WeakMob");
    }

    public String stageName(int stage) {
        return config.getString("stage-names." + stage, "");
    }

    public int stageCount() {
        return config.getInt("stage-count", 10);
    }

    public void savePrefloorCorner(String key, Location location) {
        config.set("locations." + key, location);
        save();
    }

    /**
     * 前層エリアの中心（エリア未設定なら prefloor 地点、それも無ければ start 地点）
     */
    public Location prefloorCenter() {
        Location pos1 = config.getLocation("locations.prefloor-pos1");
        Location pos2 = config.getLocation("locations.prefloor-pos2");
        if (pos1 != null && pos2 != null && pos1.getWorld() != null) {
            return new Location(pos1.getWorld(),
                    (pos1.getX() + pos2.getX()) / 2,
                    Math.min(pos1.getY(), pos2.getY()),
                    (pos1.getZ() + pos2.getZ()) / 2);
        }
        Location prefloor = locationOf("prefloor");
        return prefloor != null ? prefloor : locationOf("start");
    }

    public double prefloorRadiusX() {
        Location pos1 = config.getLocation("locations.prefloor-pos1");
        Location pos2 = config.getLocation("locations.prefloor-pos2");
        if (pos1 != null && pos2 != null) {
            return Math.abs(pos1.getX() - pos2.getX()) / 2;
        }
        return 6;
    }

    public double prefloorRadiusZ() {
        Location pos1 = config.getLocation("locations.prefloor-pos1");
        Location pos2 = config.getLocation("locations.prefloor-pos2");
        if (pos1 != null && pos2 != null) {
            return Math.abs(pos1.getZ() - pos2.getZ()) / 2;
        }
        return 6;
    }

    /**
     * 前層エリア内のランダムな湧き位置
     */
    public Location randomPrefloorLocation(java.util.Random random) {
        Location pos1 = config.getLocation("locations.prefloor-pos1");
        Location pos2 = config.getLocation("locations.prefloor-pos2");
        if (pos1 != null && pos2 != null && pos1.getWorld() != null) {
            double minX = Math.min(pos1.getX(), pos2.getX());
            double maxX = Math.max(pos1.getX(), pos2.getX());
            double minZ = Math.min(pos1.getZ(), pos2.getZ());
            double maxZ = Math.max(pos1.getZ(), pos2.getZ());
            double x = minX + random.nextDouble() * Math.max(1, maxX - minX);
            double z = minZ + random.nextDouble() * Math.max(1, maxZ - minZ);
            return new Location(pos1.getWorld(), x,
                    Math.min(pos1.getY(), pos2.getY()), z);
        }
        return locationOf("prefloor");
    }

    public Location locationOf(String key) {
        return config.getLocation("locations." + key);
    }

    public void saveLocation(String key, Location location) {
        config.set("locations." + key, location);
        save();
    }
}
