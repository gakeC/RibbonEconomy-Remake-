package io.github.ilongake.ribboneconomy.feature.market;

import io.github.ilongake.ribboneconomy.core.EconomyService;
import io.github.ilongake.ribboneconomy.feature.jobs.JobManager;

import io.github.ilongake.ribboneconomy.feature.jobs.JobType;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Collections;
import java.util.Random;

public class TradeManager {

    /*
     * ==========================================================
     * 設定
     * ==========================================================
     */

    /**
     * マーケット（出品）が解放される全職業の合計レベル
     */
    private static final int MARKET_UNLOCK_TOTAL_LEVEL = 50;

    /**
     * ショップ購入品に付けられる出品禁止スタンプのPDCキー。
     * シュルカーボックスの中身にこれが付いたアイテムがあれば出品不可。
     */
    private static final org.bukkit.NamespacedKey SHOP_PURCHASED_KEY =
            new org.bukkit.NamespacedKey("ribboneconomy", "shop_purchased");

    /**
     * 最低価格
     */
    private static final double MIN_PRICE = 0.01D;

    /**
     * 最高価格
     */
    private static final double MAX_PRICE = 1_000_000_000D;

    /**
     * 1出品あたりの最大数量
     */
    private static final int MAX_AMOUNT = 64;

    /*
     * ==========================================================
     * フィールド
     * ==========================================================
     */

    private final JavaPlugin plugin;

    private final EconomyService economy;

    private final JobManager jobManager;

    private final File file;

    // ショップ購入品の目印キー
    private final NamespacedKey shopPurchasedKey;

    // 納品データ（週キー＋プレイヤーごとの納品数）
    private final File deliveryFile;
    private String deliveryWeek = "";
    private final Map<UUID, Map<Material, Integer>> deliveryCounts =
            new HashMap<>();

    private FileConfiguration config;

    private final Map<UUID, Trade> trades =
            new LinkedHashMap<>();

    /*
     * ==========================================================
     * コンストラクタ
     * ==========================================================
     */

    public TradeManager(
            JavaPlugin plugin,
            EconomyService economy,
            JobManager jobManager
    ) {

        this.plugin = plugin;
        this.economy = economy;
        this.jobManager = jobManager;
        this.shopPurchasedKey =
                new NamespacedKey(plugin, "shop_purchased");

        this.file = new File(
                plugin.getDataFolder(),
                "farmer-trades.yml"
        );

        this.deliveryFile = new File(
                plugin.getDataFolder(),
                "deliveries.yml"
        );

        loadTrades();
        loadDeliveries();
    }

    /*
     * ==========================================================
     * マーケット利用
     * ==========================================================
     */

    /**
     * 全職業（MINER・FARMER・HUNTER・LUMBERJACK）の
     * レベルの合計を取得する。
     */
    public int getTotalJobLevel(UUID uuid) {

        if (uuid == null) {
            return 0;
        }

        int total = 0;

        for (JobType type : JobType.values()) {

            if (type == JobType.NONE) {
                continue;
            }

            total += jobManager.getJobLevel(uuid, type);
        }

        return total;
    }

    /**
     * マーケット（出品）が解放されているか確認。
     *
     * 全職業の合計レベルが
     * MARKET_UNLOCK_TOTAL_LEVEL 以上で解放される。
     * 出品に使用する。
     */
    public boolean isUnlocked(UUID uuid) {

        if (uuid == null) {
            return false;
        }

        return getTotalJobLevel(uuid) >= MARKET_UNLOCK_TOTAL_LEVEL;
    }


    /**
     * ユーザー間売買へ出品できるか。
     *
     * 全職業の合計レベルが
     * MARKET_UNLOCK_TOTAL_LEVEL 以上なら解放。
     * 購入は全員可能なので、ここでは見ない。
     */
    public boolean canSell(UUID uuid) {

        return isUnlocked(uuid);
    }

    /*
     * ==========================================================
     * 所持金
     * ==========================================================
     */

    public double getBalance(UUID uuid) {

        if (uuid == null) {
            return 0D;
        }

        return economy.getBalance(uuid);
    }

    /**
     * ショップで買ったアイテムかどうか
     * （購入時に付いた目印で判定する）
     */
    public boolean isShopPurchased(
            ItemStack item
    ) {

        if (item == null) {
            return false;
        }

        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return false;
        }

