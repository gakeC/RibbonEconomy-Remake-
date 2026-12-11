package io.github.ilongake.ribboneconomy.feature.horserace;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.Random;

/**
 * 自動レースのスケジューラ。
 * 有効化されている間、ランダムな条件のレースを自動で
 * 「作成 → 馬券販売（{@link #BETTING_SECONDS}秒）→ 発走 → 結果確定」まで進め、
 * 次のレースを周期的に開催する。自動化は {@link RaceManager} の
 * createRace / openBetting / startRace をタイマーから呼ぶ層として実装し、
 * 手動フロー・賭け・払戻・スタート演出には一切手を入れない。
 *
 * <p>サイクルの時間配分（基準は1周 {@link #CYCLE_SECONDS}秒）:</p>
 * <ul>
 *   <li>販売開始は「前の周の販売開始から CYCLE_SECONDS 秒後」が目安</li>
 *   <li>ただし前のレースが終わっていない場合は、終了から
 *       {@link #AFTER_FINISH_DELAY_SECONDS} 秒あけて次を始める</li>
 *   <li>手動レースが販売中・開催中の間は新しいレースを作らず待機する</li>
 *   <li>締切 {@link #CLOSING_NOTICE_SECONDS} 秒前には全体へ予告を出す</li>
 * </ul>
 *
 * <p>on/off・連番カウンタ・進行中レースIDは keiba-data.yml の auto 節に
 * 永続化される（保存・読込は {@link RaceManager} が担う）。
 * ON のままサーバーが再起動した場合はサイクルを再開し、
 * 販売中だった自動レースは販売時間を最初から数え直して引き継ぐ。</p>
 *
 * <p>レース名は本物の競馬らしく、単語プール×接尾辞の組み合わせで
 * ランダムに付ける（例：「ムーンライトステークス」「リボン杯」「サクラ記念」）。
 * 連番カウンタは開催回数の記録として永続化を続けるが、レース名には使わない。</p>
 */
public class AutoRaceScheduler {

    // ============================================================
    // 調整定数（自動レースの時間配分とランダム範囲はここだけ変えればよい）
    // ============================================================

    /** 1周の基準間隔（秒）。前の周の販売開始からこの秒数後が次の販売開始の目安。 */
    public static final long CYCLE_SECONDS = 300;
    /** 馬券の販売時間（秒）。 */
    public static final long BETTING_SECONDS = 120;
    /** 販売締切の何秒前に全体予告を出すか。 */
    public static final long CLOSING_NOTICE_SECONDS = 30;
    /** 前のレース終了後、次の販売開始まで最低あける間隔（秒）。 */
    public static final long AFTER_FINISH_DELAY_SECONDS = 30;
    /** 自動レースの出走頭数の下限。 */
    public static final int MIN_FIELD_SIZE = 8;
    /** 自動レースの出走頭数の上限。 */
    public static final int MAX_FIELD_SIZE = 10;
    /** 状態チェックの周期（tick）。20tick = 1秒。 */
    private static final long CHECK_INTERVAL_TICKS = 20L;

    /** 自動レース名の単語プール（サーバー・柑橘・競馬らしい言葉を中心に）。 */
    private static final String[] NAME_WORDS = {
            "リボン", "シトラス", "オレンジ", "レモン", "ライム", "グレープフルーツ",
            "ムーンライト", "サンライズ", "スターライト", "スカイ", "オーシャン",
            "サクラ", "ルビー", "サファイア", "エメラルド", "クリスタル", "ダイヤモンド",
            "ドリーム", "ハーモニー", "メロディー", "ウィンド", "リバー", "フォレスト",
            "ゴールデン", "シルバー", "プラチナ", "オーロラ", "コメット", "フェニックス"
    };

    /** 自動レース名の接尾辞。 */
    private static final String[] NAME_SUFFIXES = {
            "杯", "ステークス", "記念", "特別", "賞", "ハンデキャップ"
    };

    /** スケジューラの内部フェーズ。 */
    private enum Phase {
        /** 進行中の自動レースなし。次周の開始待ち */
        IDLE,
        /** 自動レースの馬券販売中（締切カウントダウン中） */
        BETTING,
        /** 自動レースが発走済み。結果確定（または中止）待ち */
        RUNNING
    }

    private final JavaPlugin plugin;
    private final RaceManager raceManager;
    private final Random random = new Random();

    private BukkitTask task;
    private boolean enabled;
    private int raceCounter;
    private String currentRaceId;
    private Phase phase = Phase.IDLE;

