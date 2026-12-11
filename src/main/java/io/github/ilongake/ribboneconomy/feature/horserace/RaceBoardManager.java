package io.github.ilongake.ribboneconomy.feature.horserace;

import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.GlowItemFrame;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 出馬表ボード（額縁マップ壁）の管理。
 *
 * <p>大型スクリーン（{@link RaceScreenManager}）とは別タイプの壁面ボードで、
 * 設置・永続化・描画の仕組みはスクリーンと揃えてある（ただし保存先は
 * 専用の keiba-board.yml で、スクリーンとは独立に設置・撤去できる）。
 * 描画はシーン全体を1枚の BufferedImage に描き（{@link RaceBoardScene}）、
 * タイルごとの MapRenderer が自分の領域だけを切り取って描く。</p>
 *
 * <p>表示内容はレースの状態で自動的に切り替わる：</p>
 * <ul>
 *   <li>馬券販売中のレースがあれば、そのレースの出馬表
 *       （馬番・馬名・脚質・単勝オッズ・人気）を表示する</li>
 *   <li>販売中のレースが無く、開催中のレースがあれば、その出馬表を表示し続ける
 *       （レース中も出馬表のまま）</li>
 *   <li>どちらも無ければ、直前に終わったレースの結果（着順）を30秒表示する</li>
 *   <li>それも無ければ待機表示（「レース待機中」）</li>
 * </ul>
 *
 * <p>対象レースの優先順位は 販売中 ＞ レース中 ＞ 結果表示 ＞ 待機。
 * 同時に同じ状態のレースが複数ある場合は、最初に見つかった（＝作成順で古い）ものを出す。
 * 出馬表の内容は固定オッズのためレース中も変わらないので、ボードの再描画は
 * 表示内容が変わったときだけ行う（毎tick作り直さない）。</p>
 *
 * <p>額縁は輝く額縁（Glow Item Frame）で設置する（地図が周囲の明るさに
 * 影響されず明るく表示される）。旧仕様の通常の額縁で設置済みのタイルは、
 * 起動後の更新タスクが検出次第、同じ位置・向き・同じ地図のまま輝く額縁へ
 * 自動で置き換える（運営が設置し直す必要はない）。</p>
 */
public class RaceBoardManager {

    /** マップ1タイルのピクセル数。 */
    private static final int TILE_PX = 128;
    /** 設置時のレイキャスト到達距離（ブロック）。 */
    private static final double REACH = 10.0;
    /** 状態チェックタスクの間隔（tick）。スクリーンと同じ。 */
    private static final long UPDATE_TICKS = 5L;
    /** ゴール後に結果を表示し続ける時間（ミリ秒）。スクリーンと同じ。 */
    private static final long RESULT_HOLD_MILLIS = 30_000L;

    private final JavaPlugin plugin;
    private final RaceManager raceManager;
    private final File file;
    private final List<Board> boards = new ArrayList<>();
    private BukkitTask task;

    // 表示状態の追跡（ゴール後ホールド用）
    private String lastRunningRaceId;
    private long finishedSinceMillis;

    /** ボード1面分の登録情報と描画状態。 */
    private static final class Board {
        String worldName;
        int anchorX;
        int anchorY;
        int anchorZ;
        BlockFace face = BlockFace.NORTH;
        int width;
        int height;
        int[] mapIds = new int[0]; // 行優先（左上→右→次行）
        /** タイルごとの「輝く額縁への置換が済んだか」。添字は mapIds と同じ。 */
        boolean[] glowDone;
        // 描画状態（レンダラから読まれる）
        volatile BufferedImage image;
        volatile long version;
        String sceneKey = "";
    }

    /** タイル1枚分のレンダラ。バージョンが変わったときだけ自分の領域を描く。 */
    private final class TileRenderer extends MapRenderer {
        private final Board board;
        private final int col;
        private final int row;
        private long drawnVersion = -1;

        TileRenderer(Board board, int col, int row) {
            this.board = board;
            this.col = col;
            this.row = row;
        }

