package io.github.ilongake.ribboneconomy.feature.horserace;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * レースシミュレーション本体（Bukkit非依存の純粋な計算モデル）。
 *
 * <p>エンティティを実際に走らせる {@link RaceRunner} と、勝率バランス検証用の
 * ヘッドレス大量試行の両方がこのクラスを使う。ここを調整すれば両方に反映される。</p>
 *
 * <h2>勝率バランスの調整方針（JRAの実績値が目標）</h2>
 * <ul>
 *   <li>能力最上位の馬（≒単勝1番人気）の勝率：約30%</li>
 *   <li>能力上位3頭の合計勝率：約65%</li>
 *   <li>能力下位の馬（大穴）も数%は勝つ（波乱が起きる）</li>
 *   <li>能力最上位の複勝率（3着以内）：約65〜70%</li>
 * </ul>
 * <p>能力差に対してランダム要素（当日の調子・出遅れ・展開のブレ）が
 * 大きすぎると実力差が消え、小さすぎると波乱が起きない。
 * {@link #FORM_NOISE_SIGMA} と {@link #CONDITION_RANGE} が主な調整ノブ。
 * レース全体の速さは {@link #PACE_FACTOR}（全頭一律の倍率）で変える。
 * 検証は {@link BalanceChecker}（管理者コマンド /keiba admin balance）から
 * ヘッドレスで多数回シミュレーションして実測できる。</p>
 */
public final class RaceSimulation {

    // ============================================================
    // 調整定数（バランス調整のノブ）
    // ============================================================

    /**
     * レース全体のペース倍率（1.0 = 従来ペース）。
     * 全頭の最高速度と加速に一律で掛かるため、馬同士の相対的な力関係は変わらず、
     * レース全体だけが速くなる／遅くなる。走破タイムはほぼこの倍率の逆数で縮む。
     * 駆け抜け演出（RaceRunner）もこの定数を参照して追随する。
     * 現在値 1.45 は当初（1.0）比で約4割半の高速化
     * （1.25 からさらに引き上げ。2000m の勝ち時計はシミュレーション時間で
     * 約106秒→約92秒が目安。ユーザー要望「もう少し速く」）。
     */
    public static final double PACE_FACTOR = 1.45;

    /** 当日の「出来」を表す個体ごとの倍率ノイズの標準偏差。小さいほど実力通り、大きいほど波乱。 */
    public static final double FORM_NOISE_SIGMA = 0.0135;

    /** 調子（コンディション）の最大ブレ幅。気性が高い馬ほどブレが小さい。 */
    public static final double CONDITION_RANGE = 0.026;

    /**
     * 「大穴の激走」が起きる確率（1頭ごと）。
     * 低確率で1頭が大きく覚醒し、人気馬の1着を脅かす（複勝圏内は人気馬が残りやすい）。
     * 実競馬で大穴が時々勝つのを再現するためのノイズ。
     */
    public static final double BREAKOUT_CHANCE = 0.03;

    /** 1馬身の長さ（m）。着差の換算に使う。 */
    public static final double HORSE_LENGTH_METERS = 2.5;

    /** 直線（末脚）区間の長さ（m）。 */
    private static final double KICK_ZONE_METERS = 400.0;

    // ============================================================
    // 入力データ
    // ============================================================

    /** シミュレーションへの入力（1頭分）。Bukkitの型に依存しない。 */
    public static final class HorseInput {
        public final int speed;       // スピード 40-100
        public final int stamina;     // スタミナ 40-100
        public final int kick;        // 瞬発力（末脚） 40-100
        public final int temperament; // 気性（安定性） 40-100
        public final RunningStyle style;
        /** 距離適性の中心バンド（0=短距離1200 / 1=マイル1600 / 2=中距離2000 / 3=長距離2400） */
        public final int preferredDistanceBand;
        /** 馬場適性（0=良馬場向き … 3=不良馬場向き） */
        public final int preferredSoftness;

        public HorseInput(int speed, int stamina, int kick, int temperament,
                          RunningStyle style, int preferredDistanceBand, int preferredSoftness) {
            this.speed = speed;
            this.stamina = stamina;
            this.kick = kick;
            this.temperament = temperament;
            this.style = style;
            this.preferredDistanceBand = preferredDistanceBand;
            this.preferredSoftness = preferredSoftness;
        }
    }

    /** 結果（1頭分）。 */
    public static final class Result {
        public final int horseIndex;
        public final int position;          // 着順（1始まり）
        public final double finishTime;     // 走破タイム（秒）
        public final double marginLengths;  // 前の馬との着差（馬身）。1着は0

        public Result(int horseIndex, int position, double finishTime, double marginLengths) {
            this.horseIndex = horseIndex;
            this.position = position;
            this.finishTime = finishTime;
            this.marginLengths = marginLengths;
        }
    }

    // ============================================================
    // 内部状態
    // ============================================================

    private static final class Runner {
        HorseInput input;
        double vMax;
        double startDelay;
        double distance;
        double speed;
        double time;
        double jitter = 1.0;
        double jitterTimer;
        double fadeStartDistance;
        double fadeFloor;
        double kickMax;
        double earlyPace;
        boolean blocked;   // 差し・追込が進路を失うトラブル
        boolean kakaru;    // 逃げ馬がかかる（行きたがる）トラブル
        boolean finished;
        double finishTime;
    }

    private final List<Runner> runners = new ArrayList<>();
    private final double raceDistance;
    private final Random random;
    private double elapsed;
    private boolean finished;

    /**
     * @param horses        出走馬（馬番順）
     * @param raceDistance  レース距離（m）: 1200 / 1600 / 2000 / 2400
     * @param goingSoftness 馬場状態（0=良 / 1=稍重 / 2=重 / 3=不良）
     * @param random        乱数
     */
    public RaceSimulation(List<HorseInput> horses, int raceDistance, int goingSoftness, Random random) {
        this.raceDistance = raceDistance;
        this.random = random;
        int raceBand = distanceBand(raceDistance);
        for (HorseInput h : horses) {
            Runner r = new Runner();
            r.input = h;

            // --- 適性倍率 ---
            double aptitude = 1.0;
            int distDiff = Math.abs(h.preferredDistanceBand - raceBand);
            aptitude -= 0.011 * distDiff;                       // 距離が合わないほど割引
            int softDiff = Math.abs(h.preferredSoftness - goingSoftness);
            aptitude -= 0.007 * softDiff;                       // 馬場が合わないほど割引

            // --- 調子（当日のコンディション）: 気性が高いほどブレが小さい ---
            double condRange = CONDITION_RANGE - h.temperament * 0.00013;
            double condition = 1.0 + (random.nextDouble() * 2.0 - 1.0) * condRange;

            // --- フォームノイズ（個体ごとの出来のブレ） ---
            double form = 1.0 + random.nextGaussian() * FORM_NOISE_SIGMA;

            // --- 大穴の激走（低確率で覚醒） ---
            if (random.nextDouble() < BREAKOUT_CHANCE) {
                form *= 1.028 + random.nextDouble() * 0.014;
            }

            double base = 15.0 + (h.speed - 70) * 0.030;
            r.vMax = base * aptitude * condition * form * PACE_FACTOR;

            // --- スタート: 気性が低いと出遅れやすい ---
            r.startDelay = random.nextDouble() * 0.25;
            double badStartChance = (100 - h.temperament) * 0.0022;
            if (random.nextDouble() < badStartChance) {
                r.startDelay += 0.5 + random.nextDouble() * 0.6;
            }

            // --- スタミナ: 終盤の失速（フェード） ---
            double fadeLength = 320.0 + h.stamina * 4.2;
            r.fadeStartDistance = Math.max(200.0, raceDistance - fadeLength);
            double floor = 0.865 + h.stamina * 0.0011;
            double styleFadeMult = switch (h.style) {
                case NIGE -> 1.38;
                case SENKO -> 1.10;
                case SASHI -> 0.90;
                case OIKOMI -> 0.75;
            };
            r.fadeFloor = 1.0 - (1.0 - floor) * styleFadeMult;

            // --- 末脚: 直線400mの伸び。スタミナが残っているほど効く ---
            // 脚質補正: 差し・追込は末脚が武器なので効きが大きく、逃げは小さい。
            // 序盤に温存した分をここで取り返す設計（脚質間で総合成績が偏らないように）。
            double staminaFactor = 0.45 + 0.55 * (h.stamina / 100.0);
            double styleKickMult = switch (h.style) {
                case NIGE -> 0.80;
                case SENKO -> 1.00;
                case SASHI -> 1.35;
                case OIKOMI -> 1.70;
            };
            r.kickMax = (h.kick - 65) * 0.0008 * staminaFactor * styleKickMult;

            // --- 脚質による序盤ペース ---
            // 差は小さく抑える。大きくすると「前に行った者勝ち」になり脚質バランスが崩れる。
            // 位置取りの差（見た目と展開）はこの範囲でも十分に出る。
            r.earlyPace = switch (h.style) {
                case NIGE -> 1.002;
                case SENKO -> 1.000;
                case SASHI -> 0.994;
                case OIKOMI -> 0.988;
            };

            // --- 展開トラブル ---
            if ((h.style == RunningStyle.SASHI || h.style == RunningStyle.OIKOMI)
                    && random.nextDouble() < 0.12) {
                r.blocked = true; // 直線で進路がなかなか開かない
            }
            if (h.style == RunningStyle.NIGE && h.temperament < 55
                    && random.nextDouble() < (55 - h.temperament) * 0.01) {
                r.kakaru = true; // かかって序盤に脚を使いすぎる
                r.earlyPace = 1.012;
                r.fadeFloor -= 0.02;
            }

            runners.add(r);
        }
    }

    /** 距離（m）→ 距離バンド（0-3）。 */
    public static int distanceBand(int distance) {
        if (distance <= 1400) return 0;
        if (distance <= 1800) return 1;
        if (distance <= 2200) return 2;
        return 3;
    }

    /**
     * シミュレーションを dt 秒進める。
     *
     * @return 全頭がゴールしたら true
     */
    public boolean step(double dt) {
        if (finished) {
            return true;
        }
        elapsed += dt;
        boolean allFinished = true;
        for (Runner r : runners) {
            if (r.finished) {
                continue;
            }
            allFinished = false;
            r.time += dt;

            if (r.startDelay > 0) {
                r.startDelay -= dt;
                continue;
            }

            // ジッター（展開の細かいブレ）を1秒ごとに更新
            r.jitterTimer += dt;
            if (r.jitterTimer >= 1.0) {
                r.jitterTimer = 0;
                double j = 1.0 + random.nextGaussian() * 0.0035;
                r.jitter = Math.max(0.99, Math.min(1.01, j));
            }

            double target = targetSpeed(r);
            // 加速（脚質で少しだけ差をつける）。ペース倍率に合わせて一律にスケールする
            double accel = ((r.input.style == RunningStyle.NIGE) ? 7.0 : 5.0) * PACE_FACTOR;
            if (r.speed < target) {
                r.speed = Math.min(target, r.speed + accel * dt);
            } else {
                r.speed = Math.max(target, r.speed - accel * dt);
            }

            r.distance += r.speed * dt;
            if (r.distance >= raceDistance) {
                // ゴールラインを越えた分を差し戻して正確なタイムにする
                double overshoot = r.distance - raceDistance;
                r.finishTime = r.time - (r.speed > 0 ? overshoot / r.speed : 0);
                r.finished = true;
                r.distance = raceDistance;
            }
        }
        if (allFinished || runners.stream().allMatch(r -> r.finished)) {
            finished = true;
        }
        return finished;
    }

    /** 現在の目標速度（m/s）を計算する。 */
    private double targetSpeed(Runner r) {
        double factor;
        double kickZoneStart = raceDistance - KICK_ZONE_METERS;
        if (r.distance < kickZoneStart) {
            factor = r.earlyPace;
        } else {
            // 直線: ペース係数は1.0へ寄せ、末脚ボーナスを加える
            double kickProgress = (r.distance - kickZoneStart) / KICK_ZONE_METERS;
            factor = 1.0 + r.kickMax * kickProgress;
            if (r.blocked) {
                factor *= 0.985;
            }
        }
        // フェード（スタミナ切れ）
        if (r.distance > r.fadeStartDistance) {
            double fadeProgress = (r.distance - r.fadeStartDistance)
                    / Math.max(1.0, raceDistance - r.fadeStartDistance);
            double fadeFactor = 1.0 - (1.0 - r.fadeFloor) * fadeProgress;
            factor *= fadeFactor;
        }
        return r.vMax * factor * r.jitter;
    }

    public boolean isFinished() {
        return finished;
    }

    /** 経過時間（秒）。 */
    public double getElapsed() {
        return elapsed;
    }

    /** 馬番（0始まり）→ 現在の走行距離（m）。エンティティ配置用。 */
    public double getDistance(int horseIndex) {
        return runners.get(horseIndex).distance;
    }

    /** 馬番（0始まり）→ 現在速度（m/s）。 */
    public double getSpeed(int horseIndex) {
        return runners.get(horseIndex).speed;
    }

    /** 馬番（0始まり）→ スタート遅延中かどうか。 */
    public boolean isWaitingStart(int horseIndex) {
        return runners.get(horseIndex).startDelay > 0;
    }

    /**
     * 結果を返す（全頭ゴール後）。着順・走破タイム・着差（馬身、前走馬との差）を含む。
     * ゴールしていない馬がいる場合は、現時点の距離順で暫定結果を返す。
     */
    public List<Result> getResults() {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < runners.size(); i++) {
            order.add(i);
        }
        order.sort(Comparator
                .comparingDouble((Integer i) -> runners.get(i).finished ? runners.get(i).finishTime : Double.MAX_VALUE)
                .thenComparingDouble(i -> -runners.get(i).distance));

        List<Result> results = new ArrayList<>();
        double winnerTime = runners.get(order.get(0)).finishTime;
        for (int pos = 0; pos < order.size(); pos++) {
            int idx = order.get(pos);
            Runner r = runners.get(idx);
            double margin;
            if (pos == 0) {
                margin = 0;
            } else {
                Runner prev = runners.get(order.get(pos - 1));
                if (r.finished && prev.finished) {
                    double timeDiff = r.finishTime - prev.finishTime;
                    margin = (timeDiff * Math.max(8.0, prevSpeedEstimate(prev))) / HORSE_LENGTH_METERS;
                } else {
                    margin = (prev.distance - r.distance) / HORSE_LENGTH_METERS;
                }
            }
            double t = r.finished ? r.finishTime : winnerTime;
            results.add(new Result(idx, pos + 1, t, Math.max(0, margin)));
        }
        return results;
    }

    private double prevSpeedEstimate(Runner r) {
        return r.speed > 0 ? r.speed : r.vMax;
    }

    /**
     * 着差（馬身）の表示文字列。実競馬の表記（クビ・ハナ・アタマ等）に寄せる。
     */
    public static String formatMargin(double lengths) {
        if (lengths <= 0) return "";
        if (lengths < 0.08) return "ハナ";
        if (lengths < 0.2) return "クビ";
        if (lengths < 0.45) return "アタマ";
        if (lengths < 0.75) return "1/2";
        if (lengths < 1.25) return "1";
        if (lengths < 1.75) return "1 1/2";
        if (lengths < 2.25) return "2";
        if (lengths < 2.75) return "2 1/2";
        if (lengths < 3.25) return "3";
        if (lengths < 3.75) return "3 1/2";
        if (lengths < 4.5) return "4";
        if (lengths < 5.5) return "5";
        if (lengths < 6.5) return "6";
        if (lengths < 7.5) return "7";
        if (lengths < 8.5) return "8";
        if (lengths < 9.5) return "9";
        if (lengths < 10.5) return "10";
        return "大差";
    }

    /** 走破タイムの表示（分:秒.小数）。 */
    public static String formatTime(double seconds) {
        int min = (int) (seconds / 60);
        double sec = seconds - min * 60;
        if (min > 0) {
            return String.format("%d:%04.1f", min, sec);
        }
        return String.format("%.1f", sec);
    }
}
