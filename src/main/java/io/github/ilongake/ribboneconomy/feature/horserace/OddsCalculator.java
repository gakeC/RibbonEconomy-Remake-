package io.github.ilongake.ribboneconomy.feature.horserace;

import java.util.List;

/**
 * 勝率モデルと固定オッズの算出（Bukkit非依存）。
 *
 * <p>オッズはパリミュチュエルではなく、各馬の勝率に反比例する固定オッズ方式。
 * 賭けはハウス（サーバー）相手で独立しており、他のプレイヤーの賭けに影響されない。
 * そのためプレイヤー1人でも遊べる。</p>
 *
 * <ul>
 *   <li>勝率：能力レーティングに対する softmax で算出</li>
 *   <li>単勝オッズ = (1 − 控除率) / 勝率</li>
 *   <li>複勝オッズ = (1 − 控除率) / 3着以内確率（Harville式）</li>
 *   <li>馬連オッズ = (1 − 控除率) / 1・2着確率（Harville式、順不同）</li>
 *   <li>馬単オッズ = (1 − 控除率) / 1・2着確率（Harville式、順序付き）</li>
 *   <li>ワイドオッズ = (1 − 控除率) / 2頭とも3着以内確率（Harville式で上位3頭を列挙）</li>
 *   <li>三連複オッズ = (1 − 控除率) / 1〜3着確率（順序付き確率6通りの合計）</li>
 *   <li>三連単オッズ = (1 − 控除率) / 1・2・3着確率（順序付き確率1通り）</li>
 *   <li>枠連オッズ = (1 − 控除率) / 枠ペアが1・2着になる確率（該当する馬の組合せ確率の合算）</li>
 * </ul>
 *
 * <p>控除率25%のため、全ての馬券の期待値は掛け金の75%に寄り、
 * 長期的にはハウス側が残る（サーバー経済が破綻しない）設計。</p>
 *
 * <p>softmax の温度 {@link #SOFTMAX_TEMPERATURE} は、
 * シミュレーション実測（能力最上位の勝率≒30%）と予測勝率が一致するよう調整する。
 * 検証は {@link BalanceChecker} で行える。</p>
 */
public final class OddsCalculator {

    /** 控除率（JRAの単勝と同水準）。 */
    public static final double TAKEOUT_RATE = 0.25;

    /** 払戻率 = 1 − 控除率。 */
    public static final double PAYOUT_RATE = 1.0 - TAKEOUT_RATE;

    /** softmax の温度。小さいほど能力上位に確率が集中する。 */
    public static final double SOFTMAX_TEMPERATURE = 5.2;

    private OddsCalculator() {
    }

    /**
     * レース条件（距離・馬場）込みの実効レーティングを算出する。
     * シミュレーション側の適性倍率と対応させている。
     */
    public static double computeRating(RaceSimulation.HorseInput h, int raceDistance, int goingSoftness) {
        double rating = h.speed * 0.38 + h.stamina * 0.30 + h.kick * 0.32;
        int distDiff = Math.abs(h.preferredDistanceBand - RaceSimulation.distanceBand(raceDistance));
        int softDiff = Math.abs(h.preferredSoftness - goingSoftness);
        rating -= distDiff * 3.6;
        rating -= softDiff * 2.3;
        // 気性は「安定性」として僅かに評価（大崩れしにくい分）
        rating += (h.temperament - 70) * 0.03;
        return rating;
    }

    /** 全馬のレーティング（馬番順）。 */
    public static double[] computeRatings(List<RaceSimulation.HorseInput> horses, int raceDistance, int goingSoftness) {
        double[] ratings = new double[horses.size()];
        for (int i = 0; i < horses.size(); i++) {
            ratings[i] = computeRating(horses.get(i), raceDistance, goingSoftness);
        }
        return ratings;
    }

