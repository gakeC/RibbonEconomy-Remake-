package io.github.ilongake.ribboneconomy.feature.horserace;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 競馬GUI：レース一覧 → 出馬表（全馬一覧）→ 馬券購入（券種→馬/枠→金額）→ 購入。
 * クリック処理は {@link KeibaGUIListener} がこのクラスの {@link #handleAction} に委譲する。
 *
 * <p>券種はJRAの全8種。選択フローは券種の必要数・順序有無に合わせて
 * 「あと何頭選ぶか」を案内し、選択中の買い目とリセット（選び直し）を表示する。
 * 枠連だけは馬ではなく枠を選ぶ専用画面を使う。</p>
 *
 * <p>プレイヤー向け表示に勝率（想定勝率）は出さない。出すのはオッズのみ。
 * 勝率は {@link OddsCalculator} の内部計算と管理者用バランス検証だけが使う。</p>
 *
 * <p>レース中は観戦画面（WATCH）も提供する：行＝馬、列＝進行度（9段階）の
 * グリッドに各馬の現在位置を点（馬ごとの固有色の羊毛）で示し、5tickごとに自動更新する。
 * 色は位置ゲージと同じ {@link HorsePalette} の馬番順パレットに対応する。</p>
 */
public class KeibaGUI {

    public enum Screen {
        RACE_LIST, RACE_CARD, BET_TYPE, BET_HORSE, BET_HORSE2, BET_FRAME, BET_AMOUNT, MY_BETS, WATCH
    }

    public enum ActionKind {
        NONE, OPEN_RACE, OPEN_BET_TYPE, CHOOSE_TYPE, CHOOSE_HORSE, CHOOSE_FRAME,
        RESET_PICKS, CHOOSE_AMOUNT, BACK_TO_LIST, BACK_TO_CARD, OPEN_MY_BETS, SHOW_RESULTS,
        OPEN_WATCH, WATCH_PREV, WATCH_NEXT
    }

    /** スロットごとのクリックアクション。 */
    public static final class Action {
        public final ActionKind kind;
        public final BetType betType;
        /** CHOOSE_HORSE では馬番、CHOOSE_FRAME では枠番。 */
        public final int horseNumber;
        public final long amount;
        /** OPEN_RACE 用の対象レースID（それ以外は null）。 */
        public final String targetRaceId;

        public Action(ActionKind kind, BetType betType, int horseNumber, long amount) {
            this(kind, betType, horseNumber, amount, null);
        }

        public Action(ActionKind kind, BetType betType, int horseNumber, long amount, String targetRaceId) {
            this.kind = kind;
            this.betType = betType;
            this.horseNumber = horseNumber;
            this.amount = amount;
            this.targetRaceId = targetRaceId;
        }

        public static Action none() {
            return new Action(ActionKind.NONE, null, -1, 0);
        }
    }

    /** GUIの状態を持つ InventoryHolder。 */
    public static final class Holder implements InventoryHolder {
        public final Screen screen;
        public final String raceId;
        public final BetType betType;
        /** 互換用：選択済みの先頭（なければ -1）。 */
        public final int firstHorse;
        /** 選択済みの値（馬番。枠連の画面では枠番）。 */
        public final List<Integer> picks;
        /** 観戦画面のページ（0始まり）。それ以外の画面では未使用。 */
        public int page;
        public final Map<Integer, Action> actions = new HashMap<>();
        private Inventory inventory;

        public Holder(Screen screen, String raceId, BetType betType, int firstHorse) {
            this.screen = screen;
            this.raceId = raceId;
            this.betType = betType;
            this.firstHorse = firstHorse;
            this.picks = new ArrayList<>();
            if (firstHorse > 0) {
                this.picks.add(firstHorse);
            }
        }

        public Holder(Screen screen, String raceId, BetType betType, List<Integer> picks) {
            this.screen = screen;
            this.raceId = raceId;
            this.betType = betType;
            this.picks = new ArrayList<>(picks);
            this.firstHorse = picks.isEmpty() ? -1 : picks.get(0);
        }

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final long[] AMOUNTS = {100, 500, 1000, 3000, 5000, 10000, 50000, 100000};
    private static final String[] BAND_NAMES = {"短距離", "マイル", "中距離", "長距離"};
    private static final String[] SOFTNESS_NAMES = {"良", "稍重", "重", "不良"};
    /** 枠色に対応する素材（index = 枠番 − 1）。緑はライムで代用。枠連の枠選択画面で使う。 */
    private static final Material[] FRAME_MATERIALS = {
            Material.WHITE_WOOL, Material.BLACK_WOOL, Material.RED_WOOL, Material.BLUE_WOOL,
            Material.YELLOW_WOOL, Material.LIME_WOOL, Material.ORANGE_WOOL, Material.PINK_WOOL
    };

    /**
     * 馬ごとの固有色に対応する素材（index = 馬番 − 1）。
     * 位置ゲージの文字色パレット {@link HorsePalette} と同じ並び順・同じ色対応にしてあり、
     * 観戦画面の点とゲージの点が同じ馬＝同じ色になる。
     */
    private static final Material[] HORSE_MATERIALS = {
            Material.WHITE_WOOL, Material.YELLOW_WOOL, Material.LIGHT_BLUE_WOOL, Material.LIME_WOOL,
            Material.PINK_WOOL, Material.RED_WOOL, Material.ORANGE_WOOL, Material.BLUE_WOOL,
            Material.CYAN_WOOL, Material.MAGENTA_WOOL, Material.GREEN_WOOL, Material.BROWN_WOOL,
            Material.LIGHT_GRAY_WOOL, Material.PURPLE_WOOL, Material.GRAY_WOOL, Material.BLACK_WOOL
    };

    /** 観戦画面で1ページに表示する頭数（1頭＝1行）。 */
    private static final int WATCH_PER_PAGE = 5;
    /** 観戦画面の自動更新間隔（tick）。 */
    private static final long WATCH_UPDATE_TICKS = 5L;

    private final JavaPlugin plugin;
    private final RaceManager raceManager;
    private final BettingManager bettingManager;
    /** 観戦中のプレイヤーと、その観戦画面のホルダー。 */
    private final Map<UUID, Holder> watchers = new HashMap<>();
    private BukkitTask watchTask;

    public KeibaGUI(JavaPlugin plugin, RaceManager raceManager) {
        this.plugin = plugin;
        this.raceManager = raceManager;
        this.bettingManager = raceManager.getBettingManager();
    }

    // ============================================================
    // 画面構築
    // ============================================================

    public void openRaceList(Player player) {
        Holder holder = new Holder(Screen.RACE_LIST, null, null, -1);
        Inventory inv = Bukkit.createInventory(holder, 54, "§6競馬 - レース一覧");
        holder.setInventory(inv);

        int slot = 0;
        for (Race race : raceManager.getRaces()) {
            if (slot >= 45) {
                break;
            }
            if (race.getState() == Race.State.CANCELLED) {
                continue;
            }
            ItemStack item = new ItemStack(Material.SADDLE);
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName("§e" + race.getName());
            List<String> lore = new ArrayList<>();
            lore.add("§7" + race.getGrade().getDisplayName() + " / " + race.getDistance() + "m / 馬場: "
                    + Race.goingName(race.getGoingSoftness()));
            lore.add("§7出走: " + race.getEntries().size() + "頭");
            lore.add(switch (race.getState()) {
                case ENTRY -> "§7状態: 出走登録済み（販売前）";
                case BETTING -> "§a状態: 馬券販売中";
                case RUNNING -> "§c状態: レース中";
                case FINISHED -> "§7状態: 結果確定";
                case CANCELLED -> "§7状態: 中止";
            });
            if (race.getState() == Race.State.FINISHED) {
                lore.addAll(resultLore(race, 3));
            }
            lore.add("§eクリックで出馬表を見る");
            meta.setLore(lore);
            item.setItemMeta(meta);
            inv.setItem(slot, item);
            holder.actions.put(slot, new Action(ActionKind.OPEN_RACE, null, -1, 0, race.getId()));
            slot++;
        }
        if (slot == 0) {
            inv.setItem(22, simpleItem(Material.BARRIER, "§7開催中のレースはありません", null));
        }
        inv.setItem(49, simpleItem(Material.BOOK, "§a自分の馬券を確認", null));
        holder.actions.put(49, new Action(ActionKind.OPEN_MY_BETS, null, -1, 0));
        player.openInventory(inv);
    }

    public void openRaceCard(Player player, Race race) {
        Holder holder = new Holder(Screen.RACE_CARD, race.getId(), null, -1);
        Inventory inv = Bukkit.createInventory(holder, 54,
                "§6出馬表 - " + race.getName());
        holder.setInventory(inv);

        // 出走馬全頭を1画面に一覧表示する（各馬の lore に能力・脚質・適性・戦績・オッズ）
        List<RaceHorse> entries = race.getEntries();
        for (int i = 0; i < entries.size() && i < 36; i++) {
            inv.setItem(i, horseItem(race, entries.get(i), i + 1, true));
        }

        // レース情報
        List<String> info = new ArrayList<>();
        info.add("§7" + race.getGrade().getDisplayName() + " / " + race.getDistance() + "m / 馬場: "
                + Race.goingName(race.getGoingSoftness()));
        info.add("§7オッズは能力から算出した固定オッズです");
        info.add("§7（購入した時点で確定します）");
        inv.setItem(45, simpleItem(Material.PAPER, "§fレース情報", info));

        if (race.getState() == Race.State.BETTING) {
            inv.setItem(49, simpleItem(Material.EMERALD, "§a馬券を買う", null));
            holder.actions.put(49, new Action(ActionKind.OPEN_BET_TYPE, null, -1, 0));
        }
        if (race.getState() == Race.State.RUNNING) {
            inv.setItem(49, simpleItem(Material.COMPASS, "§bレースを観戦する",
                    List.of("§7全馬の現在位置を点で表示します", "§7（自動更新）")));
            holder.actions.put(49, new Action(ActionKind.OPEN_WATCH, null, -1, 0));
        }
        if (race.getState() == Race.State.FINISHED) {
            inv.setItem(49, simpleItem(Material.WRITTEN_BOOK, "§a結果を見る", null));
            holder.actions.put(49, new Action(ActionKind.SHOW_RESULTS, null, -1, 0));
        }
        inv.setItem(53, simpleItem(Material.ARROW, "§7レース一覧に戻る", null));
        holder.actions.put(53, new Action(ActionKind.BACK_TO_LIST, null, -1, 0));
        player.openInventory(inv);
    }

    public void openBetType(Player player, Race race) {
        Holder holder = new Holder(Screen.BET_TYPE, race.getId(), null, -1);
        Inventory inv = Bukkit.createInventory(holder, 45, "§6券種を選ぶ - " + race.getName());
        holder.setInventory(inv);

        inv.setItem(10, simpleItem(Material.GOLD_INGOT, "§e単勝",
                List.of("§71着の馬を当てる", "§7一番シンプルな馬券")));
        holder.actions.put(10, new Action(ActionKind.CHOOSE_TYPE, BetType.WIN, -1, 0));
        inv.setItem(12, simpleItem(Material.IRON_INGOT, "§e複勝",
                List.of("§73着以内に入る馬を当てる", "§7当たりやすい分、オッズは低め")));
        holder.actions.put(12, new Action(ActionKind.CHOOSE_TYPE, BetType.PLACE, -1, 0));
        inv.setItem(14, simpleItem(Material.WHITE_WOOL, "§e枠連",
                List.of("§71・2着の「枠」の組合せを順不同で当てる", "§7同じ枠同士（同枠）も選べる")));
        holder.actions.put(14, new Action(ActionKind.CHOOSE_TYPE, BetType.WAKUREN, -1, 0));
        inv.setItem(16, simpleItem(Material.DIAMOND, "§e馬連",
                List.of("§71・2着の2頭を順不同で当てる", "§7難しい分、オッズは高め")));
        holder.actions.put(16, new Action(ActionKind.CHOOSE_TYPE, BetType.QUINELLA, -1, 0));
        inv.setItem(28, simpleItem(Material.EMERALD, "§eワイド",
                List.of("§7選んだ2頭が両方とも3着以内で的中", "§7馬連より当たりやすい分、オッズは低め")));
        holder.actions.put(28, new Action(ActionKind.CHOOSE_TYPE, BetType.WIDE, -1, 0));
        inv.setItem(30, simpleItem(Material.NETHERITE_INGOT, "§e馬単",
                List.of("§71着・2着を順番どおり当てる", "§7馬連より難しい分、オッズは高め")));
        holder.actions.put(30, new Action(ActionKind.CHOOSE_TYPE, BetType.EXACTA, -1, 0));
        inv.setItem(32, simpleItem(Material.AMETHYST_SHARD, "§e三連複",
                List.of("§71〜3着の3頭を順不同で当てる", "§7高配当が狙える馬券")));
        holder.actions.put(32, new Action(ActionKind.CHOOSE_TYPE, BetType.TRIO, -1, 0));
        inv.setItem(34, simpleItem(Material.NETHER_STAR, "§e三連単",
                List.of("§71・2・3着を順番どおり当てる", "§7一番難しい分、オッズは最高クラス")));
        holder.actions.put(34, new Action(ActionKind.CHOOSE_TYPE, BetType.TRIFECTA, -1, 0));
        inv.setItem(44, simpleItem(Material.ARROW, "§7出馬表に戻る", null));
        holder.actions.put(44, new Action(ActionKind.BACK_TO_CARD, null, -1, 0));
        player.openInventory(inv);
    }

    /**
     * 馬を選ぶ画面（枠連以外の全券種）。
     * picks に選択済みの馬番が入り、券種の必要数に達するまで繰り返し開かれる。
     */
    public void openBetPick(Player player, Race race, BetType type, List<Integer> picks) {
        Holder holder = new Holder(Screen.BET_HORSE, race.getId(), type, picks);
        Inventory inv = Bukkit.createInventory(holder, 54,
                "§6馬を選ぶ - " + type.getDisplayName() + pickProgressLabel(type, picks.size()));
        holder.setInventory(inv);

        List<RaceHorse> entries = race.getEntries();
        for (int i = 0; i < entries.size() && i < 36; i++) {
            int number = i + 1;
            if (picks.contains(number)) {
                inv.setItem(i, simpleItem(Material.BARRIER, "§7" + number + "番（選択済み）", null));
                continue;
            }
            ItemStack item = horseItem(race, entries.get(i), number, false);
            ItemMeta meta = item.getItemMeta();
            List<String> lore = meta.getLore() == null ? new ArrayList<>() : new ArrayList<>(meta.getLore());
            List<Integer> candidate = new ArrayList<>(picks);
            candidate.add(number);
            if (candidate.size() >= type.getPickCount()) {
                // この馬で買い目が完成する場合は組合せオッズを表示
                double odds = bettingManager.currentOdds(race, type, candidate);
                lore.add("§a" + type.getDisplayName() + " "
                        + Bet.formatSelection(type, candidate) + " : " + formatOdds(odds) + "倍");
            } else if (type == BetType.WIN || type == BetType.PLACE) {
                lore.add("§a" + type.getDisplayName() + "オッズ: "
                        + formatOdds(bettingManager.currentOdds(race, type, candidate)) + "倍");
            } else {
                lore.add("§7参考 単勝: " + formatOdds(bettingManager.winOdds(race, number)) + "倍");
            }
            lore.add("§eクリックで選択");
            meta.setLore(lore);
            item.setItemMeta(meta);
            inv.setItem(i, item);
            holder.actions.put(i, new Action(ActionKind.CHOOSE_HORSE, type, number, 0));
        }
        addPickControls(inv, holder, type, picks);
        player.openInventory(inv);
    }

    /** 枠連専用：枠を選ぶ画面。同枠（同じ枠を2回）も選択できる。 */
    public void openBetFrame(Player player, Race race, List<Integer> picks) {
        BetType type = BetType.WAKUREN;
        Holder holder = new Holder(Screen.BET_FRAME, race.getId(), type, picks);
        Inventory inv = Bukkit.createInventory(holder, 27,
                "§6枠を選ぶ - 枠連（" + (picks.size() + 1) + "つ目）");
        holder.setInventory(inv);

        int fieldSize = race.getEntries().size();
        int frameCount = FrameAssignment.frameCount(fieldSize);
        for (int frame = 1; frame <= frameCount; frame++) {
            int slot = 8 + frame;
            List<String> lore = new ArrayList<>();
            for (int number : FrameAssignment.horsesInFrame(frame, fieldSize)) {
                RaceHorse horse = race.getHorseByNumber(number);
                lore.add("§7" + number + "番 " + (horse == null ? "" : horse.getName()));
            }
            if (picks.contains(frame)) {
                lore.add("§a選択済み（もう一度選ぶと同枠の買い目になります）");
            } else if (picks.size() == 1) {
                double odds = bettingManager.wakurenOdds(race, picks.get(0), frame);
                lore.add("§a枠連 " + Math.min(picks.get(0), frame) + "-" + Math.max(picks.get(0), frame)
                        + " : " + formatOdds(odds) + "倍");
            }
            lore.add("§eクリックで選択");
            ItemStack item = simpleItem(FRAME_MATERIALS[frame - 1],
                    FrameAssignment.colorCode(frame) + frame + "枠（" + FrameAssignment.colorName(frame) + "）",
                    lore);
            inv.setItem(slot, item);
            holder.actions.put(slot, new Action(ActionKind.CHOOSE_FRAME, type, frame, 0));
        }

        if (!picks.isEmpty()) {
            inv.setItem(4, simpleItem(Material.PAPER, "§f選択中",
                    List.of("§7枠連 " + Bet.formatSelection(type, picks) + " …あと"
                            + (type.getPickCount() - picks.size()) + "つ")));
            inv.setItem(22, simpleItem(Material.REDSTONE, "§c選び直す", null));
            holder.actions.put(22, new Action(ActionKind.RESET_PICKS, type, -1, 0));
        }
        inv.setItem(26, simpleItem(Material.ARROW, "§7出馬表に戻る", null));
        holder.actions.put(26, new Action(ActionKind.BACK_TO_CARD, null, -1, 0));
        player.openInventory(inv);
    }

    /** 選択中表示とリセット・戻るボタンを配置する（馬選択画面用）。 */
    private void addPickControls(Inventory inv, Holder holder, BetType type, List<Integer> picks) {
        if (!picks.isEmpty()) {
            List<String> info = new ArrayList<>();
            info.add("§7" + type.getDisplayName() + " "
                    + Bet.formatSelection(type, picks)
                    + " …あと" + (type.getPickCount() - picks.size()) + "頭");
            inv.setItem(45, simpleItem(Material.PAPER, "§f選択中", info));
            inv.setItem(47, simpleItem(Material.REDSTONE, "§c選び直す", null));
            holder.actions.put(47, new Action(ActionKind.RESET_PICKS, type, -1, 0));
        }
        inv.setItem(53, simpleItem(Material.ARROW, "§7出馬表に戻る", null));
        holder.actions.put(53, new Action(ActionKind.BACK_TO_CARD, null, -1, 0));
    }

    /** 互換用：旧シグネチャの馬選択画面。 */
    public void openBetHorse(Player player, Race race, BetType type, int firstHorse, boolean secondPick) {
        List<Integer> picks = new ArrayList<>();
        if (secondPick && firstHorse > 0) {
            picks.add(firstHorse);
        }
        openBetPick(player, race, type, picks);
    }

    public void openBetAmount(Player player, Race race, BetType type, List<Integer> picks) {
        Holder holder = new Holder(Screen.BET_AMOUNT, race.getId(), type, picks);
        Inventory inv = Bukkit.createInventory(holder, 27, "§6金額を選ぶ");
        holder.setInventory(inv);

        double odds = bettingManager.currentOdds(race, type, picks);
        List<String> header = new ArrayList<>();
        header.add("§7" + type.getDisplayName() + " "
                + Bet.formatSelection(type, picks) + type.getUnitLabel());
        header.add("§7オッズ: §e" + formatOdds(odds) + "倍 §7（購入時点で確定）");
        inv.setItem(4, simpleItem(Material.PAPER, "§f買い目", header));

        int[] slots = {10, 11, 12, 13, 14, 15, 16, 21};
        for (int i = 0; i < AMOUNTS.length; i++) {
            long amount = AMOUNTS[i];
            long payout = (long) Math.floor(amount * odds);
            ItemStack item = simpleItem(Material.GOLD_NUGGET, "§e" + amount + " 円",
                    List.of("§7的中すると §e" + payout + " 円 §7払戻"));
            inv.setItem(slots[i], item);
            holder.actions.put(slots[i], new Action(ActionKind.CHOOSE_AMOUNT, type, -1, amount));
        }
        inv.setItem(26, simpleItem(Material.ARROW, "§7出馬表に戻る", null));
        holder.actions.put(26, new Action(ActionKind.BACK_TO_CARD, null, -1, 0));
        player.openInventory(inv);
    }

    /** 互換用：旧シグネチャの金額画面。 */
    public void openBetAmount(Player player, Race race, BetType type, int horse1, int horse2) {
        List<Integer> picks = new ArrayList<>();
        picks.add(horse1);
        if (type.getPickCount() >= 2 && horse2 > 0) {
            picks.add(horse2);
        }
        openBetAmount(player, race, type, picks);
    }

    public void openMyBets(Player player) {
        Holder holder = new Holder(Screen.MY_BETS, null, null, -1);
        Inventory inv = Bukkit.createInventory(holder, 54, "§6自分の馬券");
        holder.setInventory(inv);

        List<Bet> myBets = bettingManager.getBetsByPlayer(player.getUniqueId());
        int slot = 0;
        for (int i = myBets.size() - 1; i >= 0 && slot < 45; i--) {
            Bet bet = myBets.get(i);
            Race race = raceManager.getRace(bet.getRaceId());
            String raceName = race == null ? "(削除済み)" : race.getName();
            List<String> lore = new ArrayList<>();
            lore.add("§7レース: " + raceName);
            lore.add("§7賭け金: " + bet.getAmount() + " 円 / オッズ " + formatOdds(bet.getLockedOdds()) + "倍");
            if (bet.isRefunded()) {
                lore.add("§7結果: レース中止のため返金済み");
            } else if (bet.isSettled()) {
                if (bet.getPayout() > 0) {
                    lore.add("§a結果: 的中！ +" + bet.getPayout() + " 円");
                } else {
                    lore.add("§7結果: ハズレ");
                }
            } else {
                lore.add("§e結果: 未確定");
            }
            inv.setItem(slot, simpleItem(Material.PAPER,
                    "§f" + bet.getType().getDisplayName() + " " + bet.getSelectionLabel()
                            + bet.getType().getUnitLabel(), lore));
            slot++;
        }
        if (slot == 0) {
            inv.setItem(22, simpleItem(Material.BARRIER, "§7まだ馬券を買っていません", null));
        }
        inv.setItem(53, simpleItem(Material.ARROW, "§7レース一覧に戻る", null));
        holder.actions.put(53, new Action(ActionKind.BACK_TO_LIST, null, -1, 0));
        player.openInventory(inv);
    }

    // ============================================================
    // 観戦画面（WATCH）
    // ============================================================

    /**
     * 観戦画面を開く。行＝馬、列＝進行度（9段階）のグリッドで、
     * 各馬の現在位置を馬ごとの固有色の点（羊毛）で示す。5tickごとに自動更新される。
     * 色は位置ゲージと同じ馬番順パレット（{@link HorsePalette}）に対応する。
     * 16頭立ては1ページ5頭でページ切替する。
     */
    public void openWatch(Player player, Race race, int page) {
        Holder holder = new Holder(Screen.WATCH, race.getId(), null, -1);
        holder.page = page;
        Inventory inv = Bukkit.createInventory(holder, 54, "§6観戦 - " + race.getName());
        holder.setInventory(inv);
        renderWatch(holder, race);
        watchers.put(player.getUniqueId(), holder);
        ensureWatchTask();
        player.openInventory(inv);
    }

    /** 観戦画面の中身を現在の進行率で描き直す（自動更新からも呼ばれる）。 */
    private void renderWatch(Holder holder, Race race) {
        Inventory inv = holder.getInventory();
        inv.clear();
        holder.actions.clear();

        List<RaceHorse> entries = race.getEntries();
        int n = entries.size();
        int pageCount = Math.max(1, (n + WATCH_PER_PAGE - 1) / WATCH_PER_PAGE);
        int page = Math.max(0, Math.min(holder.page, pageCount - 1));
        holder.page = page;

        // 進行率（0.0〜1.0。ゴール後の駆け抜け中は1.0を超えることがある）
        double[] fractions = raceManager.getRaceProgress(race.getId());
        boolean finished = race.getState() == Race.State.FINISHED;
        Map<Integer, Integer> finalPositions = new HashMap<>();
        if (finished) {
            for (RaceSimulation.Result r : race.getResults()) {
                finalPositions.put(r.horseIndex, r.position);
            }
        }
        if (fractions == null) {
            fractions = new double[n];
            if (finished) {
                java.util.Arrays.fill(fractions, 1.0);
            }
        }

        // 暫定順位（進行率の降順。同率は同順位）
        int[] ranks = new int[n];
        for (int i = 0; i < n; i++) {
            int rank = 1;
            for (int j = 0; j < n; j++) {
                if (fractions[j] > fractions[i]) {
                    rank++;
                }
            }
            ranks[i] = rank;
        }

        int first = page * WATCH_PER_PAGE;
        int last = Math.min(n, first + WATCH_PER_PAGE);
        for (int row = 0; row < WATCH_PER_PAGE && first + row < last; row++) {
            int idx = first + row;
            int number = idx + 1;
            RaceHorse horse = entries.get(idx);
            double fraction = Math.max(0.0, Math.min(1.0, fractions[idx]));
            int col = Math.min(8, (int) (fraction * 9));
            // コース（左端＝スタート、右端＝ゴール）
            for (int c = 0; c < 9; c++) {
                inv.setItem(row * 9 + c, simpleItem(Material.GRAY_STAINED_GLASS_PANE, "§8―", null));
            }
            List<String> lore = new ArrayList<>();
            lore.add("§7脚質: " + horse.getStyle().getDisplayName());
            lore.add("§7色: " + HorsePalette.colorCode(number)
                    + HorsePalette.colorName(number) + " §7/ 毛色: " + horse.getAppearance().getDisplayName());
            if (finished && finalPositions.containsKey(idx)) {
                lore.add("§e結果: " + finalPositions.get(idx) + "着");
            } else if (fraction >= 1.0) {
                lore.add("§aゴール通過（" + ranks[idx] + "番手で通過）");
                lore.add("§7位置: ゴール");
            } else {
                lore.add("§7現在 " + ranks[idx] + "番手");
                lore.add("§7位置: 約" + Math.round(fraction * race.getDistance())
                        + "m地点（残り約" + Math.round((1.0 - fraction) * race.getDistance()) + "m）");
            }
            ItemStack dot = simpleItem(HORSE_MATERIALS[HorsePalette.indexOf(number)],
                    "§e" + number + "番 §f" + horse.getName(), lore);
            inv.setItem(row * 9 + col, dot);
        }

        // 下段：ページ切替と状態表示
        if (page > 0) {
            inv.setItem(45, simpleItem(Material.ARROW, "§7前の" + WATCH_PER_PAGE + "頭", null));
            holder.actions.put(45, new Action(ActionKind.WATCH_PREV, null, -1, 0));
        }
        List<String> status = new ArrayList<>();
        status.add("§7左端がスタート、右端がゴールです");
        status.add("§7点の位置が各馬の現在地です");
        status.add(finished ? "§eレースは終了しました" : "§a自動更新中");
        inv.setItem(49, simpleItem(Material.PAPER,
                "§f" + race.getName() + "（" + (page + 1) + "/" + pageCount + "ページ）", status));
        inv.setItem(47, simpleItem(Material.HORSE_SPAWN_EGG, "§7出馬表に戻る", null));
        holder.actions.put(47, new Action(ActionKind.BACK_TO_CARD, null, -1, 0));
        if (page < pageCount - 1) {
            inv.setItem(53, simpleItem(Material.ARROW, "§7次の" + WATCH_PER_PAGE + "頭", null));
            holder.actions.put(53, new Action(ActionKind.WATCH_NEXT, null, -1, 0));
        }
    }

    /** 観戦中のプレイヤーが1人でもいれば自動更新タスクを回す。 */
    private void ensureWatchTask() {
        if (watchTask != null) {
            return;
        }
        watchTask = Bukkit.getScheduler().runTaskTimer(
                plugin, this::tickWatchers, WATCH_UPDATE_TICKS, WATCH_UPDATE_TICKS);
    }

    /** 観戦画面の自動更新。閉じた・ログアウトしたプレイヤーは対象から外す。 */
    private void tickWatchers() {
        Iterator<Map.Entry<UUID, Holder>> it = watchers.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Holder> entry = it.next();
            Player player = Bukkit.getPlayer(entry.getKey());
            Holder holder = entry.getValue();
            if (player == null || !player.isOnline()
                    || player.getOpenInventory().getTopInventory().getHolder() != holder) {
                it.remove();
                continue;
            }
            Race race = raceManager.getRace(holder.raceId);
            if (race == null) {
                it.remove();
                continue;
            }
            renderWatch(holder, race);
            if (race.getState() != Race.State.RUNNING) {
                // 終了後の最終状態を1回描いてから更新を止める
                it.remove();
            }
        }
        if (watchers.isEmpty() && watchTask != null) {
            watchTask.cancel();
            watchTask = null;
        }
    }

    // ============================================================
    // アクション処理
    // ============================================================

    public void handleAction(Player player, Holder holder, Action action) {
        if (action == null) {
            return;
        }
        Race race = holder.raceId == null ? null : raceManager.getRace(holder.raceId);
        switch (action.kind) {
            case OPEN_RACE -> {
                Race target = action.targetRaceId == null ? null : raceManager.getRace(action.targetRaceId);
                if (target != null) {
                    openRaceCard(player, target);
                }
            }
            case OPEN_MY_BETS -> openMyBets(player);
            case BACK_TO_LIST -> openRaceList(player);
            case BACK_TO_CARD -> {
                if (race != null) {
                    openRaceCard(player, race);
                }
            }
            case OPEN_BET_TYPE -> {
                if (race != null) {
                    openBetType(player, race);
                }
            }
            case CHOOSE_TYPE -> {
                if (race != null && action.betType != null) {
                    if (action.betType.isFrameBased()) {
                        openBetFrame(player, race, List.of());
                    } else {
                        openBetPick(player, race, action.betType, List.of());
                    }
                }
            }
            case CHOOSE_HORSE -> {
                if (race == null || holder.betType == null) {
                    return;
                }
                List<Integer> picks = new ArrayList<>(holder.picks);
                if (!picks.contains(action.horseNumber)) {
                    picks.add(action.horseNumber);
                }
                if (picks.size() >= holder.betType.getPickCount()) {
                    openBetAmount(player, race, holder.betType, picks);
                } else {
                    openBetPick(player, race, holder.betType, picks);
                }
            }
            case CHOOSE_FRAME -> {
                if (race == null || holder.betType == null) {
                    return;
                }
                // 枠連は同枠（同じ枠を2回）も選べるため、重複チェックをしない
                List<Integer> picks = new ArrayList<>(holder.picks);
                picks.add(action.horseNumber);
                if (picks.size() >= holder.betType.getPickCount()) {
                    openBetAmount(player, race, holder.betType, picks);
                } else {
                    openBetFrame(player, race, picks);
                }
            }
            case RESET_PICKS -> {
                if (race == null || holder.betType == null) {
                    return;
                }
                if (holder.betType.isFrameBased()) {
                    openBetFrame(player, race, List.of());
                } else {
                    openBetPick(player, race, holder.betType, List.of());
                }
            }
            case CHOOSE_AMOUNT -> {
                if (race == null || holder.betType == null) {
                    return;
                }
                BettingManager.PurchaseResult result = bettingManager.buyBet(
                        player.getUniqueId(), race, holder.betType, holder.picks, action.amount);
                if (result.success) {
                    Bet bet = result.bet;
                    player.sendMessage("§a[競馬] 馬券を購入しました: "
                            + bet.getType().getDisplayName() + " " + bet.getSelectionLabel()
                            + bet.getType().getUnitLabel() + " "
                            + bet.getAmount() + "円 @" + formatOdds(bet.getLockedOdds()) + "倍");
                    raceManager.save();
                    openRaceCard(player, race);
                } else {
                    player.sendMessage("§c[競馬] " + result.message);
                }
            }
            case SHOW_RESULTS -> {
                if (race != null) {
                    sendResultsToChat(player, race);
                    openRaceCard(player, race);
                }
            }
            case OPEN_WATCH -> {
                if (race != null) {
                    openWatch(player, race, 0);
                }
            }
            case WATCH_PREV -> {
                if (race != null) {
                    openWatch(player, race, Math.max(0, holder.page - 1));
                }
            }
            case WATCH_NEXT -> {
                if (race != null) {
                    openWatch(player, race, holder.page + 1);
                }
            }
            default -> {
            }
        }
    }

    // ============================================================
    // 表示ヘルパー
    // ============================================================

    /** 選択の進捗ラベル（例: 順序付きは「（2着を選ぶ）」、順不同は「（2頭目）」）。 */
    private String pickProgressLabel(BetType type, int pickedCount) {
        if (type.getPickCount() == 1) {
            return "";
        }
        int next = pickedCount + 1;
        if (type.isOrdered()) {
            return "（" + next + "着を選ぶ）";
        }
        return "（" + next + "頭目）";
    }

    private ItemStack horseItem(Race race, RaceHorse horse, int number, boolean detailed) {
        ItemStack item = new ItemStack(Material.HORSE_SPAWN_EGG);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName("§e" + number + "番 §f" + horse.getName());
        List<String> lore = new ArrayList<>();
        int frame = FrameAssignment.frameOf(number, race.getEntries().size());
        lore.add("§7枠番: " + FrameAssignment.colorCode(frame) + FrameAssignment.frameLabel(frame));
        lore.add("§7脚質: " + horse.getStyle().getDisplayName()
                + " / 距離適性: " + BAND_NAMES[horse.getPreferredDistanceBand()]
                + " / 馬場: " + SOFTNESS_NAMES[horse.getPreferredSoftness()] + "向き");
        if (detailed) {
            lore.add("§7スピード " + horse.getSpeed() + " / スタミナ " + horse.getStamina()
                    + " / 瞬発力 " + horse.getKick() + " / 気性 " + horse.getTemperament());
        }
        lore.add("§7戦績: " + horse.getStarts() + "戦" + horse.getWins() + "勝 " + horse.getFormSummary());
        if (detailed) {
            // プレイヤー向けに表示するのはオッズのみ（勝率は表示しない）
            lore.add("§7単勝オッズ: §e" + formatOdds(bettingManager.winOdds(race, number)) + "倍");
        }
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private List<String> resultLore(Race race, int topN) {
        List<String> lore = new ArrayList<>();
        List<RaceSimulation.Result> results = race.getResults();
        for (int i = 0; i < Math.min(topN, results.size()); i++) {
            RaceSimulation.Result r = results.get(i);
            // 馬データが間引かれて entries に無い場合があるため、名前は取れたときだけ出す
            RaceHorse horse = race.getHorseByNumber(r.horseIndex + 1);
            lore.add("§e" + r.position + "着 §f" + (r.horseIndex + 1) + "番"
                    + (horse == null ? "" : " " + horse.getName()));
        }
        return lore;
    }

    private void sendResultsToChat(Player player, Race race) {
        player.sendMessage("§6=== " + race.getName() + " 結果 ===");
        for (RaceSimulation.Result r : race.getResults()) {
            // 馬データが間引かれて entries に無い場合があるため、名前は取れたときだけ出す
            RaceHorse horse = race.getHorseByNumber(r.horseIndex + 1);
            String margin = r.position == 1 ? "" : " (" + RaceSimulation.formatMargin(r.marginLengths) + ")";
            String time = r.position == 1 ? " " + RaceSimulation.formatTime(r.finishTime) : "";
            player.sendMessage("§e" + r.position + "着 §f" + (r.horseIndex + 1) + "番"
                    + (horse == null ? "" : " " + horse.getName()) + "§7" + margin + time);
        }
        // 払戻情報（全券種の的中オッズ）
        List<RaceSimulation.Result> results = race.getResults();
        if (results.size() >= 2) {
            int first = results.get(0).horseIndex + 1;
            int second = results.get(1).horseIndex + 1;
            int fieldSize = race.getEntries().size();
            int frame1 = FrameAssignment.frameOf(first, fieldSize);
            int frame2 = FrameAssignment.frameOf(second, fieldSize);
            player.sendMessage("§7単勝 " + first + ": " + formatOdds(bettingManager.winOdds(race, first)) + "倍"
                    + " / 複勝 " + first + ": " + formatOdds(bettingManager.placeOdds(race, first)) + "倍");
            player.sendMessage("§7枠連 " + Math.min(frame1, frame2) + "-" + Math.max(frame1, frame2)
                    + ": " + formatOdds(bettingManager.wakurenOdds(race, frame1, frame2)) + "倍"
                    + " / 馬連 " + Math.min(first, second) + "-" + Math.max(first, second)
                    + ": " + formatOdds(bettingManager.quinellaOdds(race, first, second)) + "倍"
                    + " / ワイド " + Math.min(first, second) + "-" + Math.max(first, second)
                    + ": " + formatOdds(bettingManager.wideOdds(race, first, second)) + "倍"
                    + " / 馬単 " + first + "→" + second
                    + ": " + formatOdds(bettingManager.exactaOdds(race, first, second)) + "倍");
            if (results.size() >= 3) {
                int third = results.get(2).horseIndex + 1;
                int[] sorted = {first, second, third};
                java.util.Arrays.sort(sorted);
                player.sendMessage("§7三連複 " + sorted[0] + "-" + sorted[1] + "-" + sorted[2]
                        + ": " + formatOdds(bettingManager.trioOdds(race, first, second, third)) + "倍"
                        + " / 三連単 " + first + "→" + second + "→" + third
                        + ": " + formatOdds(bettingManager.trifectaOdds(race, first, second, third)) + "倍");
            }
        }
    }

    private ItemStack simpleItem(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        if (lore != null) {
            meta.setLore(lore);
        }
        item.setItemMeta(meta);
        return item;
    }

    public static String formatOdds(double odds) {
        return String.format("%.1f", odds);
    }
}
