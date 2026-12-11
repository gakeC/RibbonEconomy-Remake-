package io.github.ilongake.ribboneconomy.feature.horserace;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 勝率バランスのヘッドレス検証。
 * エンティティを使わず {@link RaceSimulation} だけを多数回回し、
 * JRAの実績値（1番人気の勝率約30%など）に近いかを実測する。
 *
 * <p>管理者コマンド {@code /keiba admin balance [試行回数]} から実行できる。
 * 重い処理なので、コマンド側では非同期で呼び出すこと。</p>
 */
public final class BalanceChecker {

    private BalanceChecker() {
    }

    /**
     * バランス検証を実行し、結果レポートを返す。
     *
     * @param trials    試行レース数
     * @param distance  距離（m）
     * @param fieldSize 出走頭数
     * @param grade     レースクラス
     */
    public static String runCheck(int trials, int distance, int fieldSize, RaceGrade grade) {
        HorseGenerator generator = new HorseGenerator();
        Random random = new Random(20261204L);

        long topWin = 0;
        long top3Win = 0;
        long topPlace = 0;
        long bottomWin = 0;
        long bottomHalfWin = 0;
        double predictedTopWinSum = 0;
        double trifectaProbTotal = -1; // 最初のフィールドで1回だけ算出する
        long[] styleWins = new long[RunningStyle.values().length];

        for (int t = 0; t < trials; t++) {
            int going = rollGoing(random);
            List<RaceHorse> horses = new ArrayList<>();
            for (int i = 0; i < fieldSize; i++) {
                horses.add(generator.generate(grade, distance, random));
            }
            List<RaceSimulation.HorseInput> inputs = new ArrayList<>();
            for (RaceHorse h : horses) {
                inputs.add(h.toInput());
            }
            double[] ratings = OddsCalculator.computeRatings(inputs, distance, going);
            double[] winProbs = OddsCalculator.winProbabilities(ratings);
            predictedTopWinSum += winProbs[argMax(ratings)];

            if (trifectaProbTotal < 0) {
                // 新券種の確率モデル検証：三連単の全順序確率の合計は 1.0 になるはず
                trifectaProbTotal = 0;
                for (int a = 0; a < fieldSize; a++) {
                    for (int b = 0; b < fieldSize; b++) {
                        if (b == a) continue;
                        for (int c = 0; c < fieldSize; c++) {
                            if (c == a || c == b) continue;
                            trifectaProbTotal += OddsCalculator.trifectaProbability(winProbs, a, b, c);
                        }
                    }
                }
            }

            List<Integer> byRating = new ArrayList<>();
            for (int i = 0; i < fieldSize; i++) {
                byRating.add(i);
            }
            byRating.sort((a, b) -> Double.compare(ratings[b], ratings[a]));
            int top = byRating.get(0);
            int bottom = byRating.get(fieldSize - 1);

            RaceSimulation sim = new RaceSimulation(inputs, distance, going, new Random(random.nextLong()));
            int guard = 0;
            while (!sim.step(0.1) && guard++ < 100_000) {
                // 全頭ゴールまで進める
            }
            List<RaceSimulation.Result> results = sim.getResults();
            int winner = results.get(0).horseIndex;
            styleWins[horses.get(winner).getStyle().ordinal()]++;

            if (winner == top) {
                topWin++;
            }
            if (byRating.subList(0, Math.min(3, fieldSize)).contains(winner)) {
                top3Win++;
            }
            if (winner == bottom) {
                bottomWin++;
            }
            if (byRating.subList(fieldSize / 2, fieldSize).contains(winner)) {
                bottomHalfWin++;
            }
            for (RaceSimulation.Result r : results) {
                if (r.horseIndex == top && r.position <= 3) {
                    topPlace++;
                    break;
                }
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append("§6=== 勝率バランス検証（").append(trials).append("レース / ")
                .append(distance).append("m / ").append(fieldSize).append("頭 / ")
                .append(grade.getDisplayName()).append("）===\n");
        sb.append(String.format("§f能力最上位の勝率　　: §e%.1f%% §7（目標 約30%%）%n", 100.0 * topWin / trials));
        sb.append(String.format("§f能力上位3頭の合計勝率: §e%.1f%% §7（目標 約65%%）%n", 100.0 * top3Win / trials));
        sb.append(String.format("§f能力最上位の複勝率　: §e%.1f%% §7（目標 65-70%%）%n", 100.0 * topPlace / trials));
        sb.append(String.format("§f能力最下位の勝率　　: §e%.1f%% §7（大穴の激走）%n", 100.0 * bottomWin / trials));
        sb.append(String.format("§f能力下位半分の勝率　: §e%.1f%%%n", 100.0 * bottomHalfWin / trials));
        sb.append(String.format("§f予測勝率(最上位・平均): §e%.1f%% §7（実測と近ければオッズは妥当）%n",
                100.0 * predictedTopWinSum / trials));
        sb.append(String.format("§f三連単確率の総和　　: §e%.2f%% §7（100%%なら確率モデル正常）%n",
                100.0 * Math.max(0, trifectaProbTotal)));
        sb.append(String.format("§f脚質別勝率 逃げ:%.1f%% 先行:%.1f%% 差し:%.1f%% 追込:%.1f%%",
                100.0 * styleWins[0] / trials, 100.0 * styleWins[1] / trials,
                100.0 * styleWins[2] / trials, 100.0 * styleWins[3] / trials));
        return sb.toString();
    }

    private static int argMax(double[] values) {
        int best = 0;
        for (int i = 1; i < values.length; i++) {
            if (values[i] > values[best]) {
                best = i;
            }
        }
        return best;
    }

    private static int rollGoing(Random random) {
        double r = random.nextDouble();
        if (r < 0.50) return 0;
        if (r < 0.75) return 1;
        if (r < 0.90) return 2;
        return 3;
    }
}
