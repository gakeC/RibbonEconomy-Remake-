package io.github.ilongake.ribboneconomy.feature.horserace;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * レースと競走馬ロスターの管理、および keiba-data.yml への永続化。
 * 永続化の方式は既存の DataManager（YAML）と同じ流儀。
 */
public class RaceManager {

    /** 対応するレース距離。 */
    public static final int[] DISTANCES = {1200, 1600, 2000, 2400};
    /** 出走頭数の上限。 */
    public static final int MAX_FIELD = 10;
    /** 出走頭数の下限。 */
    public static final int MIN_FIELD = 4;
    /** ロスター保持上限（古いNPC馬から間引く）。 */
    private static final int MAX_ROSTER = 300;
    /** 結果確定・中止レースの保持上限（古いものから間引く）。 */
    private static final int MAX_FINISHED_RACES = 30;

    private final JavaPlugin plugin;
    private final BettingManager bettingManager;
    private final CourseManager courseManager;
    private final HorseGenerator generator = new HorseGenerator();
    private final Random random = new Random();
    private final File file;

    private final Map<String, RaceHorse> horses = new LinkedHashMap<>();
    private final Map<String, Race> races = new LinkedHashMap<>();
    private final Map<String, RaceRunner> runners = new LinkedHashMap<>();

    /** 発走時に呼ばれるコールバック（サイドバー表示の開始等に使う）。 */
    private Consumer<Race> raceStartListener;

    /** レース中止時に呼ばれるコールバック（サイドバー表示の即時停止等に使う）。 */
    private Consumer<Race> raceCancelListener;

    /** レースID → 最新の実況テキスト（色コード・接頭辞を除いたプレーン文）。実況の記録用（現在は画面表示には使っていない）。 */
    private final Map<String, String> latestCommentary = new HashMap<>();

    // 自動レース（AutoRaceScheduler）の永続化状態。keiba-data.yml の auto 節に保存する。
    // 旧データに auto 節が無ければ無効・0・null が既定値（後方互換）。
    private boolean autoEnabled;
    private int autoRaceCounter;
    private String autoCurrentRaceId;

    public RaceManager(JavaPlugin plugin, BettingManager bettingManager, CourseManager courseManager) {
        this.plugin = plugin;
        this.bettingManager = bettingManager;
        this.courseManager = courseManager;
        this.file = new File(plugin.getDataFolder(), "keiba-data.yml");
        load();
    }

    // ============================================================
    // レース作成・運営
    // ============================================================

    /**
     * レースを作成し、NPC出走馬を生成して登録する（状態: ENTRY）。
     *
     * @return 作成されたレース。距離が不正なら null
     * @throws IllegalArgumentException 出走頭数が上限（{@link #MAX_FIELD}頭）を超えた場合。
     *                                  どの経路からでも上限超えのレースは作られない
     */
    public Race createRace(String name, int distance, RaceGrade grade, int fieldSize) {
        boolean validDistance = false;
        for (int d : DISTANCES) {
            if (d == distance) {
                validDistance = true;
                break;
            }
        }
        if (!validDistance) {
            return null;
        }
        if (fieldSize > MAX_FIELD) {
            throw new IllegalArgumentException(
                    "出走頭数は最大" + MAX_FIELD + "頭までです（指定: " + fieldSize + "頭）");
        }
        fieldSize = Math.max(MIN_FIELD, fieldSize);

        String id = UUID.randomUUID().toString().substring(0, 8);
        Race race = new Race(id, name, distance, grade, rollGoing());
        // 見た目（毛色 × 模様）はレース内で重複なしに割り当てて生成する
        for (RaceHorse horse : generator.generateField(grade, distance, fieldSize, random)) {
            horses.put(horse.getId(), horse);
            race.getEntries().add(horse);
        }
        races.put(id, race);
        trimFinishedRaces();
        trimRoster();
        save();
        return race;
    }