    /** softmax による勝率（合計1.0）。 */
    public static double[] winProbabilities(double[] ratings) {
        int n = ratings.length;
        double[] probs = new double[n];
        double max = Double.NEGATIVE_INFINITY;
        for (double r : ratings) {
            max = Math.max(max, r);
        }
        double sum = 0;
        for (int i = 0; i < n; i++) {
            probs[i] = Math.exp((ratings[i] - max) / SOFTMAX_TEMPERATURE);
            sum += probs[i];
        }
        for (int i = 0; i < n; i++) {
            probs[i] /= sum;
        }
        return probs;
    }

    /**
     * Harville式による3着以内確率。
     * P(1着) + P(2着) + P(3着) を勝率から近似する。
     */
    public static double placeProbability(double[] winProbs, int idx) {
        int n = winProbs.length;
        double pi = winProbs[idx];
        double p = pi; // 1着
        // 2着: 先着した馬jを取り除いた残りで i が最速
        for (int j = 0; j < n; j++) {
            if (j == idx) continue;
            double pj = winProbs[j];
            double denom = 1.0 - pj;
            if (denom <= 0) continue;
            p += pj * (pi / denom);
        }
        // 3着: j, k が先着
        for (int j = 0; j < n; j++) {
            if (j == idx) continue;
            double pj = winProbs[j];
            double denomJ = 1.0 - pj;
            if (denomJ <= 0) continue;
            for (int k = 0; k < n; k++) {
                if (k == idx || k == j) continue;
                double pk = winProbs[k];
                double denomJK = 1.0 - pj - pk;
                if (denomJK <= 0) continue;
                p += pj * (pk / denomJ) * (pi / denomJK);
            }
        }
        return Math.min(0.98, p);
    }

    /** 全馬の3着以内確率。 */
    public static double[] placeProbabilities(double[] winProbs) {
        double[] result = new double[winProbs.length];
        for (int i = 0; i < winProbs.length; i++) {
            result[i] = placeProbability(winProbs, i);
        }
        return result;
    }

    /**
     * Harville式による順序付き結果の確率。
     * order = [1着, 2着, …] の馬インデックス（0始まり）の並び。
     * P = Π p_i / (1 − 先行する馬の勝率合計)
     */
    private static double orderedProbability(double[] winProbs, int... order) {
        double p = 1.0;
        double used = 0.0;
        for (int idx : order) {
            double denom = 1.0 - used;
            if (denom <= 0) {
                return 0.0;
            }
            p *= winProbs[idx] / denom;
            used += winProbs[idx];
        }
        return p;
    }

    /**
     * Harville式による馬連（1・2着の組合せ、順不同）確率。
     */
    public static double quinellaProbability(double[] winProbs, int a, int b) {
        double p = orderedProbability(winProbs, a, b) + orderedProbability(winProbs, b, a);
        return Math.min(0.98, p);
    }

    /**
     * Harville式による馬単（1着=a、2着=b、順序付き）確率。
     */
    public static double exactaProbability(double[] winProbs, int a, int b) {
        return Math.min(0.98, orderedProbability(winProbs, a, b));
    }

    /**
     * Harville式によるワイド（a・b の2頭が両方とも3着以内、順不同）確率。
     * 上位3頭の順序付き結果のうち、a と b を両方含むものを全て合計する。
     */
    public static double wideProbability(double[] winProbs, int a, int b) {
        int n = winProbs.length;
        double p = 0;
        for (int k = 0; k < n; k++) {
            if (k == a || k == b) continue;
            // {a, b, k} の順列6通り
            p += orderedProbability(winProbs, a, b, k);
            p += orderedProbability(winProbs, a, k, b);
            p += orderedProbability(winProbs, b, a, k);
            p += orderedProbability(winProbs, b, k, a);
            p += orderedProbability(winProbs, k, a, b);
            p += orderedProbability(winProbs, k, b, a);
        }
        return Math.min(0.98, p);
    }

