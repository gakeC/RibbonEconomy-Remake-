package io.github.ilongake.ribboneconomy.feature.horserace;

import io.github.ilongake.ribboneconomy.core.EconomyService;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 馬券の管理：勝率算出・オッズ提示・ベット記録・払戻計算。
 *
 * <p>固定オッズ方式（ハウス相手）。各ベットは独立しており、
 * 他プレイヤーの賭けに影響されないため、プレイヤー1人でも遊べる。
 * オッズは購入時点で確定し、{@link Bet} に保持される。
 * 払戻はプールではなく {@link EconomyService#deposit} で直接行う。</p>
 *
 * <p>控除率25%により全券種の期待値は掛け金の75%に寄るため、
 * 長期的に見てサーバー経済が破綻することはない。</p>
 *
 * <p>対応券種はJRAの全8種（単勝・複勝・枠連・馬連・ワイド・馬単・三連複・三連単）。
 * 選択内容は馬番（枠連のみ枠番）のリストで受け取り、順不同の券種は
 * 小さい順に正規化してから {@link Bet} に記録する。</p>
 */
public class BettingManager {

    /** 最低賭け金。 */
    public static final long MIN_BET = 100;
    /** 最高賭け金（1ベットあたり）。 */
    public static final long MAX_BET = 100_000;

    private final JavaPlugin plugin;
    private final EconomyService economy;
    private final List<Bet> bets = new ArrayList<>();

    public BettingManager(JavaPlugin plugin, EconomyService economy) {
        this.plugin = plugin;
        this.economy = economy;
    }

    /** 購入結果。 */
    public static final class PurchaseResult {
        public final boolean success;
        public final String message;
        public final Bet bet;

        public PurchaseResult(boolean success, String message, Bet bet) {
            this.success = success;
            this.message = message;
            this.bet = bet;
        }
    }

    // ============================================================
    // オッズ提示
    // ============================================================

    /** レースの全馬の勝率（馬番順）。 */
    public double[] winProbabilities(Race race) {
        double[] ratings = OddsCalculator.computeRatings(
                race.toInputs(), race.getDistance(), race.getGoingSoftness());
        return OddsCalculator.winProbabilities(ratings);
    }

    /** レースの全馬のレーティング（馬番順）。 */
    public double[] ratings(Race race) {
        return OddsCalculator.computeRatings(
                race.toInputs(), race.getDistance(), race.getGoingSoftness());
    }

    /** 単勝オッズ（馬番は1始まり）。 */
    public double winOdds(Race race, int horseNumber) {
        return OddsCalculator.winOdds(winProbabilities(race), horseNumber - 1);
    }

    /** 複勝オッズ（馬番は1始まり）。 */
    public double placeOdds(Race race, int horseNumber) {
        return OddsCalculator.placeOdds(winProbabilities(race), horseNumber - 1);
    }

    /** 馬連オッズ（馬番は1始まり、順不同）。 */
    public double quinellaOdds(Race race, int horseNumberA, int horseNumberB) {
        return OddsCalculator.quinellaOdds(
                winProbabilities(race), horseNumberA - 1, horseNumberB - 1);
    }

    /** 馬単オッズ（馬番は1始まり、[1着, 2着]の順序付き）。 */
    public double exactaOdds(Race race, int first, int second) {
        return OddsCalculator.exactaOdds(winProbabilities(race), first - 1, second - 1);
    }

    /** ワイドオッズ（馬番は1始まり、順不同）。 */
    public double wideOdds(Race race, int horseNumberA, int horseNumberB) {
        return OddsCalculator.wideOdds(
                winProbabilities(race), horseNumberA - 1, horseNumberB - 1);
    }

    /** 三連複オッズ（馬番は1始まり、順不同）。 */
    public double trioOdds(Race race, int a, int b, int c) {
        return OddsCalculator.trioOdds(winProbabilities(race), a - 1, b - 1, c - 1);
    }

    /** 三連単オッズ（馬番は1始まり、[1着, 2着, 3着]の順序付き）。 */
    public double trifectaOdds(Race race, int first, int second, int third) {
        return OddsCalculator.trifectaOdds(winProbabilities(race), first - 1, second - 1, third - 1);
    }

    /** 枠連オッズ（枠番は1始まり、同枠も可）。 */
    public double wakurenOdds(Race race, int frameA, int frameB) {
        return OddsCalculator.wakurenOdds(
                winProbabilities(race), race.getEntries().size(), frameA, frameB);
    }

    /** 券種と選択に応じた現在オッズ。選択は馬番（枠連は枠番）のリスト。 */
    public double currentOdds(Race race, BetType type, List<Integer> selections) {
        double[] probs = winProbabilities(race);
        int fieldSize = race.getEntries().size();
        return switch (type) {
            case WIN -> OddsCalculator.winOdds(probs, selections.get(0) - 1);
            case PLACE -> OddsCalculator.placeOdds(probs, selections.get(0) - 1);
            case QUINELLA -> OddsCalculator.quinellaOdds(probs, selections.get(0) - 1, selections.get(1) - 1);
            case EXACTA -> OddsCalculator.exactaOdds(probs, selections.get(0) - 1, selections.get(1) - 1);
            case WIDE -> OddsCalculator.wideOdds(probs, selections.get(0) - 1, selections.get(1) - 1);
            case TRIO -> OddsCalculator.trioOdds(probs,
                    selections.get(0) - 1, selections.get(1) - 1, selections.get(2) - 1);
            case TRIFECTA -> OddsCalculator.trifectaOdds(probs,
                    selections.get(0) - 1, selections.get(1) - 1, selections.get(2) - 1);
            case WAKUREN -> OddsCalculator.wakurenOdds(probs, fieldSize, selections.get(0), selections.get(1));
        };
    }

    /** 互換用：旧シグネチャ（馬番2スロット）の現在オッズ。 */
    public double currentOdds(Race race, BetType type, int horseNumber, int horseNumber2) {
        List<Integer> selections = new ArrayList<>();
        selections.add(horseNumber);
        if (type.getPickCount() >= 2 && horseNumber2 > 0) {
            selections.add(horseNumber2);
        }
        return currentOdds(race, type, selections);
    }

    // ============================================================
    // 購入
    // ============================================================

    /**
     * 馬券を購入する。購入時点でオッズが確定する。
     * 残高不足・販売期間外・不正な選択は拒否される。
     *
     * @param selections 選択内容（馬番のリスト。枠連のみ枠番）。
     *                   順不同の券種は小さい順に正規化される
     */
    public PurchaseResult buyBet(UUID player, Race race, BetType type,
                                 List<Integer> selections, long amount) {
        if (race.getState() != Race.State.BETTING) {
            return new PurchaseResult(false, "このレースは馬券販売中ではありません。", null);
        }
        if (amount < MIN_BET) {
            return new PurchaseResult(false, "最低賭け金は " + MIN_BET + " です。", null);
        }
        if (amount > MAX_BET) {
            return new PurchaseResult(false, "1ベットの上限は " + MAX_BET + " です。", null);
        }

        List<Integer> normalized = normalizeSelections(race, type, selections);
        if (normalized == null) {
            return new PurchaseResult(false, "買い目が不正です。", null);
        }

        double odds = currentOdds(race, type, normalized);

        if (!economy.withdraw(player, amount)) {
            return new PurchaseResult(false, "残高が不足しています。", null);
        }

        Bet bet = new Bet(UUID.randomUUID().toString(), player, race.getId(), type,
                normalized, amount, odds);
        bets.add(bet);
        return new PurchaseResult(true, null, bet);
    }

    /** 互換用：旧シグネチャ（馬番2スロット）の購入。 */
    public PurchaseResult buyBet(UUID player, Race race, BetType type,
                                 int horseNumber, int horseNumber2, long amount) {
        List<Integer> selections = new ArrayList<>();
        selections.add(horseNumber);
        if (type.getPickCount() >= 2) {
            selections.add(horseNumber2);
        }
        return buyBet(player, race, type, selections, amount);
    }

    /**
     * 選択内容を検証し、正規化したリストを返す。不正なら null。
     * 順不同の券種（馬連・ワイド・三連複・枠連）は小さい順にそろえる。
     * 枠連だけは同枠（同じ枠を2回）を許可する。
     */
    private List<Integer> normalizeSelections(Race race, BetType type, List<Integer> selections) {
        if (selections == null || selections.size() != type.getPickCount()) {
            return null;
        }
        int fieldSize = race.getEntries().size();
        int maxValue = type.isFrameBased() ? FrameAssignment.frameCount(fieldSize) : fieldSize;
        List<Integer> result = new ArrayList<>(selections);
        for (int value : result) {
            if (value < 1 || value > maxValue) {
                return null;
            }
        }
        // 重複チェック（枠連の同枠のみ許可）
        if (!type.isFrameBased()) {
            for (int i = 0; i < result.size(); i++) {
                for (int j = i + 1; j < result.size(); j++) {
                    if (result.get(i).equals(result.get(j))) {
                        return null;
                    }
                }
            }
        }
        if (!type.isOrdered()) {
            result.sort(Integer::compareTo);
        }
        return result;
    }

    // ============================================================
    // 精算
    // ============================================================

    /**
     * レース結果に基づいて全ベットを精算し、的中者に払戻する。
     *
     * @return 的中したベット一覧（通知用）
     */
    public List<Bet> settleRace(Race race) {
        List<Bet> winners = new ArrayList<>();
        for (Bet bet : bets) {
            if (!bet.getRaceId().equals(race.getId()) || bet.isSettled() || bet.isRefunded()) {
                continue;
            }
            boolean won = isWinningBet(race, bet);
            long payout = won ? (long) Math.floor(bet.getAmount() * bet.getLockedOdds()) : 0;
            bet.setSettled(true);
            bet.setPayout(payout);
            if (payout > 0) {
                if (!economy.deposit(bet.getPlayer(), payout)) {
                    plugin.getLogger().warning("払戻に失敗しました: bet=" + bet.getId() + " payout=" + payout);
                }
                winners.add(bet);
            }
        }
        return winners;
    }

    /** ベットが的中したか、確定した着順から券種ごとに判定する。 */
    public boolean isWinningBet(Race race, Bet bet) {
        List<Integer> sel = bet.getSelections();
        return switch (bet.getType()) {
            case WIN -> race.getPositionOf(sel.get(0)) == 1;
            case PLACE -> {
                int pos = race.getPositionOf(sel.get(0));
                yield pos >= 1 && pos <= 3;
            }
            case QUINELLA -> {
                int pos1 = race.getPositionOf(sel.get(0));
                int pos2 = race.getPositionOf(sel.get(1));
                yield (pos1 == 1 && pos2 == 2) || (pos1 == 2 && pos2 == 1);
            }
            case WIDE -> {
                int pos1 = race.getPositionOf(sel.get(0));
                int pos2 = race.getPositionOf(sel.get(1));
                yield pos1 >= 1 && pos1 <= 3 && pos2 >= 1 && pos2 <= 3;
            }
            case EXACTA -> race.getPositionOf(sel.get(0)) == 1
                    && race.getPositionOf(sel.get(1)) == 2;
            case TRIO -> {
                // 重複のない3頭が全て3着以内なら、1〜3着をその3頭が占める
                boolean allPlaced = true;
                for (int number : sel) {
                    int pos = race.getPositionOf(number);
                    if (pos < 1 || pos > 3) {
                        allPlaced = false;
                        break;
                    }
                }
                yield allPlaced;
            }
            case TRIFECTA -> race.getPositionOf(sel.get(0)) == 1
                    && race.getPositionOf(sel.get(1)) == 2
                    && race.getPositionOf(sel.get(2)) == 3;
            case WAKUREN -> {
                int fieldSize = race.getEntries().size();
                int first = race.getHorseNumberAtPosition(1);
                int second = race.getHorseNumberAtPosition(2);
                if (first < 1 || second < 1) {
                    yield false;
                }
                int frame1 = FrameAssignment.frameOf(first, fieldSize);
                int frame2 = FrameAssignment.frameOf(second, fieldSize);
                int low = Math.min(frame1, frame2);
                int high = Math.max(frame1, frame2);
                // selections は購入時に小さい順へ正規化済み
                yield sel.get(0) == low && sel.get(1) == high;
            }
        };
    }

    /**
     * レース中止時に、そのレースの未精算ベットを全額返金する。
     *
     * @return 返金したベット数
     */
    public int refundRace(Race race) {
        int count = 0;
        for (Bet bet : bets) {
            if (!bet.getRaceId().equals(race.getId()) || bet.isSettled() || bet.isRefunded()) {
                continue;
            }
            bet.setRefunded(true);
            if (economy.deposit(bet.getPlayer(), bet.getAmount())) {
                count++;
            } else {
                plugin.getLogger().warning("返金に失敗しました: bet=" + bet.getId());
            }
        }
        return count;
    }

    // ============================================================
    // 参照
    // ============================================================

    public List<Bet> getAllBets() {
        return bets;
    }

    public List<Bet> getBetsByRace(String raceId) {
        List<Bet> result = new ArrayList<>();
        for (Bet bet : bets) {
            if (bet.getRaceId().equals(raceId)) {
                result.add(bet);
            }
        }
        return result;
    }

    /** そのレースの馬券を買ったプレイヤーのID（重複なし）。実況の送信先に使う。 */
    public Set<UUID> getBettorIds(String raceId) {
        Set<UUID> result = new LinkedHashSet<>();
        for (Bet bet : bets) {
            if (bet.getRaceId().equals(raceId)) {
                result.add(bet.getPlayer());
            }
        }
        return result;
    }

    public List<Bet> getBetsByPlayer(UUID player) {
        List<Bet> result = new ArrayList<>();
        for (Bet bet : bets) {
            if (bet.getPlayer().equals(player)) {
                result.add(bet);
            }
        }
        return result;
    }

    /** 永続化からの復元用。 */
    public void addBet(Bet bet) {
        bets.add(bet);
    }
}
