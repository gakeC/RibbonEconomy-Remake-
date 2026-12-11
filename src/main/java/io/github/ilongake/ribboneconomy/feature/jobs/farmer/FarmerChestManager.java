package io.github.ilongake.ribboneconomy.feature.jobs.farmer;

import io.github.ilongake.ribboneconomy.core.EconomyService;
import io.github.ilongake.ribboneconomy.feature.jobs.JobManager;
import io.github.ilongake.ribboneconomy.feature.jobs.JobType;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * ファーマーチェストの管理クラス。
 *
 * 仕組み：
 * - 専用アイテム「ファーマーチェスト」（PDCで識別）を設置すると登録される。
 * - 設置した本人がベッドで寝て朝を迎えると、登録チェスト内の作物が
 *   価格表どおりに自動売却され、EconomyService へ入金される。
 * - 登録情報は plugins/RPGEconomy/farmer-chests.yml に保存され再起動後も保持。
 */
public class FarmerChestManager {

    /*
     * ==========================================================
     * 設定
     * ==========================================================
     */

    /** 専用アイテムを識別するPDCキー */
    public static final NamespacedKey CHEST_KEY =
            new NamespacedKey("ribboneconomy", "farmer_chest");

    /** 専用アイテムの入手に必要なファーマーレベル（/job farmerchest） */
    public static final int CHEST_UNLOCK_LEVEL = 20;

    /** 価格ボーナスが付くファーマーレベル */
    private static final int PRICE_BONUS_LEVEL = 40;

    /** 1回の就寝売却での入金上限（2026-12-10 アク決定：10万円） */
    private static final double SALE_CAP = 100_000D;

    /** Lv.40以上の価格倍率（旧・最低保証売買と同じ ×1.25） */
    private static final double PRICE_MULTIPLIER = 1.25D;

    /**
     * 売却価格表（1個あたり）。
     *
     * 旧・最低保証売買の GUARANTEE_PRICES の品目と基本価格を流用。
     * ※価格はすべて仮置き。調整はこの表だけで完結する。
     */
    private static final Map<Material, Double> CROP_PRICES = new LinkedHashMap<>();

    static {
        CROP_PRICES.put(Material.WHEAT, 5.0D);
        CROP_PRICES.put(Material.WHEAT_SEEDS, 1.0D);
        CROP_PRICES.put(Material.CARROT, 5.0D);
        CROP_PRICES.put(Material.POTATO, 5.0D);
        CROP_PRICES.put(Material.BEETROOT, 6.0D);
        CROP_PRICES.put(Material.BEETROOT_SEEDS, 1.0D);
        CROP_PRICES.put(Material.NETHER_WART, 15.0D);
        CROP_PRICES.put(Material.PUMPKIN, 12.0D);
        CROP_PRICES.put(Material.PUMPKIN_SEEDS, 1.0D);
        CROP_PRICES.put(Material.MELON, 8.0D);
        CROP_PRICES.put(Material.MELON_SLICE, 1.0D);
        CROP_PRICES.put(Material.MELON_SEEDS, 1.0D);
        CROP_PRICES.put(Material.SUGAR_CANE, 4.0D);
        CROP_PRICES.put(Material.COCOA_BEANS, 8.0D);
        CROP_PRICES.put(Material.CACTUS, 5.0D);
        CROP_PRICES.put(Material.SWEET_BERRIES, 7.0D);
        CROP_PRICES.put(Material.GLOW_BERRIES, 8.0D);
        CROP_PRICES.put(Material.RED_MUSHROOM, 8.0D);
        CROP_PRICES.put(Material.BROWN_MUSHROOM, 8.0D);
        CROP_PRICES.put(Material.KELP, 3.0D);
        CROP_PRICES.put(Material.DRIED_KELP, 5.0D);
        CROP_PRICES.put(Material.BAMBOO, 4.0D);
        CROP_PRICES.put(Material.TORCHFLOWER, 10.0D);
        CROP_PRICES.put(Material.TORCHFLOWER_SEEDS, 2.0D);
        CROP_PRICES.put(Material.PITCHER_POD, 15.0D);
    }

    /** 品目の日本語名（売却通知用） */
    private static final Map<Material, String> CROP_NAMES = new HashMap<>();