    /** この周の販売開始時刻（ミリ秒）。次周の開始目安の計算に使う。 */
    private long cycleStartMillis;
    /** この周の販売締切時刻（ミリ秒）。 */
    private long bettingDeadlineMillis;
    /** 次周の販売を開始してよい最早時刻（ミリ秒）。0なら即時可。 */
    private long nextStartAtMillis;
    private boolean closingNoticeSent;
    private boolean startFailureWarned;

    public AutoRaceScheduler(JavaPlugin plugin, RaceManager raceManager) {
        this.plugin = plugin;
        this.raceManager = raceManager;
        // 永続化済みの状態を引き継ぐ（RaceManager の load は構築時に完了している）
        this.enabled = raceManager.isAutoEnabled();
        this.raceCounter = raceManager.getAutoRaceCounter();
        this.currentRaceId = raceManager.getAutoCurrentRaceId();
        resumeCurrentRace();
    }

    // ============================================================
    // 起動・停止
    // ============================================================

    /** 周期チェックを開始する（HorseRaceFeature の bootstrap から呼ぶ）。 */
    public void start() {
        if (task != null) {
            return;
        }
        task = new BukkitRunnable() {
            @Override
            public void run() {
                tick();
            }
        }.runTaskTimer(plugin, CHECK_INTERVAL_TICKS, CHECK_INTERVAL_TICKS);
    }