    /** 馬場状態を抽選する（良が多め）。 */
    private int rollGoing() {
        double r = random.nextDouble();
        if (r < 0.50) return 0;
        if (r < 0.75) return 1;
        if (r < 0.90) return 2;
        return 3;
    }

    /** 馬券販売を開始する（ENTRY → BETTING）。 */
    public boolean openBetting(Race race) {
        if (race.getState() != Race.State.ENTRY) {
            return false;
        }
        race.setState(Race.State.BETTING);
        save();
        Bukkit.broadcastMessage("§6[競馬] §e" + race.getName() + "§f の馬券販売を開始しました！"
                + " §7/keiba から購入できます");
        return true;
    }

    /**
     * 発走時コールバックを登録する。
     * 発走のたびに1回だけ呼ばれる（HorseRaceFeature がサイドバー表示の開始をつなぐ）。
     */
    public void setRaceStartListener(Consumer<Race> listener) {
        this.raceStartListener = listener;
    }

    /**
     * レース中止時コールバックを登録する。
     * {@link #cancelRace(Race)} のたびに1回だけ呼ばれる
     * （HorseRaceFeature がサイドバー表示の即時停止をつなぐ）。
     */
    public void setRaceCancelListener(Consumer<Race> listener) {
        this.raceCancelListener = listener;
    }

    /**
     * レースを発走させる。コース未設定なら false。
     * 馬券販売は自動で締め切られる。
     * 発走が成功すると発走時コールバックが1回呼ばれる。
     */
    public boolean startRace(Race race) {
        if (race.getState() != Race.State.ENTRY && race.getState() != Race.State.BETTING) {
            return false;
        }
        if (!courseManager.isReady()) {
            return false;
        }
        race.setState(Race.State.RUNNING);
        save();
        RaceRunner runner = new RaceRunner(plugin, this, courseManager, race);
        runners.put(race.getId(), runner);
        runner.start();
        if (raceStartListener != null) {
            raceStartListener.accept(race);
        }
        return true;
    }