    static {
        CROP_NAMES.put(Material.WHEAT, "小麦");
        CROP_NAMES.put(Material.WHEAT_SEEDS, "小麦の種");
        CROP_NAMES.put(Material.CARROT, "ニンジン");
        CROP_NAMES.put(Material.POTATO, "ジャガイモ");
        CROP_NAMES.put(Material.BEETROOT, "ビートルート");
        CROP_NAMES.put(Material.BEETROOT_SEEDS, "ビートルートの種");
        CROP_NAMES.put(Material.NETHER_WART, "ネザーウォート");
        CROP_NAMES.put(Material.PUMPKIN, "カボチャ");
        CROP_NAMES.put(Material.PUMPKIN_SEEDS, "カボチャの種");
        CROP_NAMES.put(Material.MELON, "スイカ");
        CROP_NAMES.put(Material.MELON_SLICE, "スイカの薄切り");
        CROP_NAMES.put(Material.MELON_SEEDS, "スイカの種");
        CROP_NAMES.put(Material.SUGAR_CANE, "サトウキビ");
        CROP_NAMES.put(Material.COCOA_BEANS, "カカオ豆");
        CROP_NAMES.put(Material.CACTUS, "サボテン");
        CROP_NAMES.put(Material.SWEET_BERRIES, "スイートベリー");
        CROP_NAMES.put(Material.GLOW_BERRIES, "グロウベリー");
        CROP_NAMES.put(Material.RED_MUSHROOM, "赤色のキノコ");
        CROP_NAMES.put(Material.BROWN_MUSHROOM, "茶色のキノコ");
        CROP_NAMES.put(Material.KELP, "昆布");
        CROP_NAMES.put(Material.DRIED_KELP, "乾燥した昆布");
        CROP_NAMES.put(Material.BAMBOO, "竹");
        CROP_NAMES.put(Material.TORCHFLOWER, "トーチフラワー");
        CROP_NAMES.put(Material.TORCHFLOWER_SEEDS, "トーチフラワーの種");
        CROP_NAMES.put(Material.PITCHER_POD, "ウツボカズラのさや");
    }

    /*
     * ==========================================================
     * フィールド
     * ==========================================================
     */

    private final JavaPlugin plugin;

    private final EconomyService economy;

    private final JobManager jobManager;

    private final File file;

    /** キー = "ワールド名:x:y:z" */
    private final Map<String, ChestRecord> chests =
            new LinkedHashMap<>();

    public record ChestRecord(String world, int x, int y, int z, UUID owner) {

        public Location toLocation(org.bukkit.World bukkitWorld) {
            return new Location(bukkitWorld, x, y, z);
        }
    }

    /*
     * ==========================================================
     * コンストラクタ
     * ==========================================================
     */

    public FarmerChestManager(
            JavaPlugin plugin,
            EconomyService economy,
            JobManager jobManager
    ) {

        this.plugin = plugin;
        this.economy = economy;
        this.jobManager = jobManager;

        this.file = new File(
                plugin.getDataFolder(),
                "farmer-chests.yml"
        );

        load();
    }

    /*
     * ==========================================================
     * 専用アイテム
     * ==========================================================
     */

    /** 専用アイテム「ファーマーチェスト」を作る（/job farmerchest で配布）。 */
    public static ItemStack createChestItem() {

        ItemStack item = new ItemStack(Material.CHEST);

        ItemMeta meta = item.getItemMeta();

        if (meta != null) {

            meta.setDisplayName("§aファーマーチェスト");

            meta.setLore(List.of(
                    "§7設置すると自動で登録されます。",
                    "§7寝て朝を迎えると、中の作物が",
                    "§7自動で売れて入金されます。",
                    "§7開けるのは設置した本人だけです。"
            ));

            meta.getPersistentDataContainer().set(
                    CHEST_KEY,
                    PersistentDataType.BYTE,
                    (byte) 1
            );

            item.setItemMeta(meta);
        }

        return item;
    }

    /** そのアイテムが専用ファーマーチェストかどうか。 */
    public static boolean isFarmerChestItem(ItemStack item) {

        if (item == null
                || item.getType() != Material.CHEST
                || !item.hasItemMeta()) {

            return false;
        }

        return item.getItemMeta()
                .getPersistentDataContainer()
                .has(CHEST_KEY, PersistentDataType.BYTE);
    }

    /*
     * ==========================================================
     * 登録管理
     * ==========================================================
     */

    private static String keyOf(Location location) {

        return location.getWorld().getName()
                + ":" + location.getBlockX()
                + ":" + location.getBlockY()
                + ":" + location.getBlockZ();
    }

