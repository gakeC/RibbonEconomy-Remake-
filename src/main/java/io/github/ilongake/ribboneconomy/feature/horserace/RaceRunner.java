package io.github.ilongake.ribboneconomy.feature.horserace;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Display;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * 実物の馬エンティティをコース上で走らせる実行クラス。
 * 計算は {@link RaceSimulation} が持ち、ここは「表示」と進行管理に専念する。
 *
 * <p>発走は {@link #start()} から始まるスタート演出を経る：</p>
 * <ol>
 *   <li><b>整列</b>：馬が馬番の奇数→偶数の順（1,3,5,…,2,4,6,…）に1頭ずつ、
 *       スタート位置の少し後ろに出現し、短い距離を前に進んで自分の
 *       スタート位置に収まる（ゲートに入るイメージ）。全頭そろうまで合計約10秒</li>
 *   <li><b>ファンファーレ→カウントダウン</b>：全頭そろったらファンファーレ
 *       （{@link #START_MUSIC_SOUND_NAME}、リソースパックのカスタムサウンド）を
 *       購入者だけに流し、最後まで流し切ってから、購入者へ Title で
 *       3・2・1（1秒間隔）を見せて発走する。カウントダウン数字は
 *       大型スクリーンにも中央表示される（{@link #getCountdownNumber()}）</li>
 *   <li><b>発走</b>：シミュレーション開始。「発走！」の実況はこの時点で
 *       購入者のチャットに流れ、実況として記録もされる</li>
 * </ol>
 *
 * <p>1 tick ごとにシミュレーションを 0.1 秒進める（実時間の2倍速）。
 * 2000m のレースで約46秒かかる計算
 * （レース自体の速さは {@link RaceSimulation#PACE_FACTOR} で調整する）。</p>
 *
 * <p>ゴールした馬は実競馬のようにその場で消えず、最終区間の直線方向へ
 * しばらく駆け抜けてから減速・停止し、少し置いてから消える（駆け抜け演出）。
 * 着順と払戻はゴール到達時点で確定し、駆け抜けは結果に影響しない。
 * 駆け抜けは馬ごとに独立しているため、他の馬がまだ走っている間も混在できる。</p>
 *
 * <p>各馬には馬番ゼッケン（{@link TextDisplay}）を passenger として付け、
 * 頭上に大きな番号プレートを表示する。背景色は {@link HorsePalette} の
 * 馬番パレットと一致させる。ゼッケンは {@link #plates} で明示的に追跡し、
 * 馬の消滅経路（駆け抜け後の個別消滅・一括除去）すべてで一緒に除去する。</p>
 */
public class RaceRunner {

    /** 1 tick で進めるシミュレーション時間（秒）。 */
    private static final double SIM_DT = 0.1;
    /** 安全上限（tick数）。これを超えたら現時点の順位で確定する。 */
    private static final int MAX_TICKS = 20 * 60 * 5;

    /**
     * 駆け抜けの減速度（m/s²、シミュレーション時間基準）。
     * ペース倍率に比例させることで、ペースを上げても駆け抜け距離がほぼ変わらず、
     * 演出が自然に追随する。
     */
    private static final double RUNOUT_DECEL = 2.2 * RaceSimulation.PACE_FACTOR;
    /** この速度（m/s）以下になったら駆け抜けを終えて静止する。ペース倍率でスケールする。 */
    private static final double RUNOUT_STOP_SPEED = 1.8 * RaceSimulation.PACE_FACTOR;
    /** 駆け抜け開始時の最低速度（m/s）。ゴール速度がこれ未満でも最低限は駆け抜ける。ペース倍率でスケールする。 */
    private static final double RUNOUT_MIN_START_SPEED = 6.0 * RaceSimulation.PACE_FACTOR;
    /** 停止してから消えるまでの tick 数。 */
    private static final int RUNOUT_FADE_TICKS = 15;
    /** 結果確定後の駆け抜け全体の安全上限（tick）。 */
    private static final int RUNOUT_MAX_TICKS = 20 * 6;

    /** ゼッケン（TextDisplay）の拡大率。数字が遠くからでも読める大きさにする。 */
    private static final float PLATE_SCALE = 4.0f;
    /** ゼッケンを passenger の取り付け位置から頭上へ持ち上げる量（ブロック）。 */
    private static final float PLATE_LIFT = 1.5f;

    // ============================================================
    // スタート演出（整列→曲→カウントダウン）の調整値
    // ============================================================

    /** 整列フェーズ全体の長さ（tick）。20tick=1秒なので 200tick=約10秒。 */
    private static final int LINEUP_TOTAL_TICKS = 200;
    /** 整列時、馬がスタート位置の何ブロック後ろに出現するか。 */
    private static final double WALK_BACK_DISTANCE = 3.5;
    /** 整列時の前進にかける tick 数（12tick=0.6秒）。出現間隔以下に収まる長さ。 */
    private static final int WALK_TICKS = 12;
    /** カウントダウン全体の長さ（tick）。60tick=3秒（3・2・1を1秒ずつ）。 */
    private static final int COUNTDOWN_TICKS = 60;
    /**
     * スタート演出で流すファンファーレのカスタムサウンド名。
     * リソースパック ribbon-race-music-pack の sounds.json で定義した
     * サウンドイベント（中身は assets/ribbon/sounds/race_fanfare.ogg）。
     * 曲を差し替える場合はこの名前と {@link #FANFARE_DURATION_TICKS} を一緒に直すこと。
     * パックを適用していないプレイヤーには何も聞こえない。
     */
    public static final String START_MUSIC_SOUND_NAME = "ribbon:race_fanfare";
    /** ファンファーレの再生カテゴリ（sounds.json の category: record に対応）。 */
    private static final SoundCategory START_MUSIC_CATEGORY = SoundCategory.RECORDS;
    /**
     * ファンファーレの長さ（tick）。現在の曲は約8.9秒 ≒ 178tick。
     * 整列完了後、ファンファーレを最後まで流し切ってからカウントダウンを
     * 始めるための待ち時間。曲を差し替えたら、長さ（秒）×20 に合わせて直すこと。
     */
    public static final int FANFARE_DURATION_TICKS = 178;
    /** ファンファーレを購入者本人の位置で流すときの音量。 */
    private static final float MUSIC_VOLUME = 1.0f;

    /** スタート演出のフェーズ。 */
    private enum Phase {
        /** 馬が1頭ずつ出現してスタート位置に収まっている途中。 */
        LINEUP,
        /** 全頭そろい、ファンファーレを流している最中（カウントダウンはまだ）。 */
        FANFARE,
        /** ファンファーレを流し切り、カウントダウンの最中。 */
        COUNTDOWN,
        /** 発走済み（シミュレーション進行中）。 */
        RACING
    }

    private final JavaPlugin plugin;
    private final RaceManager raceManager;
    private final CourseManager courseManager;
    private final Race race;
    private final RaceSimulation simulation;
    /** 馬エンティティ（馬番index順。整列で出現するまでは null）。 */
    private final List<Horse> entities = new ArrayList<>();
    /** 馬番ゼッケン（{@link #entities} と同じ index で対応する）。 */
    private final List<TextDisplay> plates = new ArrayList<>();
    private final double[] lateralOffsets;

    // 駆け抜け演出の馬ごとの状態
    private final boolean[] goalReached;
    private final double[] runOutDist;
    private final double[] runOutSpeed;
    private final int[] fadeTicks;      // -1 = 駆け抜け中 / 0以上 = 停止後の経過tick
    private final boolean[] runOutDone;

    // スタート演出の状態
    private Phase phase = Phase.LINEUP;
    private BukkitTask preRaceTask;
    private List<Integer> spawnOrder = new ArrayList<>(); // 出現順（馬番indexの列）
    private int spawnIndex;             // 次に出現させる spawnOrder 上の位置
    private int spawnIntervalTicks;     // 1頭ごとの出現間隔（tick）
    private int lineupTicks;            // 整列フェーズの経過tick
    private final Location[] walkFrom;  // 出現位置（スタート位置の後方）
    private final Location[] gatePos;   // スタート位置
    private final int[] walkElapsed;    // 前進の経過tick（-1 = 未出現）
    private int fanfareTicksLeft;       // ファンファーレの残りtick
    private int countdownTicksLeft;     // カウントダウンの残りtick
    private int lastCountdownShown;     // 直近に Title 表示した数字
    private final Set<UUID> musicAudience = new HashSet<>();
    private boolean musicPlaying;

    private BukkitTask task;
    private int ticks;
    private int runOutTicks;
    private boolean announcedHalf;
    private boolean announcedFinal;
    private boolean resultsSettled;
    private boolean done;

    public RaceRunner(JavaPlugin plugin, RaceManager raceManager, CourseManager courseManager, Race race) {
        this.plugin = plugin;
        this.raceManager = raceManager;
        this.courseManager = courseManager;
        this.race = race;
        this.simulation = new RaceSimulation(
                race.toInputs(), race.getDistance(), race.getGoingSoftness(), new Random());
        int n = race.getEntries().size();
        this.lateralOffsets = new double[n];
        for (int i = 0; i < n; i++) {
            lateralOffsets[i] = (i - (n - 1) / 2.0) * 1.3;
            entities.add(null);
            plates.add(null);
        }
        this.goalReached = new boolean[n];
        this.runOutDist = new double[n];
        this.runOutSpeed = new double[n];
        this.fadeTicks = new int[n];
        java.util.Arrays.fill(this.fadeTicks, -1);
        this.runOutDone = new boolean[n];
        this.walkFrom = new Location[n];
        this.gatePos = new Location[n];
        this.walkElapsed = new int[n];
        java.util.Arrays.fill(this.walkElapsed, -1);
    }

    /**
     * 各馬の進行率（馬番順、0.0〜1.0超）。
     * ゴールした馬は駆け抜け分を含むため 1.0 を超えることがある。
     * 整列・カウントダウン中はシミュレーションが進んでいないため全頭 0.0。
     * 観戦表示（KeibaGUI の WATCH 画面）やサイドバー・スクリーンが使う。
     */
    public double[] getFractions() {
        int n = race.getEntries().size();
        double[] fractions = new double[n];
        for (int i = 0; i < n; i++) {
            double dist = goalReached[i]
                    ? race.getDistance() + runOutDist[i]
                    : simulation.getDistance(i);
            fractions[i] = dist / race.getDistance();
        }
        return fractions;
    }

    /**
     * 各馬の現在速度（m/s、馬番順）。ゴール済みの馬は駆け抜け速度を返す。
     * 大型スクリーンの速度表示（km/h換算は表示側）用。
     */
    public double[] getSpeeds() {
        int n = race.getEntries().size();
        double[] speeds = new double[n];
        for (int i = 0; i < n; i++) {
            speeds[i] = goalReached[i] ? runOutSpeed[i] : simulation.getSpeed(i);
        }
        return speeds;
    }

    /** スタート演出の途中（整列／ファンファーレ／カウントダウン）かどうか。 */
    public boolean isPreRace() {
        return phase != Phase.RACING;
    }

    /**
     * カウントダウン中の数字（3・2・1）。カウントダウン中でなければ 0。
     * 大型スクリーンの中央表示用。
     */
    public int getCountdownNumber() {
        if (phase != Phase.COUNTDOWN) {
            return 0;
        }
        return Math.max(1, (countdownTicksLeft + 19) / 20);
    }

    // ============================================================
    // スタート演出（整列→曲→カウントダウン→発走）
    // ============================================================

    /**
     * スタート演出を開始する。馬券販売の締切と状態遷移（RUNNING）は
     * {@link RaceManager#startRace} 側で済んでいる前提。
     * 整列→ファンファーレ→カウントダウンを経て、内部で発走（シミュレーション開始）する。
     */
    public void start() {
        int n = race.getEntries().size();
        // 出現順：馬番の奇数（1,3,5,…）→偶数（2,4,6,…）
        spawnOrder = new ArrayList<>();
        for (int num = 1; num <= n; num += 2) {
            spawnOrder.add(num - 1);
        }
        for (int num = 2; num <= n; num += 2) {
            spawnOrder.add(num - 1);
        }
        // 出現間隔：最後の1頭の前進まで含めて合計が約 LINEUP_TOTAL_TICKS になるよう配分
        spawnIntervalTicks = Math.max(4,
                (LINEUP_TOTAL_TICKS - WALK_TICKS) / Math.max(1, n - 1));
        phase = Phase.LINEUP;
        preRaceTask = Bukkit.getScheduler().runTaskTimer(plugin, this::preRaceTick, 1L, 1L);
    }

    /** スタート演出の進行（1tickごと）。整列とカウントダウンを進める。 */
    private void preRaceTick() {
        if (done) {
            return;
        }
        if (phase == Phase.LINEUP) {
            lineupTicks++;
            // 出番が来た馬を出現させる
            while (spawnIndex < spawnOrder.size()
                    && lineupTicks >= spawnIndex * spawnIntervalTicks + 1) {
                spawnOne(spawnOrder.get(spawnIndex));
                spawnIndex++;
            }
            // 出現した馬の前進を進める
            boolean allSettled = spawnIndex >= spawnOrder.size();
            for (int i = 0; i < walkElapsed.length; i++) {
                if (walkElapsed[i] < 0) {
                    allSettled = false; // 未出現
                    continue;
                }
                if (walkElapsed[i] < WALK_TICKS) {
                    walkElapsed[i]++;
                    advanceWalk(i);
                    if (walkElapsed[i] < WALK_TICKS) {
                        allSettled = false;
                    }
                }
            }
            if (allSettled) {
                beginFanfare();
            }
        } else if (phase == Phase.FANFARE) {
            // ファンファーレを最後まで流し切ってからカウントダウンへ
            fanfareTicksLeft--;
            if (fanfareTicksLeft <= 0) {
                beginCountdown();
            }
        } else if (phase == Phase.COUNTDOWN) {
            countdownTicksLeft--;
            int num = getCountdownNumber();
            if (countdownTicksLeft > 0 && num != lastCountdownShown && num >= 1) {
                lastCountdownShown = num;
                showCountdownTitle(num);
            }
            if (countdownTicksLeft <= 0) {
                beginRace();
            }
        }
    }

    /** 馬を1頭、スタート位置の少し後ろに出現させる（前進は preRaceTick が進める）。 */
    private void spawnOne(int index) {
        Location gate = courseManager.pointAt(0, lateralOffsets[index]);
        if (gate == null || gate.getWorld() == null) {
            walkElapsed[index] = WALK_TICKS; // 出現できない馬は整列済みとして扱う
            return;
        }
        Location from = walkStartLocation(gate);
        gatePos[index] = gate;
        walkFrom[index] = from;
        Horse horse = spawnHorseEntity(index, from);
        if (horse != null) {
            entities.set(index, horse);
            plates.set(index, spawnPlate(from, index + 1, horse));
        }
        walkElapsed[index] = 0;
    }

    /**
     * 出現位置（スタート位置からコース進行方向の逆側へ {@link #WALK_BACK_DISTANCE}
     * ブロック下がった地点）。横方向オフセットと標高はスタート位置を引き継ぐ。
     */
    private Location walkStartLocation(Location gate) {
        List<Location> points = courseManager.getPathPoints();
        if (points.size() < 2) {
            return gate.clone();
        }
        Vector dir = points.get(1).clone().subtract(points.get(0)).toVector();
        dir.setY(0);
        if (dir.lengthSquared() <= 0) {
            return gate.clone();
        }
        dir.normalize();
        Location from = gate.clone();
        from.subtract(dir.multiply(WALK_BACK_DISTANCE));
        from.setY(gate.getY());
        return from;
    }

    /** 前進中の馬を、出現位置→スタート位置の補間位置へテレポートする。 */
    private void advanceWalk(int index) {
        Horse horse = entities.get(index);
        Location from = walkFrom[index];
        Location gate = gatePos[index];
        if (horse == null || !horse.isValid() || from == null || gate == null) {
            return;
        }
        double t = Math.min(1.0, walkElapsed[index] / (double) WALK_TICKS);
        Vector pos = from.toVector().add(
                gate.toVector().subtract(from.toVector()).multiply(t));
        Location loc = pos.toLocation(from.getWorld());
        loc.setYaw(gate.getYaw());
        loc.setPitch(0);
        horse.teleport(loc);
        // ゼッケンは passenger なので馬のテレポートに自然に追随する
    }

    /** 全頭そろった：ファンファーレを流し始める（カウントダウンは流し切ってから）。 */
    private void beginFanfare() {
        phase = Phase.FANFARE;
        fanfareTicksLeft = FANFARE_DURATION_TICKS;
        playStartMusic();
    }

    /** ファンファーレ終了：カウントダウンに入る。 */
    private void beginCountdown() {
        phase = Phase.COUNTDOWN;
        countdownTicksLeft = COUNTDOWN_TICKS;
        lastCountdownShown = COUNTDOWN_TICKS / 20;
        showCountdownTitle(lastCountdownShown);
    }

    /** カウントダウン数字を馬券購入者（オンライン）へ Title で見せる。 */
    private void showCountdownTitle(int number) {
        Title title = Title.title(
                Component.text(String.valueOf(number))
                        .color(NamedTextColor.YELLOW)
                        .decorate(TextDecoration.BOLD),
                Component.empty(),
                Title.Times.times(Duration.ZERO, Duration.ofMillis(900), Duration.ofMillis(200)));
        for (Player player : raceManager.getOnlineBettors(race)) {
            player.showTitle(title);
        }
    }

    /**
     * ファンファーレを流し始める。
     * 対象はそのレースの馬券購入者（オンライン）のみで、一人ひとりの位置で
     * 再生する。購入者でないプレイヤーには一切聞こえない。
     * リソースパック未適用の購入者には無音になる。
     */
    private void playStartMusic() {
        for (Player player : raceManager.getOnlineBettors(race)) {
            player.playSound(player.getLocation(), START_MUSIC_SOUND_NAME,
                    START_MUSIC_CATEGORY, MUSIC_VOLUME, 1.0f);
            musicAudience.add(player.getUniqueId());
        }
        musicPlaying = !musicAudience.isEmpty();
    }

    /** 流している曲を止める（結果確定・中止・停止時の後片付け）。 */
    private void stopStartMusic() {
        if (!musicPlaying) {
            return;
        }
        musicPlaying = false;
        for (UUID id : musicAudience) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) {
                player.stopSound(START_MUSIC_SOUND_NAME, START_MUSIC_CATEGORY);
            }
        }
        musicAudience.clear();
    }

    /** カウントダウン終了：発走（シミュレーション開始）。 */
    private void beginRace() {
        phase = Phase.RACING;
        if (preRaceTask != null) {
            preRaceTask.cancel();
            preRaceTask = null;
        }
        // 発走の実況：記録しつつ、購入者のチャットにも流す
        String startCommentary = "§6§l[競馬] " + race.getName() + " §f発走！";
        raceManager.recordCommentary(race, startCommentary);
        raceManager.announceToBettors(race, startCommentary);
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 1L);
    }

    /** 馬エンティティを1頭生成する（見た目・名前・ゼッケン以外の初期化）。 */
    private Horse spawnHorseEntity(int index, Location loc) {
        if (loc == null || loc.getWorld() == null) {
            return null;
        }
        RaceHorse entry = race.getEntries().get(index);
        Horse horse = (Horse) loc.getWorld().spawnEntity(loc, EntityType.HORSE);
        horse.setAdult();
        horse.setTamed(true);
        horse.setAI(false);
        horse.setGravity(false);
        horse.setInvulnerable(true);
        horse.setSilent(true);
        horse.setRemoveWhenFarAway(false);
        horse.setPersistent(false);
        horse.setCustomName("§e" + (index + 1) + " §f" + entry.getName());
        horse.setCustomNameVisible(true);
        // 見た目（毛色 × 模様）を馬データから適用する。レース内で重複なしに割り当て済み
        HorseAppearance appearance = entry.getAppearance();
        if (appearance != null) {
            try {
                horse.setColor(Horse.Color.valueOf(appearance.getCoatColor().name()));
                horse.setStyle(Horse.Style.valueOf(appearance.getCoatStyle().name()));
            } catch (IllegalArgumentException ignored) {
                // 列挙名が一致しない場合はデフォルトの見た目のままにする
            }
        }
        return horse;
    }

    /**
     * 馬番ゼッケン（大きな番号プレート）を生成し、馬の passenger にする。
     * 背景色は {@link HorsePalette} の馬番パレット、文字色は背景の明暗で白／黒を選ぶ。
     * 表示は馬番の数字のみ（馬名は従来どおり馬本体の custom name が担う）。
     */
    private TextDisplay spawnPlate(Location loc, int horseNumber, Horse horse) {
        TextDisplay plate = (TextDisplay) loc.getWorld().spawnEntity(loc, EntityType.TEXT_DISPLAY);
        int rgb = HorsePalette.rgb(horseNumber);
        plate.setBackgroundColor(Color.fromARGB(
                255, (rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF));
        plate.text(Component.text(String.valueOf(horseNumber))
                .color(TextColor.color(HorsePalette.isDark(horseNumber) ? 0xFFFFFF : 0x000000))
                .decorate(TextDecoration.BOLD));
        plate.setBillboard(Display.Billboard.CENTER);
        // 表示距離の倍率（サーバーの entity-tracking-range: displays と掛け合わされて効く）
        plate.setViewRange(4.0f);
        plate.setTransformation(new Transformation(
                new Vector3f(0f, PLATE_LIFT, 0f),
                new AxisAngle4f(),
                new Vector3f(PLATE_SCALE, PLATE_SCALE, PLATE_SCALE),
                new AxisAngle4f()));
        plate.setShadowed(true);
        plate.setPersistent(false);
        horse.addPassenger(plate);
        return plate;
    }

    // ============================================================
    // レース進行
    // ============================================================

    private void tick() {
        if (done) {
            return;
        }
        ticks++;
        simulation.step(SIM_DT);

        updateRunOut();
        updateFade();

        // エンティティを進行率に合わせて配置（ゴール済みは駆け抜け分を加算）
        for (int i = 0; i < entities.size(); i++) {
            Horse horse = entities.get(i);
            if (horse == null || !horse.isValid() || runOutDone[i]) {
                continue;
            }
            double dist = goalReached[i]
                    ? race.getDistance() + runOutDist[i]
                    : simulation.getDistance(i);
            Location loc = courseManager.pointAt(dist / race.getDistance(), lateralOffsets[i]);
            if (loc != null) {
                horse.teleport(loc);
            }
        }

        if (!resultsSettled) {
            announceProgress();
            if (simulation.isFinished() || ticks > MAX_TICKS) {
                settleResults();
            }
        }

        if (resultsSettled) {
            runOutTicks++;
            if (allRunOutFinished() || runOutTicks > RUNOUT_MAX_TICKS) {
                done = true;
                if (task != null) {
                    task.cancel();
                }
                removeEntities();
            }
        }
    }

    /** ゴール到達の検知と、駆け抜け中の減速・距離の積算。 */
    private void updateRunOut() {
        for (int i = 0; i < goalReached.length; i++) {
            if (!goalReached[i]) {
                if (simulation.getDistance(i) >= race.getDistance()) {
                    goalReached[i] = true;
                    runOutSpeed[i] = Math.max(simulation.getSpeed(i), RUNOUT_MIN_START_SPEED);
                } else {
                    continue;
                }
            }
            if (fadeTicks[i] >= 0) {
                continue; // 停止済み（フェード待ち）
            }
            if (runOutSpeed[i] > RUNOUT_STOP_SPEED) {
                runOutSpeed[i] = Math.max(RUNOUT_STOP_SPEED,
                        runOutSpeed[i] - RUNOUT_DECEL * SIM_DT);
                runOutDist[i] += runOutSpeed[i] * SIM_DT;
            } else {
                // 十分に減速したので静止し、フェード待ちに入る
                fadeTicks[i] = 0;
            }
        }
    }

    /** 停止した馬のフェード待ちを進め、時間が来たら個別に消す。 */
    private void updateFade() {
        for (int i = 0; i < fadeTicks.length; i++) {
            if (!goalReached[i] || runOutDone[i] || fadeTicks[i] < 0) {
                continue;
            }
            fadeTicks[i]++;
            if (fadeTicks[i] >= RUNOUT_FADE_TICKS) {
                runOutDone[i] = true;
                if (i < entities.size()) {
                    Horse horse = entities.get(i);
                    if (horse != null && horse.isValid()) {
                        horse.remove();
                    }
                }
                if (i < plates.size()) {
                    TextDisplay plate = plates.get(i);
                    if (plate != null && plate.isValid()) {
                        plate.remove();
                    }
                }
            }
        }
    }

    /** 駆け抜けが必要な馬が全て消えたか（未ゴールの馬は対象外で、一緒に片付ける）。 */
    private boolean allRunOutFinished() {
        for (int i = 0; i < goalReached.length; i++) {
            if (goalReached[i] && !runOutDone[i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * 中間実況（中間地点と最終直線）。
     * RaceManager へ記録しつつ、購入者のチャットにも流す。
     */
    private void announceProgress() {
        int leader = -1;
        double leaderDist = -1;
        for (int i = 0; i < race.getEntries().size(); i++) {
            double d = simulation.getDistance(i);
            if (d > leaderDist) {
                leaderDist = d;
                leader = i;
            }
        }
        if (leader < 0) {
            return;
        }
        String leaderName = (leader + 1) + "番 " + race.getEntries().get(leader).getName();
        double fraction = leaderDist / race.getDistance();
        if (!announcedHalf && fraction >= 0.5) {
            announcedHalf = true;
            String halfCommentary = "§6[競馬実況] §f半分を通過。先頭は §e" + leaderName;
            raceManager.recordCommentary(race, halfCommentary);
            raceManager.announceToBettors(race, halfCommentary);
        }
        if (!announcedFinal && leaderDist >= race.getDistance() - 400) {
            announcedFinal = true;
            String finalCommentary = "§6[競馬実況] §f最後の直線！ 先頭は §e" + leaderName;
            raceManager.recordCommentary(race, finalCommentary);
            raceManager.announceToBettors(race, finalCommentary);
        }
    }

    /** 結果を確定する（着順・払戻）。駆け抜け演出はこの後も続く。 */
    private void settleResults() {
        resultsSettled = true;
        stopStartMusic();
        List<RaceSimulation.Result> results = simulation.getResults();
        raceManager.onRaceFinished(race, results);
    }

    /** 中止時：タスク停止（整列・ファンファーレ・カウントダウン中含む）とエンティティ除去、曲の停止。 */
    public void cancel() {
        done = true;
        if (preRaceTask != null) {
            preRaceTask.cancel();
            preRaceTask = null;
        }
        if (task != null) {
            task.cancel();
        }
        stopStartMusic();
        removeEntities();
    }

    private void removeEntities() {
        // ゼッケンは passenger の自動削除に頼らず、先に明示的に消す
        for (TextDisplay plate : plates) {
            if (plate != null && plate.isValid()) {
                plate.remove();
            }
        }
        plates.clear();
        for (Horse horse : entities) {
            if (horse != null && horse.isValid()) {
                horse.remove();
            }
        }
        entities.clear();
    }
}
