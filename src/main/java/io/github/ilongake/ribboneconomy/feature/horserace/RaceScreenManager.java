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
import java.util.Locale;
import java.util.Map;

/**
 * 大型スクリーン（GPSライブ中継）の管理。
 *
 * <p>競馬場の壁に額縁マップをグリッド状に並べたスクリーンに、レース中の
 * 全馬の位置を、画面に固定した直線トラック帯の上に進捗割合の色付きドットで
 * リアルタイム表示する。3D映像そのものの中継はバニラでは不可能なため、
 * GPS形式の中継になっている。
 * 観客は不特定多数なので、表示先は購入者ではなくスクリーンそのもの。</p>
 *
 * <ul>
 *   <li>設置は /keiba admin screen create（見ている壁が左上基準）。
 *       座標指定形式（左上の額縁の座標＋向きを指定、コンソール可）もある。
 *       登録情報と各タイルのマップIDは keiba-screen.yml に保存し、
 *       起動時に MapView へレンダラを付け直して復元する
 *       （額縁エンティティ自体はワールドに保存される）</li>
 *   <li>額縁は輝く額縁（Glow Item Frame）で設置する（地図が周囲の
 *       明るさに影響されず明るく表示される）。旧仕様の通常の額縁で
 *       設置済みのタイルは、起動後の更新タスクが検出次第、同じ位置・
 *       向き・同じ地図のまま輝く額縁へ自動で置き換える
 *       （運営が設置し直す必要はない）</li>
 *   <li>描画はシーン全体を1枚の BufferedImage に描き（{@link RaceScreenScene}）、
 *       タイルごとの MapRenderer が自分の領域だけを切り取って描く。
 *       レース中は5tickごとにシーンを作り直し、バージョンカウンタが
 *       変わったタイルだけが再描画される。待機中は静止画のまま</li>
 *   <li>ゴール後は最終順位の上位3頭を30秒表示してから待機画面に戻る</li>
 * </ul>
 */
public class RaceScreenManager {

    /** マップ1タイルのピクセル数。 */
    private static final int TILE_PX = 128;
    /** 設置時のレイキャスト到達距離（ブロック）。 */
    private static final double REACH = 10.0;
    /** 画面更新タスクの間隔（tick）。位置ゲージと同じ。 */
    private static final long UPDATE_TICKS = 5L;
    /** ゴール後に結果を表示し続ける時間（ミリ秒）。 */
    private static final long RESULT_HOLD_MILLIS = 30_000L;

    private final JavaPlugin plugin;
    private final RaceManager raceManager;
    private final CourseManager courseManager;
    private final File file;
    private final List<Screen> screens = new ArrayList<>();
    private BukkitTask task;

    // 表示状態の追跡（ゴール後ホールド用）
    private String lastRunningRaceId;
    private long finishedSinceMillis;

    /** スクリーン1面分の登録情報と描画状態。 */
    private static final class Screen {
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
        private final Screen screen;
        private final int col;
        private final int row;
        private long drawnVersion = -1;

        TileRenderer(Screen screen, int col, int row) {
            this.screen = screen;
            this.col = col;
            this.row = row;
        }

        @Override
        public void render(MapView view, MapCanvas canvas, Player player) {
            BufferedImage image = screen.image;
            if (image == null || screen.version == drawnVersion) {
                return;
            }
            canvas.drawImage(0, 0,
                    image.getSubimage(col * TILE_PX, row * TILE_PX, TILE_PX, TILE_PX));
            drawnVersion = screen.version;
        }
    }