    /**
     * Harville式による三連複（a・b・c が1〜3着、順不同）確率。
     * 順序付き確率6通りの合計。
     */
    public static double trioProbability(double[] winProbs, int a, int b, int c) {
        double p = orderedProbability(winProbs, a, b, c)
                + orderedProbability(winProbs, a, c, b)
                + orderedProbability(winProbs, b, a, c)
                + orderedProbability(winProbs, b, c, a)
                + orderedProbability(winProbs, c, a, b)
                + orderedProbability(winProbs, c, b, a);
        return Math.min(0.98, p);
    }

    /**
     * Harville式による三連単（1着=a、2着=b、3着=c、順序付き）確率。
     */
    public static double trifectaProbability(double[] winProbs, int a, int b, int c) {
        return Math.min(0.98, orderedProbability(winProbs, a, b, c));
    }

    /**
     * Harville式による枠連（枠A・枠B が1・2着、順不同）確率。
     * 該当する馬同士の馬連確率を全て合算する。同枠（frameA == frameB）の場合は
     * その枠の2頭が1・2着になる確率（枠に1頭しかいない場合は0）。
     *
     * @param frameA 枠番（1始まり）
     * @param frameB 枠番（1始まり）
     */
    public static double wakurenProbability(double[] winProbs, int fieldSize, int frameA, int frameB) {
        List<Integer> horsesA = FrameAssignment.horsesInFrame(frameA, fieldSize);
        List<Integer> horsesB = FrameAssignment.horsesInFrame(frameB, fieldSize);
        double p = 0;
        if (frameA == frameB) {
            // 同枠：枠内の馬ペア（順不同）が1・2着
            for (int i = 0; i < horsesA.size(); i++) {
                for (int j = i + 1; j < horsesA.size(); j++) {
                    p += quinellaProbability(winProbs, horsesA.get(i) - 1, horsesA.get(j) - 1);
                }
            }
        } else {
            for (int a : horsesA) {
                for (int b : horsesB) {
                    p += quinellaProbability(winProbs, a - 1, b - 1);
                }
            }
        }
        return Math.min(0.98, p);
    }

    /** 確率→固定オッズ（控除率を引いて反比例、小数1位切り捨て、最低1.0）。 */
    public static double oddsFromProbability(double probability) {
        if (probability <= 0) {
            return 999.9;
        }
        double raw = PAYOUT_RATE / probability;
        double floored = Math.floor(raw * 10.0) / 10.0;
        return Math.max(1.0, floored);
    }

    /** 単勝オッズ。 */
    public static double winOdds(double[] winProbs, int idx) {
        return oddsFromProbability(winProbs[idx]);
    }

    /** 複勝オッズ。 */
    public static double placeOdds(double[] winProbs, int idx) {
        return oddsFromProbability(placeProbability(winProbs, idx));
    }

    /** 馬連オッズ。 */
    public static double quinellaOdds(double[] winProbs, int a, int b) {
        return oddsFromProbability(quinellaProbability(winProbs, a, b));
    }

    /** 馬単オッズ。 */
    public static double exactaOdds(double[] winProbs, int a, int b) {
        return oddsFromProbability(exactaProbability(winProbs, a, b));
    }

    /** ワイドオッズ。 */
    public static double wideOdds(double[] winProbs, int a, int b) {
        return oddsFromProbability(wideProbability(winProbs, a, b));
    }

    /** 三連複オッズ。 */
    public static double trioOdds(double[] winProbs, int a, int b, int c) {
        return oddsFromProbability(trioProbability(winProbs, a, b, c));
    }

    /** 三連単オッズ。 */
    public static double trifectaOdds(double[] winProbs, int a, int b, int c) {
        return oddsFromProbability(trifectaProbability(winProbs, a, b, c));
    }

    /** 枠連オッズ。 */
    public static double wakurenOdds(double[] winProbs, int fieldSize, int frameA, int frameB) {
        return oddsFromProbability(wakurenProbability(winProbs, fieldSize, frameA, frameB));
    }
}