    /** 周期チェックを止める（プラグイン shutdown 時）。進行中レース自体は止めない。 */
    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    // ============================================================
    // on / off
    // ============================================================

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * 自動レースの on/off を切り替えて永続化する。
     * off にしても進行中の自動レースはその周の終わりまで進める
     * （新しい周は始まらない）。
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        raceManager.setAutoEnabled(enabled);
        if (enabled) {
            // 再開時は次周の開始目安をリセットし、条件が整い次第すぐ始める
            nextStartAtMillis = 0;
        }
        raceManager.save();
    }

    /** 進行中の自動レース（なければ null）。コマンドの状態表示用。 */
    public Race getCurrentRace() {
        return currentRaceId == null ? null : raceManager.getRace(currentRaceId);
    }

    /** これまでに開催した自動レースの連番（次は +1）。状態表示用。 */
    public int getRaceCounter() {
        return raceCounter;
    }

    // ============================================================
    // 状態機械（1秒ごとのチェック）
    // ============================================================

    private void tick() {
        long now = System.currentTimeMillis();
        if (currentRaceId != null) {
            Race race = raceManager.getRace(currentRaceId);
            if (race == null) {
                // データから消えている異常系。周を破棄して立て直す
                finishCycle(now);
                return;
            }
            switch (phase) {
                case BETTING -> tickBetting(race, now);
                case RUNNING -> {
                    if (race.getState() == Race.State.FINISHED
                            || race.getState() == Race.State.CANCELLED) {
                        finishCycle(now);
                    }
                }
                case IDLE -> finishCycle(now); // ありえない組み合わせの安全側処理
            }
            return;
        }
        if (!enabled) {
            return;
        }
        if (now < nextStartAtMillis) {
            return;
        }
        if (hasBlockingRace()) {
            // 手動レースが販売中・開催中の間は作らず待機する
            return;
        }
        startCycle(now);
    }

    /** 販売中フェーズ：締切予告と、締切時刻での自動発走。 */
    private void tickBetting(Race race, long now) {
        Race.State state = race.getState();
        if (state == Race.State.RUNNING) {
            // 管理者が手動で先に発走させた場合はそのまま追随する
            phase = Phase.RUNNING;
            return;
        }
        if (state != Race.State.BETTING) {
            // FINISHED / CANCELLED / ENTRY など想定外の遷移は周の終了として扱う
            finishCycle(now);
            return;
        }
        if (!closingNoticeSent
                && now >= bettingDeadlineMillis - CLOSING_NOTICE_SECONDS * 1000L) {
            closingNoticeSent = true;
            Bukkit.broadcastMessage("§6[競馬] §e" + race.getName()
                    + "§f の馬券販売はあと " + CLOSING_NOTICE_SECONDS + " 秒で締め切ります！");
        }
        if (now < bettingDeadlineMillis) {
            return;
        }
        if (isOtherRaceRunning(race)) {
            // 他のレースが開催中は発走を遅らせる（レースを重ねない）。
            // 販売は締切時刻を過ぎても発走までは受け付ける形になる
            return;
        }
        if (raceManager.startRace(race)) {
            phase = Phase.RUNNING;
        } else if (!startFailureWarned) {
            // コース未設定など。締切を過ぎたまま毎秒リトライし、警告は周に1回だけ
            startFailureWarned = true;
            plugin.getLogger().warning("自動レース " + race.getName()
                    + " を発走できません（コース未設定の可能性）。設定が整い次第、自動で発走します");
        }
    }

    /** 1周を開始する：ランダム条件でレースを作成し、販売を開始する。 */
    private void startCycle(long now) {
        int distance = RaceManager.DISTANCES[random.nextInt(RaceManager.DISTANCES.length)];
        RaceGrade[] grades = RaceGrade.values();
        RaceGrade grade = grades[random.nextInt(grades.length)];
        int fieldSize = MIN_FIELD_SIZE
                + random.nextInt(MAX_FIELD_SIZE - MIN_FIELD_SIZE + 1);

        raceCounter++;
        String name = generateRaceName();
        Race race = raceManager.createRace(name, distance, grade, fieldSize);
        if (race == null) {
            // 距離は DISTANCES から選んでいるため通常は起きない
            raceCounter--;
            plugin.getLogger().warning("自動レースの作成に失敗しました");
            return;
        }
        currentRaceId = race.getId();
        cycleStartMillis = now;
        bettingDeadlineMillis = now + BETTING_SECONDS * 1000L;
        closingNoticeSent = false;
        startFailureWarned = false;
        phase = Phase.BETTING;
        // 連番と進行中レースIDを永続化してから販売開始する
        // （openBetting の save で auto 節ごと書き出される）
        raceManager.setAutoRaceCounter(raceCounter);
        raceManager.setAutoCurrentRaceId(currentRaceId);
        if (!raceManager.openBetting(race)) {
            plugin.getLogger().warning("自動レース " + name + " の販売開始に失敗しました");
            finishCycle(now);
        }
    }

    /** 1周の終了処理：次周の開始目安を決め、進行中レースを手放す。 */
    private void finishCycle(long now) {
        long byCycle = cycleStartMillis + CYCLE_SECONDS * 1000L;
        long byFinish = now + AFTER_FINISH_DELAY_SECONDS * 1000L;
        nextStartAtMillis = Math.max(byCycle, byFinish);
        currentRaceId = null;
        phase = Phase.IDLE;
        raceManager.setAutoCurrentRaceId(null);
        raceManager.save();
    }

    // ============================================================
    // 補助
    // ============================================================

    /** レース名をランダム生成する（単語プール×接尾辞。重複回避はしない）。 */
    private String generateRaceName() {
        return NAME_WORDS[random.nextInt(NAME_WORDS.length)]
                + NAME_SUFFIXES[random.nextInt(NAME_SUFFIXES.length)];
    }

    /** 販売中・開催中のレースが1つでもあるか（自動・手動を問わない）。 */
    private boolean hasBlockingRace() {
        for (Race race : raceManager.getRaces()) {
            if (race.getState() == Race.State.BETTING
                    || race.getState() == Race.State.RUNNING) {
                return true;
            }
        }
        return false;
    }

    /** 自分以外のレースが開催中か。 */
    private boolean isOtherRaceRunning(Race self) {
        for (Race race : raceManager.getRaces()) {
            if (!race.getId().equals(self.getId())
                    && race.getState() == Race.State.RUNNING) {
                return true;
            }
        }
        return false;
    }

    /**
     * 再起動時の復帰。永続化された進行中レースIDがあり、そのレースが
     * 販売中なら販売時間を最初から数え直して引き継ぐ。
     * それ以外（終了・中止・消滅）の場合は記録を破棄する。
     * 開催中だったレースは RaceManager の load 時点で中止扱いになっている。
     */
    private void resumeCurrentRace() {
        if (currentRaceId == null) {
            phase = Phase.IDLE;
            return;
        }
        Race race = raceManager.getRace(currentRaceId);
        if (race != null && race.getState() == Race.State.BETTING) {
            long now = System.currentTimeMillis();
            cycleStartMillis = now;
            bettingDeadlineMillis = now + BETTING_SECONDS * 1000L;
            closingNoticeSent = false;
            startFailureWarned = false;
            phase = Phase.BETTING;
            plugin.getLogger().info("自動レース " + race.getName()
                    + " の販売を再開しました（販売時間は最初から数え直します）");
        } else {
            currentRaceId = null;
            phase = Phase.IDLE;
            raceManager.setAutoCurrentRaceId(null);
        }
    }
}