        @Override
        public void render(MapView view, MapCanvas canvas, Player player) {
            BufferedImage image = board.image;
            if (image == null || board.version == drawnVersion) {
                return;
            }
            canvas.drawImage(0, 0,
                    image.getSubimage(col * TILE_PX, row * TILE_PX, TILE_PX, TILE_PX));
            drawnVersion = board.version;
        }
    }

    public RaceBoardManager(JavaPlugin plugin, RaceManager raceManager) {
        this.plugin = plugin;
        this.raceManager = raceManager;
        this.file = new File(plugin.getDataFolder(), "keiba-board.yml");
        load();
    }

    /** 更新タスクを開始する（bootstrap から呼ぶ）。 */
    public void start() {
        if (task != null) {
            return;
        }
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, UPDATE_TICKS);
    }

    /** プラグイン停止時の後片付け。 */
    public void shutdown() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    public boolean hasBoards() {
        return !boards.isEmpty();
    }

    // ============================================================
    // 設置・撤去・情報
    // ============================================================

    /**
     * プレイヤーが見ている壁ブロックを左上としてボードを設置する。
     * 設置方式は大型スクリーン（{@link RaceScreenManager#createScreen}）と同じ。
     *
     * @return エラーメッセージ。成功時は null
     */
    public String createBoard(Player player, int width, int height) {
        RayTraceResult trace = player.getWorld().rayTraceBlocks(
                player.getEyeLocation(), player.getEyeLocation().getDirection(),
                REACH, FluidCollisionMode.NEVER, true);
        if (trace == null || trace.getHitBlock() == null || trace.getHitBlockFace() == null) {
            return "壁ブロックを見ていません（" + (int) REACH + "ブロック以内で壁を見てください）";
        }
        BlockFace face = trace.getHitBlockFace();
        if (face != BlockFace.NORTH && face != BlockFace.SOUTH
                && face != BlockFace.EAST && face != BlockFace.WEST) {
            return "壁の側面を見て実行してください（上面・下面は不可）";
        }
        return placeBoard(trace.getHitBlock(), face, width, height);
    }

    /**
     * 座標指定でボードを設置する（コンソールからも実行できる形式）。
     * 座標の意味は大型スクリーン（{@link RaceScreenManager#createScreenAt}）と同じ：
     * (frameX, frameY, frameZ) は左上になる「額縁」のブロック座標、
     * face は額縁が向く方向（観客側）。壁アンカーは額縁座標から face 方向に
     * 1つ戻したブロックで、グリッド計算はプレイヤー形式と同一。
     *
     * @return エラーメッセージ。成功時は null
     */
    public String createBoardAt(World world, int frameX, int frameY, int frameZ,
                                BlockFace face, int width, int height) {
        if (world == null) {
            return "ワールドが見つかりません";
        }
        if (face != BlockFace.NORTH && face != BlockFace.SOUTH
                && face != BlockFace.EAST && face != BlockFace.WEST) {
            return "向き（facing）は north / south / east / west のいずれかで指定してください";
        }
        Block anchor = world.getBlockAt(
                frameX - face.getModX(), frameY, frameZ - face.getModZ());
        return placeBoard(anchor, face, width, height);
    }

    /**
     * 壁ブロック（左上）と面を指定してボードを設置する共通処理。
     * 全タイル分の壁・前面を先に検証し、問題があれば何も設置しない。
     *
     * @return エラーメッセージ。成功時は null
     */
    private String placeBoard(Block anchor, BlockFace face, int width, int height) {
        // サイズ上限は設けない（幅・高さとも任意）。正の整数であることだけ検証する。
        // 巨大なボードはその分マップIDを消費し、描画コストも増える点に注意。
        if (width < 1 || height < 1) {
            return "幅と高さは1以上の整数で指定してください";
        }
        World world = anchor.getWorld();
        // 見る側から見た「右」方向（face を正面に見たときの右手方向）
        int rightX = face.getModZ();
        int rightZ = -face.getModX();

        // 先に全タイル分の壁・前面を検証する（途中で失敗して半端に置かない）
        for (int row = 0; row < height; row++) {
            for (int col = 0; col < width; col++) {
                Block wall = world.getBlockAt(
                        anchor.getX() + rightX * col,
                        anchor.getY() - row,
                        anchor.getZ() + rightZ * col);
                if (!wall.getType().isSolid()) {
                    return "設置先の壁が不完全です: " + formatBlock(wall)
                            + " が固体ブロックではありません";
                }
                Block front = wall.getRelative(face);
                if (front.getType().isSolid()) {
                    return "壁の前面が塞がれています: " + formatBlock(front);
                }
                for (Entity entity : front.getWorld().getNearbyEntities(
                        front.getLocation().add(0.5, 0.5, 0.5), 0.6, 0.6, 0.6)) {
                    if (entity instanceof ItemFrame) {
                        return "すでに額縁があります: " + formatBlock(front);
                    }
                }
            }
        }

        Board board = new Board();
        board.worldName = world.getName();
        board.anchorX = anchor.getX();
        board.anchorY = anchor.getY();
        board.anchorZ = anchor.getZ();
        board.face = face;
        board.width = width;
        board.height = height;
        board.mapIds = new int[width * height];

        for (int row = 0; row < height; row++) {
            for (int col = 0; col < width; col++) {
                int index = row * width + col;
                Block wall = world.getBlockAt(
                        anchor.getX() + rightX * col,
                        anchor.getY() - row,
                        anchor.getZ() + rightZ * col);
                Block front = wall.getRelative(face);

                MapView view = Bukkit.createMap(world);
                view.setScale(MapView.Scale.CLOSEST);
                view.setTrackingPosition(false);
                view.setUnlimitedTracking(false);
                view.setLocked(true);
                attachRenderer(view, board, col, row);
                board.mapIds[index] = view.getId();

                ItemStack stack = new ItemStack(Material.FILLED_MAP);
                MapMeta meta = (MapMeta) stack.getItemMeta();
                if (meta != null) {
                    meta.setMapView(view);
                    stack.setItemMeta(meta);
                }
                Entity spawned = world.spawnEntity(front.getLocation(), EntityType.GLOW_ITEM_FRAME);
                GlowItemFrame frame = (GlowItemFrame) spawned;
                frame.setFacingDirection(face, true);
                frame.setItem(stack);
                frame.setFixed(true);
                frame.setInvulnerable(true);
            }
        }
        boards.add(board);
        save();
        // 設置直後から現在の表示が見えるよう、その場で1回描く
        repaintAll(true);
        return null;
    }

    /**
     * 登録済みボードをすべて撤去する（額縁と登録を消す）。
     * マップID自体は Bukkit の仕様で削除できないため消費されたまま残る。
     *
     * @return 撤去したボード数
     */
    public int removeAllBoards() {
        int count = boards.size();
        for (Board board : boards) {
            World world = Bukkit.getWorld(board.worldName);
            if (world == null) {
                continue;
            }
            java.util.Set<Integer> ids = new java.util.HashSet<>();
            for (int id : board.mapIds) {
                ids.add(id);
            }
            int rightX = board.face.getModZ();
            int rightZ = -board.face.getModX();
            for (int row = 0; row < board.height; row++) {
                for (int col = 0; col < board.width; col++) {
                    Block wall = world.getBlockAt(
                            board.anchorX + rightX * col,
                            board.anchorY - row,
                            board.anchorZ + rightZ * col);
                    Block front = wall.getRelative(board.face);
                    for (Entity entity : front.getWorld().getNearbyEntities(
                            front.getLocation().add(0.5, 0.5, 0.5), 0.75, 0.75, 0.75)) {
                        if (entity instanceof ItemFrame frame
                                && frame.getItem().getType() == Material.FILLED_MAP
                                && frame.getItem().getItemMeta() instanceof MapMeta meta
                                && meta.hasMapView() && meta.getMapView() != null
                                && ids.contains(meta.getMapView().getId())) {
                            frame.setItem(new ItemStack(Material.AIR));
                            frame.remove();
                        }
                    }
                }
            }
        }
        boards.clear();
        save();
        return count;
    }

    /** 登録状態の表示行（info コマンド用）。 */
    public List<String> describeBoards() {
        List<String> lines = new ArrayList<>();
        if (boards.isEmpty()) {
            lines.add("§7ボードは登録されていません");
            return lines;
        }
        for (int i = 0; i < boards.size(); i++) {
            Board b = boards.get(i);
            StringBuilder ids = new StringBuilder();
            for (int j = 0; j < b.mapIds.length; j++) {
                if (j > 0) {
                    ids.append(", ");
                }
                ids.append(b.mapIds[j]);
            }
            lines.add("§e" + (i + 1) + ". §f" + b.worldName
                    + " (" + b.anchorX + ", " + b.anchorY + ", " + b.anchorZ + ")"
                    + " §7向き=" + b.face + " / " + b.width + "×" + b.height
                    + "（" + b.mapIds.length + "枚）");
            lines.add("§7　マップID: " + ids);
        }
        return lines;
    }

    // ============================================================
    // 画面更新
    // ============================================================

    private void tick() {
        if (boards.isEmpty()) {
            return;
        }
        upgradeGlowFrames();
        repaintAll(false);
    }

    /**
     * 旧仕様の通常の額縁で設置されているタイルを、輝く額縁に置き換える。
     * チャンクが読み込まれているタイルだけを対象とし、未処理のタイルは
     * 次回以降の tick で再挑戦する（全タイル処理済みになれば実質無処理）。
     * 置換は同じ位置・向き・回転・同じ地図アイテムで行い、
     * 固定・無敵のプロパティも引き継ぐ。
     */
    private void upgradeGlowFrames() {
        for (Board b : boards) {
            World world = Bukkit.getWorld(b.worldName);
            if (world == null) {
                continue;
            }
            if (b.glowDone == null || b.glowDone.length != b.mapIds.length) {
                b.glowDone = new boolean[b.mapIds.length];
            }
            int rightX = b.face.getModZ();
            int rightZ = -b.face.getModX();
            for (int row = 0; row < b.height; row++) {
                for (int col = 0; col < b.width; col++) {
                    int index = row * b.width + col;
                    if (index >= b.mapIds.length || b.glowDone[index]) {
                        continue;
                    }
                    Block wall = world.getBlockAt(
                            b.anchorX + rightX * col,
                            b.anchorY - row,
                            b.anchorZ + rightZ * col);
                    Block front = wall.getRelative(b.face);
                    if (!world.isChunkLoaded(front.getX() >> 4, front.getZ() >> 4)) {
                        continue; // チャンク未読込のタイルは次回 tick で再挑戦
                    }
                    for (Entity entity : front.getWorld().getNearbyEntities(
                            front.getLocation().add(0.5, 0.5, 0.5), 0.75, 0.75, 0.75)) {
                        if (!(entity instanceof ItemFrame frame)
                                || frame.getItem().getType() != Material.FILLED_MAP
                                || !(frame.getItem().getItemMeta() instanceof MapMeta meta)
                                || !meta.hasMapView() || meta.getMapView() == null
                                || meta.getMapView().getId() != b.mapIds[index]) {
                            continue;
                        }
                        if (entity instanceof GlowItemFrame) {
                            b.glowDone[index] = true;
                        } else {
                            ItemStack item = frame.getItem().clone();
                            BlockFace facing = frame.getFacing();
                            org.bukkit.Rotation rotation = frame.getRotation();
                            Location loc = frame.getLocation();
                            frame.remove();
                            GlowItemFrame glow = (GlowItemFrame) world.spawnEntity(
                                    loc, EntityType.GLOW_ITEM_FRAME);
                            glow.setFacingDirection(facing, true);
                            glow.setItem(item);
                            glow.setRotation(rotation);
                            glow.setFixed(true);
                            glow.setInvulnerable(true);
                            b.glowDone[index] = true;
                        }
                        break;
                    }
                }
            }
        }
    }

    /**
     * 現在のレース状態からシーンを決め、内容が変わったボードだけ描き直す。
     * 出馬表・結果・待機のどれも静止画なので、キー比較で変化なしなら何もしない。
     *
     * @param force 内容が同じでも描き直す（設置直後用）
     */
    private void repaintAll(boolean force) {
        RaceBoardScene.Data data = buildSceneData();
        String key = sceneKey(data);
        for (Board board : boards) {
            if (!force && key.equals(board.sceneKey)) {
                continue;
            }
            board.image = RaceBoardScene.render(
                    board.width * TILE_PX, board.height * TILE_PX, data);
            board.version++;
            board.sceneKey = key;
        }
    }

    /** いま表示すべきシーンの入力データを組み立てる（優先：販売中＞レース中＞結果＞待機）。 */
    private RaceBoardScene.Data buildSceneData() {
        RaceBoardScene.Data data = new RaceBoardScene.Data();

        Race betting = null;
        Race running = null;
        for (Race race : raceManager.getRaces()) {
            if (race.getState() == Race.State.BETTING && betting == null) {
                betting = race;
            }
            if (race.getState() == Race.State.RUNNING && running == null) {
                running = race;
            }
        }
        if (running != null) {
            lastRunningRaceId = running.getId();
            finishedSinceMillis = 0;
        }

        if (betting != null) {
            fillEntries(data, betting);
            return data;
        }
        if (running != null) {
            fillEntries(data, running);
            return data;
        }

        // ゴール後の結果ホールド（30秒）
        if (lastRunningRaceId != null) {
            Race finished = raceManager.getRace(lastRunningRaceId);
            if (finished != null && finished.getState() == Race.State.FINISHED
                    && !finished.getResults().isEmpty()) {
                long now = System.currentTimeMillis();
                if (finishedSinceMillis == 0) {
                    finishedSinceMillis = now;
                }
                if (now - finishedSinceMillis < RESULT_HOLD_MILLIS) {
                    data.mode = RaceBoardScene.Mode.RESULTS;
                    data.title = finished.getName();
                    data.subText = "結果";
                    List<RaceSimulation.Result> sorted = new ArrayList<>(finished.getResults());
                    sorted.sort((a, b) -> Integer.compare(a.position, b.position));
                    for (RaceSimulation.Result r : sorted) {
                        // 馬データが間引かれて entries に無い場合があるため null を許容する
                        RaceHorse horse = finished.getHorseByNumber(r.horseIndex + 1);
                        data.results.add(new RaceBoardScene.ResultRow(
                                r.position, r.horseIndex + 1, horse == null ? "" : horse.getName()));
                    }
                    return data;
                }
            }
            lastRunningRaceId = null;
            finishedSinceMillis = 0;
        }

        data.mode = RaceBoardScene.Mode.IDLE;
        data.title = "出馬表ボード";
        data.centerText = "レース待機中";
        return data;
    }

    /** 出馬表シーンを組み立てる（単勝オッズと人気は勝率から算出）。 */
    private void fillEntries(RaceBoardScene.Data data, Race race) {
        data.mode = RaceBoardScene.Mode.ENTRIES;
        data.title = race.getName();
        data.subText = race.getDistance() + "m";
        double[] winProbs = raceManager.getBettingManager().winProbabilities(race);
        // 人気 = 勝率の高い順（同率は馬番の若い順）
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < winProbs.length; i++) {
            order.add(i);
        }
        order.sort((a, b) -> {
            int cmp = Double.compare(winProbs[b], winProbs[a]);
            return cmp != 0 ? cmp : Integer.compare(a, b);
        });
        int[] popularity = new int[winProbs.length];
        for (int rank = 0; rank < order.size(); rank++) {
            popularity[order.get(rank)] = rank + 1;
        }
        List<RaceHorse> entries = race.getEntries();
        for (int i = 0; i < entries.size(); i++) {
            RaceHorse horse = entries.get(i);
            data.entries.add(new RaceBoardScene.EntryRow(
                    i + 1,
                    horse.getName(),
                    horse.getStyle().getDisplayName(),
                    OddsCalculator.winOdds(winProbs, i),
                    popularity[i]));
        }
    }

    /** 静止画の変化検知キー（モード・対象レース・行内容が変わったら作り直す）。 */
    private String sceneKey(RaceBoardScene.Data data) {
        StringBuilder sb = new StringBuilder();
        sb.append(data.mode).append('|').append(data.title).append('|')
                .append(data.subText).append('|').append(data.centerText).append('|');
        for (RaceBoardScene.EntryRow row : data.entries) {
            sb.append(row.number).append(':').append(row.name).append(':')
                    .append(row.style).append(':').append(row.winOdds).append(':')
                    .append(row.popularity).append(';');
        }
        for (RaceBoardScene.ResultRow row : data.results) {
            sb.append(row.position).append(':').append(row.number).append(':')
                    .append(row.name).append(';');
        }
        return sb.toString();
    }

    // ============================================================
    // レンダラ接続と永続化（keiba-board.yml）
    // ============================================================

    /** MapView の既定レンダラを外し、このボードのタイルレンダラを付ける。 */
    private void attachRenderer(MapView view, Board board, int col, int row) {
        for (MapRenderer renderer : new ArrayList<>(view.getRenderers())) {
            view.removeRenderer(renderer);
        }
        view.addRenderer(new TileRenderer(board, col, row));
    }

    public void save() {
        FileConfiguration config = new YamlConfiguration();
        List<Map<String, Object>> list = new ArrayList<>();
        for (Board b : boards) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("world", b.worldName);
            map.put("x", b.anchorX);
            map.put("y", b.anchorY);
            map.put("z", b.anchorZ);
            map.put("face", b.face.name());
            map.put("width", b.width);
            map.put("height", b.height);
            List<Integer> ids = new ArrayList<>();
            for (int id : b.mapIds) {
                ids.add(id);
            }
            map.put("maps", ids);
            list.add(map);
        }
        config.set("boards", list);
        try {
            if (!file.getParentFile().exists()) {
                file.getParentFile().mkdirs();
            }
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("keiba-board.yml の保存に失敗: " + e.getMessage());
        }
    }

    public void load() {
        boards.clear();
        if (!file.exists()) {
            return;
        }
        FileConfiguration config = YamlConfiguration.loadConfiguration(file);
        for (Map<?, ?> map : config.getMapList("boards")) {
            try {
                Board b = new Board();
                b.worldName = String.valueOf(map.get("world"));
                b.anchorX = toInt(map.get("x"));
                b.anchorY = toInt(map.get("y"));
                b.anchorZ = toInt(map.get("z"));
                try {
                    b.face = BlockFace.valueOf(String.valueOf(map.get("face")));
                } catch (IllegalArgumentException e) {
                    b.face = BlockFace.NORTH;
                }
                b.width = Math.max(1, toInt(map.get("width")));
                b.height = Math.max(1, toInt(map.get("height")));
                List<Integer> ids = new ArrayList<>();
                if (map.get("maps") instanceof List<?> rawIds) {
                    for (Object o : rawIds) {
                        ids.add(toInt(o));
                    }
                }
                b.mapIds = ids.stream().mapToInt(Integer::intValue).toArray();
                boards.add(b);
                // MapView にレンダラを付け直して復元する
                // （額縁エンティティ自体はワールド保存から自動で戻る）
                for (int i = 0; i < b.mapIds.length; i++) {
                    MapView view = Bukkit.getMap(b.mapIds[i]);
                    if (view == null) {
                        plugin.getLogger().warning("ボードのマップID " + b.mapIds[i]
                                + " が見つかりません（そのタイルは表示されません）");
                        continue;
                    }
                    view.setScale(MapView.Scale.CLOSEST);
                    view.setTrackingPosition(false);
                    view.setLocked(true);
                    attachRenderer(view, b, i % b.width, i / b.width);
                }
            } catch (Exception e) {
                plugin.getLogger().warning("keiba-board.yml の読み込みで1件スキップ: " + e.getMessage());
            }
        }
    }

    private static int toInt(Object value) {
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }

    private static String formatBlock(Block block) {
        return block.getWorld().getName() + " (" + block.getX() + ", "
                + block.getY() + ", " + block.getZ() + ")";
    }
}
