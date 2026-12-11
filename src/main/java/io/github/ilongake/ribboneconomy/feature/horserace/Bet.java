package io.github.ilongake.ribboneconomy.feature.horserace;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * 馬券（ベット）1件。
 *
 * <p>固定オッズ方式のため、オッズは購入時点で確定しここに保持する。
 * 払戻金 = 賭け金 × 確定オッズ。賭けはハウス（サーバー）相手で、
 * 他プレイヤーの賭けとは独立している。</p>
 *
 * <p>選択内容は {@code selections}（整数リスト）で一般化して保持する。
 * 意味は券種ごとに異なる：</p>
 * <ul>
 *   <li>単勝・複勝：[馬番]</li>
 *   <li>馬連・ワイド：[馬番, 馬番]（小さい順に正規化済み）</li>
 *   <li>馬単：[1着の馬番, 2着の馬番]（順序付き）</li>
 *   <li>三連複：[馬番, 馬番, 馬番]（小さい順に正規化済み）</li>
 *   <li>三連単：[1着, 2着, 3着の馬番]（順序付き）</li>
 *   <li>枠連：[枠番, 枠番]（小さい順、同枠あり）※馬番ではなく枠番</li>
 * </ul>
 */
public class Bet {

    private final String id;
    private final UUID player;
    private final String raceId;
    private final BetType type;
    /** 選択内容（馬番または枠番のリスト）。 */
    private final List<Integer> selections;
    private final long amount;
    /** 購入時点で確定したオッズ。 */
    private final double lockedOdds;
    private boolean settled;   // 払戻・ハズレ確定済み
    private boolean refunded;  // レース中止で返金済み
    private long payout;       // 払戻金（ハズレは0）

    public Bet(String id, UUID player, String raceId, BetType type,
               List<Integer> selections, long amount, double lockedOdds) {
        this.id = id;
        this.player = player;
        this.raceId = raceId;
        this.type = type;
        this.selections = new ArrayList<>(selections);
        this.amount = amount;
        this.lockedOdds = lockedOdds;
        this.settled = false;
        this.refunded = false;
        this.payout = 0;
    }

    /**
     * 旧形式（馬番2スロット）からの互換コンストラクタ。
     * 旧バージョンで保存された馬券データの復元用。
     */
    public Bet(String id, UUID player, String raceId, BetType type,
               int horseNumber, int horseNumber2, long amount, double lockedOdds) {
        this(id, player, raceId, type,
                legacySelections(type, horseNumber, horseNumber2), amount, lockedOdds);
    }

    private static List<Integer> legacySelections(BetType type, int n1, int n2) {
        List<Integer> result = new ArrayList<>();
        result.add(n1);
        if (type.getPickCount() >= 2 && n2 > 0) {
            result.add(n2);
        }
        return result;
    }

    /** 選択内容の表示ラベル（例: 単勝「7」 / 馬連「3-7」 / 馬単「3→7」 / 三連単「3→7→9」）。 */
    public String getSelectionLabel() {
        return formatSelection(type, selections);
    }

    /** 選択内容を券種の表記で整形する（GUIの買い目表示でも使う）。 */
    public static String formatSelection(BetType type, List<Integer> selections) {
        String joiner = type.isOrdered() ? "→" : "-";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < selections.size(); i++) {
            if (i > 0) {
                sb.append(joiner);
            }
            sb.append(selections.get(i));
        }
        return sb.toString();
    }

    public String getId() {
        return id;
    }

    public UUID getPlayer() {
        return player;
    }

    public String getRaceId() {
        return raceId;
    }

    public BetType getType() {
        return type;
    }

    /** 選択内容（読み取り専用）。 */
    public List<Integer> getSelections() {
        return Collections.unmodifiableList(selections);
    }

    /** 互換用：1番目の選択（馬番）。なければ -1。 */
    public int getHorseNumber() {
        return selections.isEmpty() ? -1 : selections.get(0);
    }

    /** 互換用：2番目の選択（馬番）。なければ -1。 */
    public int getHorseNumber2() {
        return selections.size() >= 2 ? selections.get(1) : -1;
    }

    public long getAmount() {
        return amount;
    }

    public double getLockedOdds() {
        return lockedOdds;
    }

    public boolean isSettled() {
        return settled;
    }

    public void setSettled(boolean settled) {
        this.settled = settled;
    }

    public boolean isRefunded() {
        return refunded;
    }

    public void setRefunded(boolean refunded) {
        this.refunded = refunded;
    }

    public long getPayout() {
        return payout;
    }

    public void setPayout(long payout) {
        this.payout = payout;
    }
}