    public void register(Location location, UUID owner) {

        chests.put(
                keyOf(location),
                new ChestRecord(
                        location.getWorld().getName(),
                        location.getBlockX(),
                        location.getBlockY(),
                        location.getBlockZ(),
                        owner
                )
        );

        save();
    }

    public void unregister(Location location) {

        if (chests.remove(keyOf(location)) != null) {
            save();
        }
    }

    public boolean isRegistered(Location location) {

        return location != null
                && chests.containsKey(keyOf(location));
    }

    /** 登録されていれば設置者のUUID、なければ null。 */
    public UUID getOwner(Location location) {

        if (location == null) {
            return null;
        }

        ChestRecord record = chests.get(keyOf(location));

        return record == null ? null : record.owner();
    }

    /**
     * 指定プレイヤーが登録したチェストの座標一覧。
     * 実ブロックがチェストでなくなっている登録は掃除して除外する。
     */
    public List<Location> getChestsOf(UUID owner) {

        List<Location> result = new ArrayList<>();
        List<String> invalid = new ArrayList<>();

        for (Map.Entry<String, ChestRecord> entry : chests.entrySet()) {

            ChestRecord record = entry.getValue();

            if (!record.owner().equals(owner)) {
                continue;
            }

            org.bukkit.World world =
                    plugin.getServer().getWorld(record.world());

            if (world == null) {
                continue;
            }

            Location location = record.toLocation(world);
            Block block = location.getBlock();

            if (block.getType() != Material.CHEST) {
                // 壊されるなどして消えている登録は掃除
                invalid.add(entry.getKey());
                continue;
            }

            result.add(location);
        }

        if (!invalid.isEmpty()) {

            for (String key : invalid) {
                chests.remove(key);
            }

            save();
        }

        return result;
    }

    /*
     * ==========================================================
     * 売却処理（就寝で朝を迎えたとき）
     * ==========================================================
     */

    /**
     * そのプレイヤーの全ファーマーチェストを走査し、
     * 作物だけを売却して入金する。売る物がなければ無通知。
     *
     * 条件：職業が FARMER であること（レベル条件なし）。
     * ファーマーLv.40以上なら合計金額に ×1.25 を適用する。
     */
    public void sellAllFor(Player player) {

        UUID uuid = player.getUniqueId();

        if (jobManager.getJob(uuid) != JobType.FARMER) {
            return;
        }

        int farmerLevel =
                jobManager.getJobLevel(uuid, JobType.FARMER);

        double multiplier =
                farmerLevel >= PRICE_BONUS_LEVEL
                        ? PRICE_MULTIPLIER
                        : 1.0D;

        Map<Material, Integer> sold = new LinkedHashMap<>();

        // 入金上限を基本価格ベースに換算（倍率適用後の入金額で判定するため）
        double capBase = SALE_CAP / multiplier;
        double soldBase = 0D;
        boolean capReached = false;

        for (Location location : getChestsOf(uuid)) {

            Block block = location.getBlock();

            if (!(block.getState() instanceof Chest chest)) {
                continue;
            }

            // その半分だけのインベントリを見る（ダブルチェストでも二重売却しない）
            Inventory inventory = chest.getBlockInventory();
            ItemStack[] contents = inventory.getContents();

            for (int i = 0; i < contents.length; i++) {

                ItemStack stack = contents[i];

                if (stack == null
                        || stack.getType().isAir()) {

                    continue;
                }

                Double price = CROP_PRICES.get(stack.getType());

                if (price == null) {
                    // 価格表にない物（ツール等）は残す
                    continue;
                }

                if (hasCustomMeta(stack)) {
                    // 名前付き・特殊メタ付きの作物は誤売却防止のため残す
                    continue;
                }

                // 上限まで売る（入りきらない分はチェストに残す）
                double room = capBase - soldBase;
                int sellable = (int) Math.floor(room / price);

                if (sellable <= 0) {
                    capReached = true;
                    continue;
                }

                if (sellable >= stack.getAmount()) {

                    sold.merge(stack.getType(), stack.getAmount(), Integer::sum);
                    soldBase += price * stack.getAmount();
                    inventory.setItem(i, null);

                } else {

                    sold.merge(stack.getType(), sellable, Integer::sum);
                    soldBase += price * sellable;
                    stack.setAmount(stack.getAmount() - sellable);
                    inventory.setItem(i, stack);
                    capReached = true;
                }
            }
        }

        if (sold.isEmpty()) {
            return;
        }

        double subtotal = 0D;

        for (Map.Entry<Material, Integer> entry : sold.entrySet()) {
            subtotal += CROP_PRICES.get(entry.getKey()) * entry.getValue();
        }

        double total = subtotal * multiplier;

        if (total <= 0D
                || Double.isNaN(total)
                || Double.isInfinite(total)) {

            return;
        }

        economy.deposit(uuid, total);

        /*
         * 本人へ内訳と合計を通知
         */
        player.sendMessage("");
        player.sendMessage("§a========== ファーマーチェスト売却 ==========");

        for (Map.Entry<Material, Integer> entry : sold.entrySet()) {

            String name = CROP_NAMES.getOrDefault(
                    entry.getKey(),
                    entry.getKey().name()
            );

            double lineTotal =
                    CROP_PRICES.get(entry.getKey()) * entry.getValue();

            player.sendMessage(
                    "§e" + name
                            + " §7× §f" + entry.getValue()
                            + " §7= §f" + formatPrice(lineTotal) + "円"
            );
        }

        if (multiplier > 1.0D) {

            player.sendMessage(
                    "§6ファーマーLv40ボーナス ×1.25 が適用されました。"
            );
        }

        if (capReached) {

            player.sendMessage(
                    "§e売却上限（" + formatPrice(SALE_CAP)
                            + "円）に達したため、残りの作物はチェストに残りました。"
            );
        }

        player.sendMessage(
                "§a合計 §e" + formatPrice(total) + "円 §aを入金しました。"
        );

        player.sendMessage("");
    }