    /**
     * そのレースの馬券購入者のうち、オンラインのプレイヤーを返す。
     * 通知の送信先（{@link #announceToBettors}）やサイドバー表示と同じ対象。
     */
    public List<Player> getOnlineBettors(Race race) {
        List<Player> result = new ArrayList<>();
        for (UUID id : bettingManager.getBettorIds(race.getId())) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) {
                result.add(player);
            }
        }
        return result;
    }

    /** レース中止（発走前・発走中とも）。ベットは全額返金される。 */
    public void cancelRace(Race race) {
        RaceRunner runner = runners.remove(race.getId());
        if (runner != null) {
            runner.cancel();
        }
        race.setState(Race.State.CANCELLED);
        int refunded = bettingManager.refundRace(race);
        save();
        announceToBettors(race, "§6[競馬] §c" + race.getName() + " は中止になりました。"
                + "馬券は全額返金されます（" + refunded + "件）");
        if (raceCancelListener != null) {
            raceCancelListener.accept(race);
        }
    }

    /**
     * そのレースの馬券を買ったプレイヤー（オンラインのみ）にだけメッセージを送る。
     * 中止・返金・的中などの通知と、レース進行の実況（発走・中間・結果）の
     * チャット送信はすべてこれを使う（購入していないプレイヤーには届かない）。
     * ついでに最新メッセージとして記録もする（{@link #recordCommentary} と同じ保持先）。
     */
    public void announceToBettors(Race race, String message) {
        latestCommentary.put(race.getId(), toPlainCommentary(message));
        Set<UUID> bettors = bettingManager.getBettorIds(race.getId());
        for (UUID id : bettors) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) {
                player.sendMessage(message);
            }
        }
    }

    /**
     * レースの実況文（発走・中間実況）を最新の1件だけ記録する
     * （チャットには送らない）。購入者のチャットへの送信は
     * {@link #announceToBettors} が担い、実況箇所（RaceRunner）では
     * 記録と送信の両方を呼ぶ。記録自体は保持するが、
     * 現在はスクリーン等への表示には使っていない。
     */
    public void recordCommentary(Race race, String message) {
        latestCommentary.put(race.getId(), toPlainCommentary(message));
    }

    /**
     * そのレースの最新の実況テキスト（プレーン文）を返す。まだ実況が無ければ null。
     * 実況の記録は保持しているが、現在は画面表示には使っていない（記録用）。
     */
    public String getLatestCommentary(String raceId) {
        return latestCommentary.get(raceId);
    }

    /** 実況メッセージから色コードと接頭辞（[競馬実況] など）を取り除いてプレーン文にする。 */
    private static String toPlainCommentary(String message) {
        String plain = message.replaceAll("§.", "");
        plain = plain.replaceFirst("^\\[[^\\]]*\\]\\s*", "");
        return plain.trim();
    }

    /** RaceRunner からレース終了時に呼ばれる。 */
    public void onRaceFinished(Race race, List<RaceSimulation.Result> results) {
        runners.remove(race.getId());
        race.getResults().clear();
        race.getResults().addAll(results);
        race.setState(Race.State.FINISHED);

        // 戦績を記録
        int fieldSize = race.getEntries().size();
        for (RaceSimulation.Result r : results) {
            RaceHorse horse = race.getEntries().get(r.horseIndex);
            horse.addRecord(new RaceHorse.RaceRecord(
                    race.getName(), race.getDistance(), r.position, fieldSize,
                    System.currentTimeMillis()));
        }

        List<Bet> winners = bettingManager.settleRace(race);
        save();
        announceResults(race, results, winners);
    }

    /**
     * 結果発表と的中通知を行う。
     * 結果発表（結果確定・着順上位5頭）は発走・中間実況と同様に
     * 購入者のチャットに流す（{@link #announceToBettors} は記録も兼ねる）。
     * 的中・払戻の通知も従来どおり馬券購入者へ送る。
     */
    private void announceResults(Race race, List<RaceSimulation.Result> results, List<Bet> winners) {
        announceToBettors(race, "§6§l[競馬] " + race.getName() + " 結果確定！");
        int show = Math.min(5, results.size());
        for (int i = 0; i < show; i++) {
            RaceSimulation.Result r = results.get(i);
            RaceHorse horse = race.getEntries().get(r.horseIndex);
            String margin = r.position == 1 ? "" : " §7(" + RaceSimulation.formatMargin(r.marginLengths) + ")";
            String time = r.position == 1 ? " §7" + RaceSimulation.formatTime(r.finishTime) : "";
            announceToBettors(race, "§e" + r.position + "着 §f" + (r.horseIndex + 1) + "番 "
                    + horse.getName() + margin + time);
        }
        for (Bet bet : winners) {
            String playerName = Bukkit.getOfflinePlayer(bet.getPlayer()).getName();
            announceToBettors(race, "§a" + playerName + " さん "
                    + bet.getType().getDisplayName() + " " + bet.getSelectionLabel()
                    + " 的中！ §e" + bet.getPayout() + " 円 §a払戻");
        }
    }

    /** サーバー停止時：開催中レースを中止・返金して保存する。 */
    public void shutdown() {
        for (Race race : new ArrayList<>(races.values())) {
            if (race.getState() == Race.State.RUNNING) {
                cancelRace(race);
            }
        }
        save();
    }

    // ============================================================
    // 参照
    // ============================================================

    /** ID（前方一致）または名前でレースを探す。 */
    public Race findRace(String idOrName) {
        if (idOrName == null) {
            return null;
        }
        for (Race race : races.values()) {
            if (race.getId().equalsIgnoreCase(idOrName) || race.getName().equals(idOrName)) {
                return race;
            }
        }
        for (Race race : races.values()) {
            if (race.getId().startsWith(idOrName.toLowerCase())) {
                return race;
            }
        }
        return null;
    }

    public Race getRace(String id) {
        return races.get(id);
    }

    public List<Race> getRaces() {
        return new ArrayList<>(races.values());
    }

    public RaceHorse getHorse(String id) {
        return horses.get(id);
    }

    public List<RaceHorse> getRoster() {
        return new ArrayList<>(horses.values());
    }

    /**
     * 開催中レースの各馬の進行率（馬番順）を返す。サイドバー・観戦画面・スクリーン用。
     * そのレースのランナーが存在しない（未発走・結果確定後など）場合は null。
     */
    public double[] getRaceProgress(String raceId) {
        RaceRunner runner = runners.get(raceId);
        return runner == null ? null : runner.getFractions();
    }

    /**
     * 開催中レースの各馬の現在速度（m/s、馬番順）を返す。大型スクリーンの速度表示用。
     * そのレースのランナーが存在しない場合は null。
     */
    public double[] getRaceSpeeds(String raceId) {
        RaceRunner runner = runners.get(raceId);
        return runner == null ? null : runner.getSpeeds();
    }

    /**
     * 発走カウントダウン中の数字（3・2・1）を返す。大型スクリーンの中央表示用。
     * カウントダウン中でない（整列中・発走後・ランナーなし）場合は 0。
     */
    public int getCountdownNumber(String raceId) {
        RaceRunner runner = runners.get(raceId);
        return runner == null ? 0 : runner.getCountdownNumber();
    }

    // ============================================================
    // 自動レースの永続化状態（AutoRaceScheduler 用）
    // ============================================================

    /** 自動レースが有効化されているか（keiba-data.yml の auto.enabled）。 */
    public boolean isAutoEnabled() {
        return autoEnabled;
    }

    public void setAutoEnabled(boolean autoEnabled) {
        this.autoEnabled = autoEnabled;
    }

    /** 自動レースの連番カウンタ（keiba-data.yml の auto.counter）。 */
    public int getAutoRaceCounter() {
        return autoRaceCounter;
    }

    public void setAutoRaceCounter(int autoRaceCounter) {
        this.autoRaceCounter = autoRaceCounter;
    }

    /** 進行中の自動レースID（keiba-data.yml の auto.raceId）。無ければ null。 */
    public String getAutoCurrentRaceId() {
        return autoCurrentRaceId;
    }

    public void setAutoCurrentRaceId(String autoCurrentRaceId) {
        this.autoCurrentRaceId = autoCurrentRaceId;
    }

    public BettingManager getBettingManager() {
        return bettingManager;
    }

    public CourseManager getCourseManager() {
        return courseManager;
    }

    /**
     * 結果確定・中止レースが保持上限を超えたら、古いものから間引く。
     * 終了レースを無制限に溜めると、その出走馬もロスターに残り続けるため、
     * レース側の保持数を先に絞る（馬券は確定・返金済みなので消して問題ない）。
     */
    private void trimFinishedRaces() {
        List<String> finishedIds = new ArrayList<>();
        for (Race race : races.values()) {
            if (race.getState() == Race.State.FINISHED || race.getState() == Race.State.CANCELLED) {
                finishedIds.add(race.getId());
            }
        }
        int excess = finishedIds.size() - MAX_FINISHED_RACES;
        for (int i = 0; i < excess; i++) {
            races.remove(finishedIds.get(i));
        }
    }

    /** ロスターが上限を超えたら、出走予定のない古いNPC馬から間引く。 */
    private void trimRoster() {
        if (horses.size() <= MAX_ROSTER) {
            return;
        }
        // 保持中のレース（結果確定済みを含む）の出走馬は守る。
        // 結果確定レースの馬を間引くと、再起動後に結果だけ残って
        // 出走馬が復元できず、結果表示で落ちるため。
        Set<String> protectedIds = new java.util.HashSet<>();
        for (Race race : races.values()) {
            for (RaceHorse h : race.getEntries()) {
                protectedIds.add(h.getId());
            }
        }
        List<String> remove = new ArrayList<>();
        for (RaceHorse horse : horses.values()) {
            if (horses.size() - remove.size() <= MAX_ROSTER) {
                break;
            }
            if (horse.isNpc() && !protectedIds.contains(horse.getId())) {
                remove.add(horse.getId());
            }
        }
        for (String id : remove) {
            horses.remove(id);
        }
    }

    // ============================================================
    // 永続化（keiba-data.yml）
    // ============================================================

    public void save() {
        FileConfiguration config = new YamlConfiguration();

        // 自動レースの状態（AutoRaceScheduler が読み書きする）
        config.set("auto.enabled", autoEnabled);
        config.set("auto.counter", autoRaceCounter);
        if (autoCurrentRaceId != null) {
            config.set("auto.raceId", autoCurrentRaceId);
        }

        for (RaceHorse horse : horses.values()) {
            String path = "horses." + horse.getId();
            config.set(path + ".name", horse.getName());
            if (horse.getOwner() != null) {
                config.set(path + ".owner", horse.getOwner().toString());
            }
            config.set(path + ".speed", horse.getSpeed());
            config.set(path + ".stamina", horse.getStamina());
            config.set(path + ".kick", horse.getKick());
            config.set(path + ".temperament", horse.getTemperament());
            config.set(path + ".style", horse.getStyle().name());
            config.set(path + ".band", horse.getPreferredDistanceBand());
            config.set(path + ".softness", horse.getPreferredSoftness());
            config.set(path + ".coatColor", horse.getAppearance().getCoatColor().name());
            config.set(path + ".coatStyle", horse.getAppearance().getCoatStyle().name());
            List<Map<String, Object>> recordList = new ArrayList<>();
            for (RaceHorse.RaceRecord rec : horse.getRecords()) {
                Map<String, Object> map = new LinkedHashMap<>();
                map.put("race", rec.raceName);
                map.put("distance", rec.distance);
                map.put("position", rec.position);
                map.put("field", rec.fieldSize);
                map.put("time", rec.timestamp);
                recordList.add(map);
            }
            config.set(path + ".records", recordList);
        }

        for (Race race : races.values()) {
            String path = "races." + race.getId();
            config.set(path + ".name", race.getName());
            config.set(path + ".distance", race.getDistance());
            config.set(path + ".grade", race.getGrade().name());
            config.set(path + ".going", race.getGoingSoftness());
            config.set(path + ".state", race.getState().name());
            config.set(path + ".created", race.getCreatedAt());
            List<String> entryIds = new ArrayList<>();
            for (RaceHorse h : race.getEntries()) {
                entryIds.add(h.getId());
            }
            config.set(path + ".entries", entryIds);
            List<Map<String, Object>> resultList = new ArrayList<>();
            for (RaceSimulation.Result r : race.getResults()) {
                Map<String, Object> map = new LinkedHashMap<>();
                map.put("index", r.horseIndex);
                map.put("position", r.position);
                map.put("time", r.finishTime);
                map.put("margin", r.marginLengths);
                resultList.add(map);
            }
            config.set(path + ".results", resultList);
        }

        for (Bet bet : bettingManager.getAllBets()) {
            String path = "bets." + bet.getId();
            config.set(path + ".player", bet.getPlayer().toString());
            config.set(path + ".race", bet.getRaceId());
            config.set(path + ".type", bet.getType().name());
            // 選択内容は sel（カンマ区切り）が正。n1/n2 は旧バージョン互換のため併記
            StringBuilder sel = new StringBuilder();
            for (int value : bet.getSelections()) {
                if (sel.length() > 0) {
                    sel.append(",");
                }
                sel.append(value);
            }
            config.set(path + ".sel", sel.toString());
            config.set(path + ".n1", bet.getHorseNumber());
            config.set(path + ".n2", bet.getHorseNumber2());
            config.set(path + ".amount", bet.getAmount());
            config.set(path + ".odds", bet.getLockedOdds());
            config.set(path + ".settled", bet.isSettled());
            config.set(path + ".refunded", bet.isRefunded());
            config.set(path + ".payout", bet.getPayout());
        }

        try {
            if (!file.getParentFile().exists()) {
                file.getParentFile().mkdirs();
            }
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("keiba-data.yml の保存に失敗: " + e.getMessage());
        }
    }

    public void load() {
        horses.clear();
        races.clear();
        if (!file.exists()) {
            return;
        }
        FileConfiguration config = YamlConfiguration.loadConfiguration(file);

        // 自動レースの状態（旧データに auto 節が無ければ既定値のまま）
        autoEnabled = config.getBoolean("auto.enabled", false);
        autoRaceCounter = config.getInt("auto.counter", 0);
        autoCurrentRaceId = config.getString("auto.raceId", null);

        ConfigurationSection horsesSection = config.getConfigurationSection("horses");
        if (horsesSection != null) {
            for (String id : horsesSection.getKeys(false)) {
                String path = "horses." + id;
                UUID owner = null;
                String ownerStr = config.getString(path + ".owner");
                if (ownerStr != null) {
                    try {
                        owner = UUID.fromString(ownerStr);
                    } catch (IllegalArgumentException ignored) {
                        // 壊れたownerはNPCとして扱う
                    }
                }
                // 見た目（毛色 × 模様）。旧データに無い場合は馬IDから決定論的に補う
                HorseAppearance appearance;
                String coatColorStr = config.getString(path + ".coatColor");
                String coatStyleStr = config.getString(path + ".coatStyle");
                if (coatColorStr != null || coatStyleStr != null) {
                    appearance = new HorseAppearance(
                            HorseAppearance.CoatColor.fromName(coatColorStr),
                            HorseAppearance.CoatStyle.fromName(coatStyleStr));
                } else {
                    appearance = HorseAppearance.defaultFor(id);
                }
                RaceHorse horse = new RaceHorse(
                        id,
                        config.getString(path + ".name", "名無し"),
                        owner,
                        config.getInt(path + ".speed", 70),
                        config.getInt(path + ".stamina", 70),
                        config.getInt(path + ".kick", 70),
                        config.getInt(path + ".temperament", 70),
                        RunningStyle.fromName(config.getString(path + ".style", "SENKO")),
                        config.getInt(path + ".band", 1),
                        config.getInt(path + ".softness", 1),
                        appearance);
                for (Map<?, ?> map : config.getMapList(path + ".records")) {
                    horse.addRecord(new RaceHorse.RaceRecord(
                            String.valueOf(map.get("race")),
                            toInt(map.get("distance")),
                            toInt(map.get("position")),
                            toInt(map.get("field")),
                            toLong(map.get("time"))));
                }
                horses.put(id, horse);
            }
        }

        List<Race> interrupted = new ArrayList<>();
        ConfigurationSection racesSection = config.getConfigurationSection("races");
        if (racesSection != null) {
            for (String id : racesSection.getKeys(false)) {
                String path = "races." + id;
                Race race = new Race(
                        id,
                        config.getString(path + ".name", "無題"),
                        config.getInt(path + ".distance", 2000),
                        RaceGrade.fromName(config.getString(path + ".grade", "JOKEN")),
                        config.getInt(path + ".going", 0));
                race.setCreatedAt(config.getLong(path + ".created", System.currentTimeMillis()));
                for (String horseId : config.getStringList(path + ".entries")) {
                    RaceHorse horse = horses.get(horseId);
                    if (horse != null) {
                        race.getEntries().add(horse);
                    }
                }
                for (Map<?, ?> map : config.getMapList(path + ".results")) {
                    race.getResults().add(new RaceSimulation.Result(
                            toInt(map.get("index")),
                            toInt(map.get("position")),
                            toDouble(map.get("time")),
                            toDouble(map.get("margin"))));
                }
                Race.State state = Race.State.ENTRY;
                try {
                    state = Race.State.valueOf(config.getString(path + ".state", "ENTRY"));
                } catch (IllegalArgumentException ignored) {
                    // 不明な状態は ENTRY として扱う
                }
                race.setState(state);
                races.put(id, race);
                if (state == Race.State.RUNNING) {
                    interrupted.add(race);
                }
            }
        }

        ConfigurationSection betsSection = config.getConfigurationSection("bets");
        if (betsSection != null) {
            for (String id : betsSection.getKeys(false)) {
                String path = "bets." + id;
                BetType betType = BetType.fromName(config.getString(path + ".type", "WIN"));
                // sel（新形式）があればそれを使い、なければ旧形式 n1/n2 から復元する
                List<Integer> selections = parseSelections(config.getString(path + ".sel"));
                Bet bet;
                if (!selections.isEmpty()) {
                    bet = new Bet(
                            id,
                            UUID.fromString(config.getString(path + ".player")),
                            config.getString(path + ".race"),
                            betType,
                            selections,
                            config.getLong(path + ".amount", 0),
                            config.getDouble(path + ".odds", 1.0));
                } else {
                    bet = new Bet(
                            id,
                            UUID.fromString(config.getString(path + ".player")),
                            config.getString(path + ".race"),
                            betType,
                            config.getInt(path + ".n1", 1),
                            config.getInt(path + ".n2", -1),
                            config.getLong(path + ".amount", 0),
                            config.getDouble(path + ".odds", 1.0));
                }
                bet.setSettled(config.getBoolean(path + ".settled", false));
                bet.setRefunded(config.getBoolean(path + ".refunded", false));
                bet.setPayout(config.getLong(path + ".payout", 0));
                bettingManager.addBet(bet);
            }
        }

        // 起動時にレース中だったものは中止扱いにして返金する
        for (Race race : interrupted) {
            race.setState(Race.State.CANCELLED);
            int refunded = bettingManager.refundRace(race);
            plugin.getLogger().warning("レース中だった " + race.getName()
                    + " を中止扱いにし、馬券 " + refunded + " 件を返金しました");
        }

        // 出走馬が1頭も復元できなかった結果確定レースは壊れたデータとして取り除く
        // （旧バージョンで馬が間引かれ、結果だけ残ったもの。一覧表示で落ちる原因になる）
        int broken = 0;
        java.util.Iterator<Race> it = races.values().iterator();
        while (it.hasNext()) {
            Race race = it.next();
            if (race.getState() == Race.State.FINISHED && race.getEntries().isEmpty()) {
                it.remove();
                broken++;
            }
        }
        if (broken > 0) {
            plugin.getLogger().warning("出走馬データのない結果確定レース " + broken + " 件を取り除きました");
        }
        int beforeTrim = races.size();
        trimFinishedRaces();
        if (!interrupted.isEmpty() || broken > 0 || races.size() != beforeTrim) {
            save();
        }
    }

    /** sel 文字列（カンマ区切り）を選択リストに変換する。壊れていれば空リスト。 */
    private static List<Integer> parseSelections(String sel) {
        List<Integer> result = new ArrayList<>();
        if (sel == null || sel.isBlank()) {
            return result;
        }
        try {
            for (String part : sel.split(",")) {
                result.add(Integer.parseInt(part.trim()));
            }
        } catch (NumberFormatException e) {
            result.clear();
        }
        return result;
    }

    private static int toInt(Object value) {
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }

    private static long toLong(Object value) {
        return value instanceof Number ? ((Number) value).longValue() : 0L;
    }

    private static double toDouble(Object value) {
        return value instanceof Number ? ((Number) value).doubleValue() : 0.0;
    }
}