        return meta.getPersistentDataContainer().has(
                shopPurchasedKey,
                PersistentDataType.BYTE
        );
    }

    /*
     * ==========================================================
     * 出品作成
     * ==========================================================
     */

    public synchronized Trade createTrade(
            UUID seller,
            ItemStack item,
            double price
    ) {

        if (seller == null) {
            return null;
        }

        Player player =
                plugin.getServer()
                        .getPlayer(seller);

        if (player == null) {
            return null;
        }

        /*
         * 出品は全職業の合計レベル50以上で解放
         */
        if (!canSell(seller)) {
            return null;
        }

        if (item == null
                || item.getType().isAir()) {

            return null;
        }

        /*
         * ショップで買ったアイテムは出品できない
         */
        if (isShopPurchased(item)) {
            return null;
        }

        /*
         * シュルカーボックスは中身ごと出品できるが、
         * 出品禁止アイテムが入っていれば出品不可
         */
        if (isShulkerBox(item.getType())
                && containsUnlistableItem(item)) {

            return null;
        }

        /*
         * 腐った肉は固定価格（64個 = 10,000円）に統一する
         */
        if (item.getType() == Material.ROTTEN_FLESH) {

            item = item.clone();
            item.setAmount(FLESH_UNIT_AMOUNT);
            price = FLESH_UNIT_PRICE;
        }

        int amount = item.getAmount();

        if (amount <= 0
                || amount > MAX_AMOUNT) {

            return null;
        }

        if (!isValidPrice(price)) {
            return null;
        }

        ItemStack tradeItem =
                item.clone();

        tradeItem.setAmount(amount);

        PlayerInventory inventory =
                player.getInventory();

        if (!hasEnoughItems(
                inventory,
                tradeItem
        )) {

            return null;
        }

        if (!removeItems(
                inventory,
                tradeItem
        )) {

            return null;
        }

        UUID id =
                UUID.randomUUID();

        Trade trade =
                new Trade(
                        id,
                        seller,
                        tradeItem,
                        price,
                        System.currentTimeMillis()
                );

        trades.put(
                id,
                trade
        );

        saveTrades();

        return trade;
    }

    /*
     * ==========================================================
     * 出品取得
     * ==========================================================
     */

    public synchronized Trade getTrade(UUID id) {

        if (id == null) {
            return null;
        }

        return trades.get(id);
    }

    public synchronized List<Trade> getTrades() {
        //Collection<Trade>
        return new ArrayList<>(
                trades.values()
        );
    }

    public synchronized List<Trade> getTrades(
            UUID seller
    ) {

        List<Trade> result =
                new ArrayList<>();

        if (seller == null) {
            return result;
        }

        for (Trade trade :
                trades.values()) {

            if (trade.getSeller()
                    .equals(seller)) {

                result.add(trade);
            }
        }

        return result;
    }

    /*
     * ==========================================================
     * 出品取消
     * ==========================================================
     */

    public synchronized boolean cancelTrade(
            UUID seller,
            UUID tradeId
    ) {

        if (seller == null
                || tradeId == null) {

            return false;
        }

        Trade trade =
                trades.get(tradeId);

        if (trade == null) {
            return false;
        }

        if (!trade.getSeller()
                .equals(seller)) {

            return false;
        }

        Player player =
                plugin.getServer()
                        .getPlayer(seller);

        if (player == null) {
            return false;
        }

        ItemStack item =
                trade.getItem();

        trades.remove(tradeId);

        saveTrades();

        HashMap<Integer, ItemStack> leftover =
                player.getInventory()
                        .addItem(item);

        if (!leftover.isEmpty()) {

            for (ItemStack remaining :
                    leftover.values()) {

                if (remaining == null
                        || remaining.getType().isAir()) {

                    continue;
                }

                player.getWorld()
                        .dropItemNaturally(
                                player.getLocation(),
                                remaining
                        );
            }
        }

        return true;
    }

    /*
     * ==========================================================
     * 購入
     * ==========================================================
     */

    /**
     * 出品を購入する。
     *
     * 購入は全職業・全レベルで可能。
     */
    public synchronized boolean purchase(
            UUID buyer,
            UUID tradeId
    ) {

        if (buyer == null
                || tradeId == null) {

            return false;
        }

        Trade trade =
                trades.get(tradeId);

        if (trade == null) {
            return false;
        }

        /*
         * 自分の商品は禁止
         */
        if (trade.getSeller()
                .equals(buyer)) {

            return false;
        }

        double price =
                trade.getPrice();

        if (!isValidPrice(price)) {
            return false;
        }

        Player player =
                plugin.getServer()
                        .getPlayer(buyer);

        if (player == null) {
            return false;
        }

        double balance =
                economy.getBalance(buyer);

        if (balance < price) {
            return false;
        }

        ItemStack item =
                trade.getItem();

        if (item == null
                || item.getType().isAir()) {

            return false;
        }

        int amount =
                item.getAmount();

        if (amount <= 0
                || amount > MAX_AMOUNT) {

            return false;
        }

        if (!canFitItem(
                player.getInventory(),
                item
        )) {

            return false;
        }

        /*
         * 購入者からお金を引く
         */
        boolean withdrawn =
                economy.withdraw(
                        buyer,
                        price
                );

        if (!withdrawn) {
            return false;
        }

        /*
         * 商品を渡す
         */
        HashMap<Integer, ItemStack> leftover =
                player.getInventory()
                        .addItem(
                                item.clone()
                        );

        /*
         * 安全処理
         */
        if (!leftover.isEmpty()) {

            economy.deposit(
                    buyer,
                    price
            );

            int remaining = 0;

            for (ItemStack stack :
                    leftover.values()) {

                if (stack != null) {

                    remaining +=
                            stack.getAmount();
                }
            }

            int inserted =
                    amount - remaining;

            if (inserted > 0) {

                ItemStack insertedItem =
                        item.clone();

                insertedItem.setAmount(
                        inserted
                );

                player.getInventory()
                        .removeItem(
                                insertedItem
                        );
            }

            return false;
        }

        /*
         * 出品者へ送金
         */
        economy.deposit(
                trade.getSeller(),
                price
        );

        /*
         * 出品削除
         */
        trades.remove(tradeId);

        saveTrades();

        return true;
    }

    /*
     * ==========================================================
     * シュルカーボックス
     * ==========================================================
     */

    /**
     * シュルカーボックス（無色＋各色）かどうか。
     */
    public static boolean isShulkerBox(Material material) {

        if (material == null) {
            return false;
        }

        return material.name().endsWith("SHULKER_BOX");
    }

    /**
     * シュルカーボックスの中身を取得する。
     * シュルカーボックスでなければ空リスト。
     */
    public static List<ItemStack> getShulkerContents(ItemStack item) {

        List<ItemStack> contents = new ArrayList<>();

        if (item == null
                || !isShulkerBox(item.getType())) {

            return contents;
        }

        if (!(item.getItemMeta()
                instanceof org.bukkit.inventory.meta.BlockStateMeta meta)) {

            return contents;
        }

        if (!(meta.getBlockState()
                instanceof org.bukkit.block.ShulkerBox shulkerBox)) {

            return contents;
        }

        for (ItemStack content :
                shulkerBox.getInventory().getContents()) {

            if (content == null
                    || content.getType().isAir()) {

                continue;
            }

            contents.add(content.clone());
        }

        return contents;
    }

    /**
     * 出品禁止アイテムかどうか。
     *
     * ショップ購入品スタンプ（shop_purchased）が
     * 付いているアイテムは出品できない。
     */
    public static boolean isUnlistableItem(ItemStack item) {

        if (item == null
                || item.getType().isAir()) {

            return false;
        }

        if (!item.hasItemMeta()) {
            return false;
        }

        return item.getItemMeta()
                .getPersistentDataContainer()
                .has(SHOP_PURCHASED_KEY);
    }

    /**
     * シュルカーボックス自体、または中身に
     * 出品禁止アイテムが含まれているか。
     */
    public static boolean containsUnlistableItem(ItemStack item) {

        if (isUnlistableItem(item)) {
            return true;
        }

        for (ItemStack content : getShulkerContents(item)) {

            if (isUnlistableItem(content)) {
                return true;
            }
        }

        return false;
    }

    /*
     * ==========================================================
     * 価格チェック
     * ==========================================================
     */

    private boolean isValidPrice(
            double price
    ) {

        if (Double.isNaN(price)) {
            return false;
        }

        if (Double.isInfinite(price)) {
            return false;
        }

        return price >= MIN_PRICE
                && price <= MAX_PRICE;
    }

    /*
     * ==========================================================
     * アイテム所持確認
     * ==========================================================
     */

    private boolean hasEnoughItems(
            PlayerInventory inventory,
            ItemStack target
    ) {

        if (inventory == null
                || target == null
                || target.getType().isAir()) {

            return false;
        }

        int required =
                target.getAmount();

        int found = 0;

        for (ItemStack current :
                inventory.getStorageContents()) {

            if (current == null
                    || current.getType().isAir()) {

                continue;
            }

            if (!current.isSimilar(target)) {
                continue;
            }

            found +=
                    current.getAmount();

            if (found >= required) {
                return true;
            }
        }

        return false;
    }

    /*
     * ==========================================================
     * アイテム削除
     * ==========================================================
     */

    private boolean removeItems(
            PlayerInventory inventory,
            ItemStack target
    ) {

        if (!hasEnoughItems(
                inventory,
                target
        )) {

            return false;
        }

        int remaining =
                target.getAmount();

        ItemStack[] contents =
                inventory.getStorageContents();

        for (int i = 0;
             i < contents.length
                     && remaining > 0;
             i++) {

            ItemStack current =
                    contents[i];

            if (current == null
                    || current.getType().isAir()) {

                continue;
            }

            if (!current.isSimilar(target)) {
                continue;
            }

            int remove =
                    Math.min(
                            current.getAmount(),
                            remaining
                    );

            current.setAmount(
                    current.getAmount()
                            - remove
            );

            if (current.getAmount() <= 0) {
                contents[i] = null;
            }

            remaining -= remove;
        }

        inventory.setStorageContents(
                contents
        );

        return remaining == 0;
    }

    /*
     * ==========================================================
     * インベントリ容量
     * ==========================================================
     */

    private boolean canFitItem(
            PlayerInventory inventory,
            ItemStack target
    ) {

        if (inventory == null
                || target == null
                || target.getType().isAir()) {

            return false;
        }

        int remaining =
                target.getAmount();

        int maxStack =
                target.getMaxStackSize();

        for (ItemStack current :
                inventory.getStorageContents()) {

            if (remaining <= 0) {
                return true;
            }

            if (current == null
                    || current.getType().isAir()) {

                remaining -= maxStack;

                continue;
            }

            if (!current.isSimilar(target)) {
                continue;
            }

            int space =
                    current.getMaxStackSize()
                            - current.getAmount();

            if (space > 0) {
                remaining -= space;
            }
        }

        return remaining <= 0;
    }

    /*
     * ==========================================================
     * 腐った肉の固定価格出品（プレイヤー間売買）
     * ==========================================================
     *
     * 腐った肉は64個 = 10,000円 の固定価格でしか出品できない。
     * 出品するとマーケットの商品一覧に並ぶ。
     */

    public static final int FLESH_UNIT_AMOUNT = 64;

    public static final double FLESH_UNIT_PRICE = 10000.0D;

    /*
     * ==========================================================
     * 納品システム（週替わり）
     * ==========================================================
     *
     * 毎週月曜に3品目の注文が切り替わる。
     * プレイヤーごとに週の上限まで納品でき、単価×個数が支払われる。
     * ショップ購入品や特殊アイテム（メタ付き）は納品できない。
     */

    public record DeliveryRequest(
            Material material,
            double price,
            int cap
    ) {
    }

    // 納品プール（ここから毎週3品目）
    private static final List<DeliveryRequest> DELIVERY_POOL = List.of(
            new DeliveryRequest(Material.WHEAT, 25, 640),
            new DeliveryRequest(Material.CARROT, 25, 640),
            new DeliveryRequest(Material.POTATO, 25, 640),
            new DeliveryRequest(Material.SUGAR_CANE, 15, 640),
            new DeliveryRequest(Material.EGG, 20, 320),
            new DeliveryRequest(Material.OAK_LOG, 20, 640),
            new DeliveryRequest(Material.SPRUCE_LOG, 20, 640),
            new DeliveryRequest(Material.PUMPKIN, 45, 320),
            new DeliveryRequest(Material.MELON, 60, 320),
            new DeliveryRequest(Material.COAL, 30, 320),
            new DeliveryRequest(Material.RAW_IRON, 80, 320),
            new DeliveryRequest(Material.RAW_GOLD, 120, 160),
            new DeliveryRequest(Material.DIAMOND, 500, 64),
            new DeliveryRequest(Material.EMERALD, 600, 64),
            new DeliveryRequest(Material.BONE, 35, 320),
            new DeliveryRequest(Material.STRING, 40, 320),
            new DeliveryRequest(Material.GUNPOWDER, 90, 160)
    );

    /**
     * 今週のキー（月曜の日付）
     */
    public String currentDeliveryWeek() {
        return LocalDate.now()
                .with(DayOfWeek.MONDAY)
                .toString();
    }

    /**
     * 今週の納品リスト（週が同じなら全員同じ3品目）
     */
    public List<DeliveryRequest> getWeeklyRequests() {

        List<DeliveryRequest> shuffled =
                new ArrayList<>(DELIVERY_POOL);

        Collections.shuffle(
                shuffled,
                new Random(currentDeliveryWeek().hashCode())
        );

        return shuffled.subList(0, 3);
    }

    /**
     * そのプレイヤーが今週納品した数
     */
    public int getDelivered(
            UUID uuid,
            Material material
    ) {

        refreshDeliveryWeek();

        return deliveryCounts
                .getOrDefault(uuid, Map.of())
                .getOrDefault(material, 0);
    }

    /**
     * 納品を実行する
     *
     * @return 納品できた個数（0なら不可）
     */
    public synchronized int deliver(
            Player player,
            DeliveryRequest request
    ) {

        refreshDeliveryWeek();

        UUID uuid = player.getUniqueId();

        int already =
                getDelivered(uuid, request.material());

        int remaining =
                request.cap() - already;

        if (remaining <= 0) {
            return 0;
        }

        // 所持数を数える（通常品のみ：メタ付きは対象外）
        PlayerInventory inventory =
                player.getInventory();

        int held = 0;

        for (ItemStack item : inventory.getContents()) {

            if (item != null
                    && item.getType() == request.material()
                    && !item.hasItemMeta()) {

                held += item.getAmount();
            }
        }

        int amount = Math.min(held, remaining);

        if (amount <= 0) {
            return 0;
        }

        inventory.removeItem(
                new ItemStack(request.material(), amount)
        );

        double paid = amount * request.price();

        economy.deposit(uuid, paid);

        deliveryCounts
                .computeIfAbsent(uuid, k -> new HashMap<>())
                .merge(request.material(), amount, Integer::sum);

        saveDeliveries();

        return amount;
    }

    /**
     * 週が変わっていたら納品データをリセット
     */
    private void refreshDeliveryWeek() {

        String week = currentDeliveryWeek();

        if (!week.equals(deliveryWeek)) {

            deliveryWeek = week;
            deliveryCounts.clear();
            saveDeliveries();
        }
    }

    public synchronized void saveDeliveries() {

        YamlConfiguration config =
                new YamlConfiguration();

        config.set("week", deliveryWeek);

        for (Map.Entry<UUID, Map<Material, Integer>> playerEntry
                : deliveryCounts.entrySet()) {

            for (Map.Entry<Material, Integer> entry
                    : playerEntry.getValue().entrySet()) {

                config.set(
                        "counts."
                                + playerEntry.getKey()
                                + "."
                                + entry.getKey().name(),
                        entry.getValue()
                );
            }
        }

        try {

            config.save(deliveryFile);

        } catch (IOException ignored) {
        }
    }

    public synchronized void loadDeliveries() {

        deliveryWeek = currentDeliveryWeek();
        deliveryCounts.clear();

        if (!deliveryFile.exists()) {
            return;
        }

        YamlConfiguration config =
                YamlConfiguration.loadConfiguration(deliveryFile);

        // 週が違うデータは捨てる
        if (!deliveryWeek.equals(config.getString("week"))) {
            return;
        }

        ConfigurationSection section =
                config.getConfigurationSection("counts");

        if (section == null) {
            return;
        }

        for (String uuidText : section.getKeys(false)) {

            UUID uuid;

            try {
                uuid = UUID.fromString(uuidText);
            } catch (IllegalArgumentException e) {
                continue;
            }

            ConfigurationSection playerSection =
                    section.getConfigurationSection(uuidText);

            if (playerSection == null) {
                continue;
            }

            Map<Material, Integer> map = new HashMap<>();

            for (String materialName : playerSection.getKeys(false)) {

                Material material =
                        Material.getMaterial(materialName);

                if (material != null) {
                    map.put(
                            material,
                            playerSection.getInt(materialName)
                    );
                }
            }

            deliveryCounts.put(uuid, map);
        }
    }

    /*
     * ==========================================================
     * 保存
     * ==========================================================
     */

    public synchronized void saveTrades() {

        config =
                new YamlConfiguration();

        for (Trade trade :
                trades.values()) {

            String path =
                    "trades."
                            + trade.getId()
                            .toString();

            config.set(
                    path + ".seller",
                    trade.getSeller()
                            .toString()
            );

            config.set(
                    path + ".item",
                    trade.getItem()
            );

            config.set(
                    path + ".price",
                    trade.getPrice()
            );

            config.set(
                    path + ".created-at",
                    trade.getCreatedAt()
            );
        }

        File parent =
                file.getParentFile();

        if (parent != null
                && !parent.exists()) {

            parent.mkdirs();
        }

        try {

            config.save(file);

        } catch (IOException e) {

            plugin.getLogger().severe(
                    "farmer-trades.yml の保存に失敗しました。"
            );

            e.printStackTrace();
        }
    }

    /*
     * ==========================================================
     * 読み込み
     * ==========================================================
     */

    public synchronized void loadTrades() {

        trades.clear();

        if (!file.exists()) {

            File parent =
                    file.getParentFile();

            if (parent != null) {
                parent.mkdirs();
            }

            try {

                file.createNewFile();

            } catch (IOException e) {

                plugin.getLogger().severe(
                        "farmer-trades.yml の作成に失敗しました。"
                );

                e.printStackTrace();

                return;
            }
        }

        config =
                YamlConfiguration
                        .loadConfiguration(file);

        ConfigurationSection section =
                config.getConfigurationSection(
                        "trades"
                );

        if (section == null) {
            return;
        }

        for (String idString :
                section.getKeys(false)) {

            try {

                UUID id =
                        UUID.fromString(idString);

                String base =
                        "trades."
                                + idString;

                String sellerString =
                        config.getString(
                                base + ".seller"
                        );

                if (sellerString == null) {
                    continue;
                }

                UUID seller =
                        UUID.fromString(
                                sellerString
                        );

                ItemStack item =
                        config.getItemStack(
                                base + ".item"
                        );

                if (item == null
                        || item.getType().isAir()) {

                    continue;
                }

                int amount =
                        item.getAmount();

                if (amount <= 0
                        || amount > MAX_AMOUNT) {

                    continue;
                }

                double price =
                        config.getDouble(
                                base + ".price",
                                0D
                        );

                if (!isValidPrice(price)) {
                    continue;
                }

                long createdAt =
                        config.getLong(
                                base + ".created-at",
                                0L
                        );

                Trade trade =
                        new Trade(
                                id,
                                seller,
                                item,
                                price,
                                createdAt
                        );

                trades.put(
                        id,
                        trade
                );

            } catch (Exception e) {

                plugin.getLogger().warning(
                        "不正なファーマー出品データを"
                                + "スキップしました: "
                                + idString
                );
            }
        }

        plugin.getLogger().info(
                "ファーマー出品を "
                        + trades.size()
                        + "件読み込みました。"
        );
    }

    /*
     * ==========================================================
     * 停止
     * ==========================================================
     */

    public void shutdown() {

        saveTrades();
    }

    /*
     * ==========================================================
     * Trade
     * ==========================================================
     */

    public static class Trade {

        private final UUID id;

        private final UUID seller;

        private final ItemStack item;

        private final double price;

        private final long createdAt;

        public Trade(
                UUID id,
                UUID seller,
                ItemStack item,
                double price,
                long createdAt
        ) {

            this.id = id;
            this.seller = seller;
            this.item = item.clone();
            this.price = price;
            this.createdAt = createdAt;
        }

        public UUID getId() {
            return id;
        }

        public UUID getSeller() {
            return seller;
        }

        public ItemStack getItem() {
            return item.clone();
        }

        public double getPrice() {
            return price;
        }

        public long getCreatedAt() {
            return createdAt;
        }
    }
}