    /** 名前付き・エンチャント付き・PDC付きなど、素の作物でないか。 */
    private boolean hasCustomMeta(ItemStack stack) {

        if (!stack.hasItemMeta()) {
            return false;
        }

        ItemMeta meta = stack.getItemMeta();

        if (meta == null) {
            return false;
        }

        if (meta.hasDisplayName() || meta.hasEnchants()) {
            return true;
        }

        return !meta.getPersistentDataContainer().isEmpty();
    }

    private String formatPrice(double price) {

        if (price == Math.floor(price)) {
            return String.format("%,.0f", price);
        }

        return String.format("%,.2f", price);
    }

    /*
     * ==========================================================
     * 保存・読み込み（plugins/RPGEconomy/farmer-chests.yml）
     * ==========================================================
     */

    public synchronized void save() {

        FileConfiguration config = new YamlConfiguration();

        for (Map.Entry<String, ChestRecord> entry : chests.entrySet()) {

            ChestRecord record = entry.getValue();
            String path = "chests." + entry.getKey().replace(':', '_');

            // キーに ':' が使えないのでワールド名等は値として保持する
            config.set(path + ".world", record.world());
            config.set(path + ".x", record.x());
            config.set(path + ".y", record.y());
            config.set(path + ".z", record.z());
            config.set(path + ".owner", record.owner().toString());
        }

        File parent = file.getParentFile();

        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }

        try {

            config.save(file);

        } catch (IOException e) {

            plugin.getLogger().severe(
                    "farmer-chests.yml の保存に失敗しました。"
            );

            e.printStackTrace();
        }
    }

    public synchronized void load() {

        chests.clear();

        if (!file.exists()) {
            return;
        }

        FileConfiguration config =
                YamlConfiguration.loadConfiguration(file);

        ConfigurationSection section =
                config.getConfigurationSection("chests");

        if (section == null) {
            return;
        }

        for (String key : section.getKeys(false)) {

            try {

                String base = "chests." + key;

                String world = config.getString(base + ".world");
                String ownerString = config.getString(base + ".owner");

                if (world == null || ownerString == null) {
                    continue;
                }

                ChestRecord record = new ChestRecord(
                        world,
                        config.getInt(base + ".x"),
                        config.getInt(base + ".y"),
                        config.getInt(base + ".z"),
                        UUID.fromString(ownerString)
                );

                chests.put(
                        record.world() + ":" + record.x()
                                + ":" + record.y() + ":" + record.z(),
                        record
                );

            } catch (Exception e) {

                plugin.getLogger().warning(
                        "不正なファーマーチェストデータをスキップしました: " + key
                );
            }
        }

        plugin.getLogger().info(
                "ファーマーチェストを " + chests.size() + "件読み込みました。"
        );
    }
}