    public RaceScreenManager(JavaPlugin plugin, RaceManager raceManager, CourseManager courseManager) {
        this.plugin = plugin;
        this.raceManager = raceManager;
        this.courseManager = courseManager;
        this.file = new File(plugin.getDataFolder(), "keiba-screen.yml");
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

    public boolean hasScreens() {
        return !screens.isEmpty();
    }

    // ============================================================
    // 設置・撤去・情報
    // ============================================================

    /**
     * プレイヤーが見ている壁ブロックを左上としてスクリーンを設置する。
     *
     * @return エラーメッセージ。成功時は null
     */
    public String createScreen(Player player, int width, int height) {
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
        return placeScreen(trace.getHitBlock(), face, width, height);
    }

    /**
     * 座標指定でスクリーンを設置する（コンソールからも実行できる形式）。
     *
     * <p>(frameX, frameY, frameZ) は左上になる「額縁」のブロック座標、
     * face は額縁が向く方向（観客側）。額縁は壁の face 側の面に付くので、
     * 壁アンカーは額縁座標から face 方向に1つ戻したブロックになる。
     * そこから先のグリッド計算（右方向・下方向）はプレイヤー形式と同一で、
     * 左上の額縁はちょうど指定座標に来る。</p>
     *
     * @return エラーメッセージ。成功時は null
     */
    public String createScreenAt(World world, int frameX, int frameY, int frameZ,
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
        return placeScreen(anchor, face, width, height);
    }

    /**
     * 壁ブロック（左上）と面を指定してスクリーンを設置する共通処理。
     * 全タイル分の壁・前面を先に検証し、問題があれば何も設置しない。
     *
     * @return エラーメッセージ。成功時は null
     */
    private String placeScreen(Block anchor, BlockFace face, int width, int height) {
        // サイズ上限は設けない（幅・高さとも任意）。正の整数であることだけ検証する。
        // 巨大なスクリーンはその分マップIDを消費し、描画コストも増える点に注意。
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

        Screen screen = new Screen();
        screen.worldName = world.getName();
        screen.anchorX = anchor.getX();
        screen.anchorY = anchor.getY();
        screen.anchorZ = anchor.getZ();
        screen.face = face;
        screen.width = width;
        screen.height = height;
        screen.mapIds = new int[width * height];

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
                attachRenderer(view, screen, col, row);
                screen.mapIds[index] = view.getId();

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
        screens.add(screen);
        save();
        // 設置直後から待機画面が見えるよう、その場で1回描く
        repaintAll(true);
        return null;
    }

    /**
     * 登録済みスクリーンをすべて撤去する（額縁と登録を消す）。
     * マップID自体は Bukkit の仕様で削除できないため消費されたまま残る。
     *
     * @return 撤去したスクリーン数
     */
    public int removeAllScreens() {
        int count = screens.size();
        for (Screen screen : screens) {
            World world = Bukkit.getWorld(screen.worldName);
            if (world == null) {
                continue;
            }
            java.util.Set<Integer> ids = new java.util.HashSet<>();
            for (int id : screen.mapIds) {
                ids.add(id);
            }
            int rightX = screen.face.getModZ();
            int rightZ = -screen.face.getModX();
            for (int row = 0; row < screen.height; row++) {
                for (int col = 0; col < screen.width; col++) {
                    Block wall = world.getBlockAt(
                            screen.anchorX + rightX * col,
                            screen.anchorY - row,
                            screen.anchorZ + rightZ * col);
                    Block front = wall.getRelative(screen.face);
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
        screens.clear();
        save();
        return count;
    }

    /** 登録状態の表示行（info コマンド用）。 */
    public List<String> describeScreens() {
        List<String> lines = new ArrayList<>();
        if (screens.isEmpty()) {
            lines.add("§7スクリーンは登録されていません");
            return lines;
        }
        for (int i = 0; i < screens.size(); i++) {
            Screen s = screens.get(i);
            StringBuilder ids = new StringBuilder();
            for (int j = 0; j < s.mapIds.length; j++) {
                if (j > 0) {
                    ids.append(", ");
                }
                ids.append(s.mapIds[j]);
            }
            lines.add("§e" + (i + 1) + ". §f" + s.worldName
                    + " (" + s.anchorX + ", " + s.anchorY + ", " + s.anchorZ + ")"
                    + " §7向き=" + s.face + " / " + s.width + "×" + s.height
                    + "（" + s.mapIds.length + "枚）");
            lines.add("§7　マップID: " + ids);
        }
        return lines;
    }

    // ============================================================
    // 画面更新
    // ============================================================

    private void tick() {
        if (screens.isEmpty()) {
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
        for (Screen s : screens) {
            World world = Bukkit.getWorld(s.worldName);
            if (world == null) {
                continue;
            }
            if (s.glowDone == null || s.glowDone.length != s.mapIds.length) {
                s.glowDone = new boolean[s.mapIds.length];
            }
            int rightX = s.face.getModZ();
            int rightZ = -s.face.getModX();
            for (int row = 0; row < s.height; row++) {
                for (int col = 0; col < s.width; col++) {
                    int index = row * s.width + col;
                    if (index >= s.mapIds.length || s.glowDone[index]) {
                        continue;
                    }
                    Block wall = world.getBlockAt(
                            s.anchorX + rightX * col,
                            s.anchorY - row,
                            s.anchorZ + rightZ * col);
                    Block front = wall.getRelative(s.face);
                    if (!world.isChunkLoaded(front.getX() >> 4, front.getZ() >> 4)) {
                        continue; // チャンク未読込のタイルは次回 tick で再挑戦
                    }
                    for (Entity entity : front.getWorld().getNearbyEntities(
                            front.getLocation().add(0.5, 0.5, 0.5), 0.75, 0.75, 0.75)) {
                        if (!(entity instanceof ItemFrame frame)
                                || frame.getItem().getType() != Material.FILLED_MAP
                                || !(frame.getItem().getItemMeta() instanceof MapMeta meta)
                                || !meta.hasMapView() || meta.getMapView() == null
                                || meta.getMapView().getId() != s.mapIds[index]) {
                            continue;
                        }
                        if (entity instanceof GlowItemFrame) {
                            s.glowDone[index] = true;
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
                            s.glowDone[index] = true;
                        }
                        break;
                    }
                }
            }
        }
    }

    /**
     * 現在のレース状態からシーンを決め、必要なスクリーンだけ描き直す。
     *
     * @param force 状態が同じでも描き直す（設置直後用）
     */
    private void repaintAll(boolean force) {
        RaceScreenScene.Data data = buildSceneData();
        String key = sceneKey(data);
        for (Screen screen : screens) {
            if (!force && data.mode != RaceScreenScene.Mode.RUNNING
                    && key.equals(screen.sceneKey)) {
                continue; // 静止画は作り直さない
            }
            screen.image = RaceScreenScene.render(
                    screen.width * TILE_PX, screen.height * TILE_PX, data);
            screen.version++;
            screen.sceneKey = key;
        }
    }

    /** いま表示すべきシーンの入力データを組み立てる。 */
    private RaceScreenScene.Data buildSceneData() {
        RaceScreenScene.Data data = new RaceScreenScene.Data();
        // コース形状そのものは描かない（固定の直線トラック帯で表示する）。
        // シーンには「コース設定済みか」だけを渡す
        data.courseReady = courseManager.isReady();

        Race running = null;
        Race betting = null;
        for (Race race : raceManager.getRaces()) {
            if (race.getState() == Race.State.RUNNING && running == null) {
                running = race;
            }
            if (race.getState() == Race.State.BETTING && betting == null) {
                betting = race;
            }
        }

        long now = System.currentTimeMillis();
        if (running != null) {
            lastRunningRaceId = running.getId();
            finishedSinceMillis = 0;
            data.mode = RaceScreenScene.Mode.RUNNING;
            data.title = running.getName();
            double[] fractions = raceManager.getRaceProgress(running.getId());
            double[] speeds = raceManager.getRaceSpeeds(running.getId());
            double leader = 0.0;
            int leaderIndex = -1;
            if (fractions != null) {
                for (int i = 0; i < fractions.length; i++) {
                    double f = Math.max(0.0, Math.min(1.0, fractions[i]));
                    if (fractions[i] > leader || leaderIndex < 0) {
                        leader = f;
                        leaderIndex = i;
                    }
                    data.dots.add(new RaceScreenScene.Dot(i + 1, f));
                }
                // 先頭3頭（順位・馬番・馬名・単勝オッズ）
                List<Integer> order = new ArrayList<>();
                for (int i = 0; i < fractions.length; i++) {
                    order.add(i);
                }
                order.sort((a, b) -> {
                    int cmp = Double.compare(fractions[b], fractions[a]);
                    return cmp != 0 ? cmp : Integer.compare(a, b);
                });
                double[] winProbs = raceManager.getBettingManager().winProbabilities(running);
                int show = Math.min(3, order.size());
                for (int pos = 1; pos <= show; pos++) {
                    int idx = order.get(pos - 1);
                    data.leaders.add(new RaceScreenScene.LeaderRow(
                            pos, idx + 1,
                            running.getEntries().get(idx).getName(),
                            OddsCalculator.winOdds(winProbs, idx)));
                }
            }
            long remaining = Math.round((1.0 - leader) * running.getDistance());
            data.subText = "残り " + String.format(Locale.US, "%,d", remaining) + "m";
            // 先頭馬の速度（シミュレーションは m/s なので km/h へ換算）
            if (speeds != null && leaderIndex >= 0 && leaderIndex < speeds.length) {
                data.speedText = String.format(Locale.US, "%.1f km/h", speeds[leaderIndex] * 3.6);
            }
            // 発走カウントダウン中は数字をコース図の中央に大きく出す
            int countdown = raceManager.getCountdownNumber(running.getId());
            if (countdown > 0) {
                data.bigCenterText = String.valueOf(countdown);
            }
            return data;
        }

        // ゴール後の結果ホールド（30秒）
        if (lastRunningRaceId != null) {
            Race finished = raceManager.getRace(lastRunningRaceId);
            if (finished != null && finished.getState() == Race.State.FINISHED
                    && !finished.getResults().isEmpty()) {
                if (finishedSinceMillis == 0) {
                    finishedSinceMillis = now;
                }
                if (now - finishedSinceMillis < RESULT_HOLD_MILLIS) {
                    data.mode = RaceScreenScene.Mode.FINISHED;
                    data.title = finished.getName();
                    data.subText = "結果確定";
                    // 結果表示でも帯＋ドットは同じ方式（全頭ゴール済み＝進捗1.0）
                    for (RaceSimulation.Result r : finished.getResults()) {
                        data.dots.add(new RaceScreenScene.Dot(r.horseIndex + 1, 1.0));
                    }
                    List<RaceSimulation.Result> sorted = new ArrayList<>(finished.getResults());
                    sorted.sort((a, b) -> Integer.compare(a.position, b.position));
                    int show = Math.min(3, sorted.size());
                    for (int i = 0; i < show; i++) {
                        RaceSimulation.Result r = sorted.get(i);
                        // 馬データが間引かれて entries に無い場合があるため null を許容する
                        RaceHorse horse = finished.getHorseByNumber(r.horseIndex + 1);
                        data.results.add(new RaceScreenScene.ResultRow(
                                r.horseIndex + 1,
                                r.position + "着 " + (r.horseIndex + 1) + "番"
                                        + (horse == null ? "" : " " + horse.getName())));
                    }
                    return data;
                }
            }
            lastRunningRaceId = null;
            finishedSinceMillis = 0;
        }

        if (!courseManager.isReady()) {
            data.mode = RaceScreenScene.Mode.NO_COURSE;
            data.title = "競馬スクリーン";
            return data;
        }
        if (betting != null) {
            data.mode = RaceScreenScene.Mode.BETTING;
            data.title = betting.getName();
            data.subText = "馬券販売中";
            data.centerText = betting.getEntries().size() + "頭立て " + betting.getDistance() + "m";
            return data;
        }
        data.mode = RaceScreenScene.Mode.IDLE;
        data.title = "競馬スクリーン";
        data.centerText = "レース待機中";
        return data;
    }

    /** 静止画の変化検知キー（モード・対象レース・表示内容が変わったら作り直す）。 */
    private String sceneKey(RaceScreenScene.Data data) {
        StringBuilder sb = new StringBuilder();
        sb.append(data.mode).append('|').append(data.title).append('|')
                .append(data.subText).append('|').append(data.centerText).append('|')
                .append(data.courseReady).append('|');
        for (RaceScreenScene.Dot dot : data.dots) {
            sb.append(dot.number).append(':').append(dot.fraction).append(';');
        }
        for (RaceScreenScene.ResultRow row : data.results) {
            sb.append(row.number).append(':').append(row.text).append(';');
        }
        return sb.toString();
    }

    // ============================================================
    // レンダラ接続と永続化（keiba-screen.yml）
    // ============================================================

    /** MapView の既定レンダラを外し、このスクリーンのタイルレンダラを付ける。 */
    private void attachRenderer(MapView view, Screen screen, int col, int row) {
        for (MapRenderer renderer : new ArrayList<>(view.getRenderers())) {
            view.removeRenderer(renderer);
        }
        view.addRenderer(new TileRenderer(screen, col, row));
    }

    public void save() {
        FileConfiguration config = new YamlConfiguration();
        List<Map<String, Object>> list = new ArrayList<>();
        for (Screen s : screens) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("world", s.worldName);
            map.put("x", s.anchorX);
            map.put("y", s.anchorY);
            map.put("z", s.anchorZ);
            map.put("face", s.face.name());
            map.put("width", s.width);
            map.put("height", s.height);
            List<Integer> ids = new ArrayList<>();
            for (int id : s.mapIds) {
                ids.add(id);
            }
            map.put("maps", ids);
            list.add(map);
        }
        config.set("screens", list);
        try {
            if (!file.getParentFile().exists()) {
                file.getParentFile().mkdirs();
            }
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("keiba-screen.yml の保存に失敗: " + e.getMessage());
        }
    }

    public void load() {
        screens.clear();
        if (!file.exists()) {
            return;
        }
        FileConfiguration config = YamlConfiguration.loadConfiguration(file);
        for (Map<?, ?> map : config.getMapList("screens")) {
            try {
                Screen s = new Screen();
                s.worldName = String.valueOf(map.get("world"));
                s.anchorX = toInt(map.get("x"));
                s.anchorY = toInt(map.get("y"));
                s.anchorZ = toInt(map.get("z"));
                try {
                    s.face = BlockFace.valueOf(String.valueOf(map.get("face")));
                } catch (IllegalArgumentException e) {
                    s.face = BlockFace.NORTH;
                }
                s.width = Math.max(1, toInt(map.get("width")));
                s.height = Math.max(1, toInt(map.get("height")));
                List<Integer> ids = new ArrayList<>();
                if (map.get("maps") instanceof List<?> rawIds) {
                    for (Object o : rawIds) {
                        ids.add(toInt(o));
                    }
                }
                s.mapIds = ids.stream().mapToInt(Integer::intValue).toArray();
                screens.add(s);
                // MapView にレンダラを付け直して復元する
                // （額縁エンティティ自体はワールド保存から自動で戻る）
                for (int i = 0; i < s.mapIds.length; i++) {
                    MapView view = Bukkit.getMap(s.mapIds[i]);
                    if (view == null) {
                        plugin.getLogger().warning("スクリーンのマップID " + s.mapIds[i]
                                + " が見つかりません（そのタイルは表示されません）");
                        continue;
                    }
                    view.setScale(MapView.Scale.CLOSEST);
                    view.setTrackingPosition(false);
                    view.setLocked(true);
                    attachRenderer(view, s, i % s.width, i / s.width);
                }
            } catch (Exception e) {
                plugin.getLogger().warning("keiba-screen.yml の読み込みで1件スキップ: " + e.getMessage());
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
