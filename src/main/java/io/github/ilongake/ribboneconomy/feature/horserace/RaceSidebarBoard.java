package io.github.ilongake.ribboneconomy.feature.horserace;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * レース中のGPS風サイドバー（スコアボード）表示。
 *
 * <p>表示対象は、そのレースの馬券購入者でオンラインのプレイヤー。
 * 発走時に {@link RaceManager} の発走コールバックから
 * {@link #start(Race)} が呼ばれ、5tickごとに内容を更新し続ける。
 * 中止時は即座に停止し、終了後は最終順位を少し表示してから消す。</p>
 *
 * <ul>
 *   <li>表示内容：先頭馬の残り距離／先頭3頭／自分の馬券の馬の現在順位</li>
 *   <li>レース終了後は最終順位を約5秒表示してから消す</li>
 *   <li>各プレイヤーの元のスコアボードは保存し、終了時に必ず復元する</li>
 *   <li>2つのレースの馬券を買っている場合は、後に始まったレースが優先
 *       （先行レースはそのプレイヤーへの表示を譲る。先行レースがまだ
 *       続いていれば、優先レースの終了後に表示が戻る）</li>
 *   <li>ログアウトしたプレイヤーの保存情報はその場で破棄する
 *       （再ログイン時は新しいスコアボードで再表示される）</li>
 * </ul>
 */
public class RaceSidebarBoard implements Listener {

    /** サイドバーの更新間隔（tick）。 */
    private static final long UPDATE_TICKS = 5L;
    /** 結果確定後、最終順位を表示し続ける時間（tick）。約5秒。 */
    private static final int FINAL_HOLD_TICKS = 100;
    /** 表示用スコアボードのオブジェクト名。 */
    private static final String OBJECTIVE_NAME = "keiba_gps";
    /** サイドバーの最大行数。 */
    private static final int MAX_LINES = 15;
    /** 「自分の馬」欄に表示する最大頭数（全体が15行に収まるよう制限）。 */
    private static final int MAX_OWN_HORSES = 7;
    /** 馬名の最大文字数（長い場合は切り詰める）。 */
    private static final int NAME_LIMIT = 8;

    private final JavaPlugin plugin;
    private final RaceManager raceManager;
    private final Map<String, Session> sessions = new HashMap<>();

    /** プレイヤーの元のスコアボード（表示を奪ったときに保存し、終了時に復元する）。 */
    private final Map<UUID, Scoreboard> savedBoards = new HashMap<>();
    /** プレイヤーごとの表示用スコアボード。 */
    private final Map<UUID, Scoreboard> displayBoards = new HashMap<>();
    /** そのプレイヤーを現在表示しているレースID（後に始まったレース優先）。 */
    private final Map<UUID, String> ownerRace = new HashMap<>();
    /** プレイヤーごとの前回描画エントリ（古い行の消去用）。 */
    private final Map<UUID, Set<String>> lastEntries = new HashMap<>();

    /** レースごとの表示セッション。 */
    private static final class Session {
        BukkitTask task;
        /** 最終表示の残りtick。-1 はレース中（最終表示に入っていない）。 */
        int finalTicksLeft = -1;
    }

    public RaceSidebarBoard(JavaPlugin plugin, RaceManager raceManager) {
        this.plugin = plugin;
        this.raceManager = raceManager;
    }

    /** 発走時に呼ばれる。そのレースのサイドバー表示を開始する。 */
    public void start(Race race) {
        stop(race.getId());
        Session session = new Session();
        sessions.put(race.getId(), session);
        // 発走したレースが表示を優先する（2レース買っている場合はこちらが新しい）
        for (Player player : raceManager.getOnlineBettors(race)) {
            claim(player, race.getId());
        }
        session.task = Bukkit.getScheduler().runTaskTimer(
                plugin, () -> tick(race.getId()), 1L, UPDATE_TICKS);
    }

    /** 指定レースのサイドバー表示を止め、表示していたプレイヤーのスコアボードを復元する。 */
    public void stop(String raceId) {
        Session session = sessions.remove(raceId);
        if (session == null) {
            return;
        }
        if (session.task != null) {
            session.task.cancel();
        }
        for (Map.Entry<UUID, String> entry : new ArrayList<>(ownerRace.entrySet())) {
            if (entry.getValue().equals(raceId)) {
                release(entry.getKey());
            }
        }
    }

    /** 全レースのサイドバー表示を止める（プラグイン停止時）。 */
    public void stopAll() {
        for (String raceId : new ArrayList<>(sessions.keySet())) {
            stop(raceId);
        }
    }

    /** ログアウトしたプレイヤーの後片付け（復元は不要。再ログイン時は素のボードから再表示する）。 */
    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        ownerRace.remove(id);
        savedBoards.remove(id);
        displayBoards.remove(id);
        lastEntries.remove(id);
    }

    private void tick(String raceId) {
        Session session = sessions.get(raceId);
        if (session == null) {
            return;
        }
        Race race = raceManager.getRace(raceId);
        if (race == null) {
            stop(raceId);
            return;
        }
        switch (race.getState()) {
            case CANCELLED -> stop(raceId);
            case FINISHED -> {
                if (session.finalTicksLeft < 0) {
                    session.finalTicksLeft = FINAL_HOLD_TICKS;
                }
                int[] positions = finalPositions(race);
                for (Player player : raceManager.getOnlineBettors(race)) {
                    if (ensureOwned(player, raceId)) {
                        render(player, race, positions, true);
                    }
                }
                session.finalTicksLeft -= UPDATE_TICKS;
                if (session.finalTicksLeft <= 0) {
                    stop(raceId);
                }
            }
            case RUNNING -> {
                double[] fractions = raceManager.getRaceProgress(raceId);
                if (fractions == null) {
                    return;
                }
                int[] positions = livePositions(fractions);
                for (Player player : raceManager.getOnlineBettors(race)) {
                    if (ensureOwned(player, raceId)) {
                        render(player, race, positions, false, fractions);
                    }
                }
            }
            default -> stop(raceId);
        }
    }

    // ============================================================
    // スコアボードの所有管理
    // ============================================================

    /**
     * そのプレイヤーのサイドバーをこのレースが表示してよいか確認する。
     * 未所有なら取得し、他のレースが表示中なら譲って false を返す。
     */
    private boolean ensureOwned(Player player, String raceId) {
        String owner = ownerRace.get(player.getUniqueId());
        if (owner == null) {
            claim(player, raceId);
            return true;
        }
        return owner.equals(raceId);
    }

    /** プレイヤーのサイドバー表示を取得する。元のボードは初回だけ保存する。 */
    private void claim(Player player, String raceId) {
        UUID id = player.getUniqueId();
        savedBoards.putIfAbsent(id, player.getScoreboard());
        ownerRace.put(id, raceId);
        Scoreboard board = displayBoards.computeIfAbsent(id, key -> newDisplayBoard());
        if (player.getScoreboard() != board) {
            player.setScoreboard(board);
        }
    }

    /** プレイヤーの表示をやめ、元のスコアボードを復元する（オフラインなら掃除だけ）。 */
    private void release(UUID playerId) {
        ownerRace.remove(playerId);
        Scoreboard saved = savedBoards.remove(playerId);
        displayBoards.remove(playerId);
        lastEntries.remove(playerId);
        Player player = Bukkit.getPlayer(playerId);
        if (player != null && saved != null) {
            player.setScoreboard(saved);
        }
    }

    private Scoreboard newDisplayBoard() {
        Scoreboard board = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective objective = board.registerNewObjective(
                OBJECTIVE_NAME, "dummy", Component.text("競馬"));
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        return board;
    }

    // ============================================================
    // 描画
    // ============================================================

    /** レース中表示（残り距離つき）。 */
    private void render(Player player, Race race, int[] positions, boolean finished, double[] fractions) {
        List<String> lines = buildLines(player, race, positions, finished, fractions);
        applyLines(player, race, lines);
    }

    /** 最終表示（結果確定後）。 */
    private void render(Player player, Race race, int[] positions, boolean finished) {
        render(player, race, positions, finished, null);
    }

    private List<String> buildLines(Player player, Race race, int[] positions,
                                    boolean finished, double[] fractions) {
        List<String> lines = new ArrayList<>();
        if (finished) {
            lines.add("§a§lゴール！");
        } else {
            double leaderFraction = 0.0;
            for (double f : fractions) {
                leaderFraction = Math.max(leaderFraction, Math.min(1.0, f));
            }
            long remaining = Math.round((1.0 - leaderFraction) * race.getDistance());
            lines.add("§e残り §f" + String.format(Locale.US, "%,d", remaining) + "m");
        }
        lines.add(blank(1));

        // 先頭3頭（positions は馬番index→順位）
        for (int pos = 1; pos <= 3 && pos <= positions.length; pos++) {
            int idx = indexAtPosition(positions, pos);
            if (idx < 0) {
                continue;
            }
            lines.add("§6" + pos + "位 " + HorsePalette.colorCode(idx + 1) + (idx + 1)
                    + "番 §f" + shortName(race.getEntries().get(idx).getName()));
        }

        // 自分の馬券の馬（順位の良い順）
        List<Integer> own = ownHorseNumbers(race, player.getUniqueId());
        own.sort((a, b) -> Integer.compare(positions[a - 1], positions[b - 1]));
        if (own.size() > MAX_OWN_HORSES) {
            own = new ArrayList<>(own.subList(0, MAX_OWN_HORSES));
        }
        if (!own.isEmpty()) {
            lines.add(blank(2));
            lines.add("§7▼ あなたの馬");
            for (int number : own) {
                lines.add(HorsePalette.colorCode(number) + number + "番 §f"
                        + shortName(race.getEntries().get(number - 1).getName())
                        + " §e" + positions[number - 1] + "位");
            }
        }

        if (lines.size() > MAX_LINES) {
            return new ArrayList<>(lines.subList(0, MAX_LINES));
        }
        return lines;
    }

    /** 生成した行をプレイヤーの表示用ボードへ反映する（前回の行は消す）。 */
    private void applyLines(Player player, Race race, List<String> lines) {
        Scoreboard board = displayBoards.get(player.getUniqueId());
        if (board == null) {
            return;
        }
        Objective objective = board.getObjective(OBJECTIVE_NAME);
        if (objective == null) {
            return;
        }
        objective.displayName(LegacyComponentSerializer.legacySection()
                .deserialize("§6§l" + race.getName()));

        Set<String> previous = lastEntries.getOrDefault(player.getUniqueId(), Set.of());
        Set<String> current = new HashSet<>(lines);
        for (String entry : previous) {
            if (!current.contains(entry)) {
                board.resetScores(entry);
            }
        }
        int score = lines.size();
        for (String line : lines) {
            objective.getScore(line).setScore(score--);
        }
        lastEntries.put(player.getUniqueId(), current);
    }

    // ============================================================
    // 順位・対象馬の算出
    // ============================================================

    /** 進行率（馬番順）→ 現在順位（馬番index→順位）。同率の場合は馬番順。 */
    private static int[] livePositions(double[] fractions) {
        int n = fractions.length;
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            order.add(i);
        }
        order.sort((a, b) -> {
            int cmp = Double.compare(fractions[b], fractions[a]);
            return cmp != 0 ? cmp : Integer.compare(a, b);
        });
        int[] positions = new int[n];
        for (int rank = 0; rank < n; rank++) {
            positions[order.get(rank)] = rank + 1;
        }
        return positions;
    }

    /** 確定結果 → 順位表（馬番index→順位）。 */
    private static int[] finalPositions(Race race) {
        int[] positions = new int[race.getEntries().size()];
        for (RaceSimulation.Result r : race.getResults()) {
            positions[r.horseIndex] = r.position;
        }
        return positions;
    }

    private static int indexAtPosition(int[] positions, int position) {
        for (int i = 0; i < positions.length; i++) {
            if (positions[i] == position) {
                return i;
            }
        }
        return -1;
    }

    /**
     * そのプレイヤーがこのレースで馬券を買った馬の馬番一覧（重複なし）。
     * 枠連は枠番の選択なので、その枠の全馬に展開する。
     */
    private List<Integer> ownHorseNumbers(Race race, UUID playerId) {
        Set<Integer> numbers = new TreeSet<>();
        int fieldSize = race.getEntries().size();
        for (Bet bet : raceManager.getBettingManager().getBetsByPlayer(playerId)) {
            if (!bet.getRaceId().equals(race.getId()) || bet.isRefunded()) {
                continue;
            }
            if (bet.getType().isFrameBased()) {
                for (int frame : bet.getSelections()) {
                    numbers.addAll(FrameAssignment.horsesInFrame(frame, fieldSize));
                }
            } else {
                numbers.addAll(bet.getSelections());
            }
        }
        List<Integer> result = new ArrayList<>();
        for (int number : numbers) {
            if (number >= 1 && number <= fieldSize) {
                result.add(number);
            }
        }
        return result;
    }

    /** 空行用のエントリ（書式コードだけの文字列で、互いに重ならないようにする）。 */
    private static String blank(int index) {
        return "§r".repeat(index);
    }

    private static String shortName(String name) {
        if (name == null) {
            return "";
        }
        return name.length() <= NAME_LIMIT ? name : name.substring(0, NAME_LIMIT);
    }
}
