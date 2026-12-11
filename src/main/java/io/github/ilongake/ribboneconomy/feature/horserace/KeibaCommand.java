package io.github.ilongake.ribboneconomy.feature.horserace;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

/**
 * /keiba コマンド。
 *
 * <ul>
 *   <li>/keiba … レース一覧GUI（プレイヤー用）</li>
 *   <li>/keiba mybets … 自分の馬券GUI</li>
 *   <li>/keiba watch [レースID] … 開催中レースの観戦画面（全馬の現在位置を点で表示）</li>
 *   <li>/keiba admin … 管理者サブコマンド（権限 ribboneconomy.keiba.admin）</li>
 * </ul>
 */
public class KeibaCommand implements CommandExecutor, TabCompleter {

    public static final String ADMIN_PERMISSION = "ribboneconomy.keiba.admin";

    private final JavaPlugin plugin;
    private final RaceManager raceManager;
    private final CourseManager courseManager;
    private final KeibaGUI gui;
    private final RaceScreenManager screenManager;
    private final RaceBoardManager boardManager;
    private final AutoRaceScheduler autoScheduler;

    public KeibaCommand(JavaPlugin plugin, RaceManager raceManager, KeibaGUI gui,
                        RaceScreenManager screenManager, RaceBoardManager boardManager,
                        AutoRaceScheduler autoScheduler) {
        this.plugin = plugin;
        this.raceManager = raceManager;
        this.courseManager = raceManager.getCourseManager();
        this.gui = gui;
        this.screenManager = screenManager;
        this.boardManager = boardManager;
        this.autoScheduler = autoScheduler;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length >= 1 && args[0].equalsIgnoreCase("admin")) {
            return handleAdmin(sender, args);
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("このコマンドはプレイヤーのみ使用できます。");
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("mybets")) {
            gui.openMyBets(player);
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("watch")) {
            Race target = null;
            if (args.length >= 2) {
                target = raceManager.findRace(args[1]);
                if (target == null) {
                    player.sendMessage("§c[競馬] レースが見つかりません: " + args[1]);
                    return true;
                }
            } else {
                for (Race race : raceManager.getRaces()) {
                    if (race.getState() == Race.State.RUNNING) {
                        target = race;
                        break;
                    }
                }
            }
            if (target == null || target.getState() != Race.State.RUNNING) {
                player.sendMessage("§c[競馬] 現在開催中のレースはありません");
                return true;
            }
            gui.openWatch(player, target, 0);
            return true;
        }
        gui.openRaceList(player);
        return true;
    }

    // ============================================================
    // 管理者サブコマンド
    // ============================================================

    private boolean handleAdmin(CommandSender sender, String[] args) {
        if (!sender.hasPermission(ADMIN_PERMISSION)) {
            sender.sendMessage("§c権限がありません（" + ADMIN_PERMISSION + "）");
            return true;
        }
        if (args.length < 2) {
            sendAdminHelp(sender);
            return true;
        }
        String sub = args[1].toLowerCase();
        switch (sub) {
            case "create" -> {
                // /keiba admin create <名前> <距離> <クラス> <頭数>
                if (args.length < 6) {
                    sender.sendMessage("§c使い方: /keiba admin create <名前> <距離 1200/1600/2000/2400> <クラス SHINBA/MISHORI/JOKEN/JUSHO> <頭数>");
                    return true;
                }
                String name = args[2];
                int distance;
                int fieldSize;
                try {
                    distance = Integer.parseInt(args[3]);
                    fieldSize = Integer.parseInt(args[5]);
                } catch (NumberFormatException e) {
                    sender.sendMessage("§c距離と頭数は数字で指定してください");
                    return true;
                }
                RaceGrade grade = RaceGrade.fromName(args[4].toUpperCase());
                Race race;
                try {
                    race = raceManager.createRace(name, distance, grade, fieldSize);
                } catch (IllegalArgumentException e) {
                    sender.sendMessage("§c" + e.getMessage());
                    return true;
                }
                if (race == null) {
                    sender.sendMessage("§c距離は 1200 / 1600 / 2000 / 2400 のいずれかにしてください");
                    return true;
                }
                sender.sendMessage("§aレースを作成しました: " + race.getName()
                        + "（ID: " + race.getId() + " / " + race.getDistance() + "m / "
                        + race.getGrade().getDisplayName() + " / " + race.getEntries().size()
                        + "頭 / 馬場: " + Race.goingName(race.getGoingSoftness()) + "）");
                sender.sendMessage("§7次: /keiba admin open " + race.getId() + " で馬券販売開始");
            }
            case "open" -> {
                Race race = findRace(sender, args);
                if (race == null) {
                    return true;
                }
                if (raceManager.openBetting(race)) {
                    sender.sendMessage("§a" + race.getName() + " の馬券販売を開始しました");
                } else {
                    sender.sendMessage("§cこのレースは販売を開始できる状態ではありません（現在: " + race.getState() + "）");
                }
            }
            case "start" -> {
                Race race = findRace(sender, args);
                if (race == null) {
                    return true;
                }
                if (!courseManager.isReady()) {
                    sender.sendMessage("§cコースが未設定です。setstart / setgoal を先に行ってください");
                    return true;
                }
                if (raceManager.startRace(race)) {
                    sender.sendMessage("§a" + race.getName()
                            + " のスタート演出を開始しました（整列→曲→カウントダウン→発走）");
                } else {
                    sender.sendMessage("§cこのレースは発走できる状態ではありません（現在: " + race.getState() + "）");
                }
            }
            case "cancel" -> {
                Race race = findRace(sender, args);
                if (race == null) {
                    return true;
                }
                if (race.getState() == Race.State.FINISHED || race.getState() == Race.State.CANCELLED) {
                    sender.sendMessage("§cこのレースは中止できません（現在: " + race.getState() + "）");
                    return true;
                }
                raceManager.cancelRace(race);
                sender.sendMessage("§a" + race.getName() + " を中止し、馬券を返金しました");
            }
            case "list" -> {
                List<Race> races = raceManager.getRaces();
                if (races.isEmpty()) {
                    sender.sendMessage("§7レースはまだありません");
                    return true;
                }
                for (Race race : races) {
                    sender.sendMessage("§e" + race.getId() + " §f" + race.getName()
                            + " §7" + race.getDistance() + "m / " + race.getGrade().getDisplayName()
                            + " / " + race.getEntries().size() + "頭 / " + race.getState());
                }
            }
            case "setstart" -> {
                Location loc = resolveCourseLocation(sender, args, 2, "setstart");
                if (loc == null) {
                    return true;
                }
                courseManager.setStart(loc);
                sender.sendMessage("§aスタート地点を設定しました: " + formatLoc(loc));
            }
            case "setgoal" -> {
                Location loc = resolveCourseLocation(sender, args, 2, "setgoal");
                if (loc == null) {
                    return true;
                }
                courseManager.setGoal(loc);
                sender.sendMessage("§aゴール地点を設定しました: " + formatLoc(loc));
            }
            case "setwp" -> {
                Location loc = resolveCourseLocation(sender, args, 2, "setwp");
                if (loc == null) {
                    return true;
                }
                courseManager.addWaypoint(loc);
                sender.sendMessage("§aウェイポイントを追加しました: " + formatLoc(loc)
                        + "（現在 " + courseManager.getWaypoints().size() + " 件）");
            }
            case "clearwp" -> {
                courseManager.clearWaypoints();
                sender.sendMessage("§aウェイポイントを全て削除しました");
            }
            case "courseinfo" -> {
                sender.sendMessage("§6=== コース設定 ===");
                sender.sendMessage("§7スタート: " + formatLocOrUnset(courseManager.getStart()));
                sender.sendMessage("§7ゴール　: " + formatLocOrUnset(courseManager.getGoal()));
                List<Location> waypoints = courseManager.getWaypoints();
                sender.sendMessage("§7ウェイポイント: " + waypoints.size() + "件");
                for (int i = 0; i < waypoints.size(); i++) {
                    sender.sendMessage("§7　" + (i + 1) + ": " + formatLoc(waypoints.get(i)));
                }
                sender.sendMessage("§7総延長=" + String.format("%.0f", courseManager.getTotalLength()) + "m"
                        + " / 使用可能=" + (courseManager.isReady() ? "はい" : "いいえ"));
            }
            case "screen" -> handleScreen(sender, args);
            case "board" -> handleBoard(sender, args);
            case "auto" -> handleAuto(sender, args);
            case "balance" -> {
                // /keiba admin balance [試行回数]
                int trials = 1000;
                if (args.length >= 3) {
                    try {
                        trials = Math.max(100, Math.min(20000, Integer.parseInt(args[2])));
                    } catch (NumberFormatException e) {
                        sender.sendMessage("§c試行回数は数字で指定してください");
                        return true;
                    }
                }
                sender.sendMessage("§7バランス検証を開始します（" + trials + "レース）…");
                final int t = trials;
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    String report = BalanceChecker.runCheck(t, 2000, 12, RaceGrade.JOKEN);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        for (String line : report.split("\n")) {
                            sender.sendMessage(line);
                        }
                    });
                });
            }
            default -> sendAdminHelp(sender);
        }
        return true;
    }

    /**
     * 自動レースの管理サブコマンド。
     * <ul>
     *   <li>/keiba admin auto on … 自動レースを開始（ランダム条件のレースが周期的に開催される）</li>
     *   <li>/keiba admin auto off … 自動レースを停止（進行中の周は最後まで進む）</li>
     *   <li>/keiba admin auto（引数なし）… 現在の状態を表示</li>
     * </ul>
     * on/off は keiba-data.yml に永続化され、サーバー再起動後も維持される。
     */
    private void handleAuto(CommandSender sender, String[] args) {
        if (args.length < 3) {
            Race current = autoScheduler.getCurrentRace();
            sender.sendMessage("§6=== 自動レース ===");
            sender.sendMessage("§7状態: " + (autoScheduler.isEnabled() ? "§aON" : "§cOFF")
                    + " §7/ 開催済み: " + autoScheduler.getRaceCounter() + " レース");
            sender.sendMessage("§7サイクル: " + AutoRaceScheduler.CYCLE_SECONDS + "秒ごと"
                    + " / 販売 " + AutoRaceScheduler.BETTING_SECONDS + "秒"
                    + " / 頭数 " + AutoRaceScheduler.MIN_FIELD_SIZE
                    + "〜" + AutoRaceScheduler.MAX_FIELD_SIZE + "頭（条件はランダム）");
            if (current != null) {
                sender.sendMessage("§7進行中: §e" + current.getName()
                        + " §7（" + current.getState() + "）");
            }
            sender.sendMessage("§7切り替え: /keiba admin auto <on|off>");
            return;
        }
        switch (args[2].toLowerCase()) {
            case "on" -> {
                if (autoScheduler.isEnabled()) {
                    sender.sendMessage("§7自動レースはすでに ON です");
                    return;
                }
                if (!courseManager.isReady()) {
                    sender.sendMessage("§e注意: コースが未設定のため、発走できるのは setstart / setgoal の設定後です");
                }
                autoScheduler.setEnabled(true);
                sender.sendMessage("§a自動レースを ON にしました。"
                        + "条件が整い次第、ランダムなレースが自動で始まります");
            }
            case "off" -> {
                if (!autoScheduler.isEnabled()) {
                    sender.sendMessage("§7自動レースはすでに OFF です");
                    return;
                }
                autoScheduler.setEnabled(false);
                Race current = autoScheduler.getCurrentRace();
                if (current != null) {
                    sender.sendMessage("§a自動レースを OFF にしました（進行中の "
                            + current.getName() + " は最後まで進みます）");
                } else {
                    sender.sendMessage("§a自動レースを OFF にしました");
                }
            }
            default -> sender.sendMessage("§c使い方: /keiba admin auto <on|off>");
        }
    }

    /**
     * 大型スクリーンの管理サブコマンド。
     * <ul>
     *   <li>/keiba admin screen create &lt;幅&gt; &lt;高さ&gt; … 見ている壁（約10ブロック以内）を
     *       左上として額縁マップのスクリーンを設置する。サイズ上限なし（幅・高さは任意）</li>
     *   <li>/keiba admin screen create &lt;幅&gt; &lt;高さ&gt; &lt;ワールド名&gt; &lt;x&gt; &lt;y&gt; &lt;z&gt;
     *       &lt;facing&gt; … 座標指定で設置する（コンソール可）。x/y/z は左上の額縁の
     *       ブロック座標、facing は額縁が向く方向（north / south / east / west）</li>
     *   <li>/keiba admin screen remove … 登録済みスクリーンをすべて撤去</li>
     *   <li>/keiba admin screen info … 登録状態（場所・サイズ・マップID）を表示</li>
     * </ul>
     */
    private void handleScreen(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage("§c使い方: /keiba admin screen <create|remove|info>");
            return;
        }
        switch (args[2].toLowerCase()) {
            case "create" -> {
                if (args.length > 5) {
                    // 座標形式（コンソール可）: create <幅> <高さ> <ワールド名> <x> <y> <z> <facing>
                    if (args.length < 10) {
                        sender.sendMessage("§c使い方: /keiba admin screen create <幅> <高さ> <ワールド名> <x> <y> <z> <facing>");
                        return;
                    }
                    createByCoordinates(sender, args, "screen",
                            (world, x, y, z, face, w, h) ->
                                    screenManager.createScreenAt(world, x, y, z, face, w, h));
                    return;
                }
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("§cこの形式はプレイヤーのみ使用できます（見ている壁を基準に設置するため）。"
                            + "コンソールからは座標形式で設置できます");
                    return;
                }
                if (args.length < 5) {
                    sender.sendMessage("§c使い方: /keiba admin screen create <幅> <高さ>（サイズ上限なし）、"
                            + "または座標形式 create <幅> <高さ> <ワールド名> <x> <y> <z> <facing>");
                    return;
                }
                int width;
                int height;
                try {
                    width = Integer.parseInt(args[3]);
                    height = Integer.parseInt(args[4]);
                } catch (NumberFormatException e) {
                    sender.sendMessage("§c幅と高さは整数で指定してください");
                    return;
                }
                if (width < 1 || height < 1) {
                    sender.sendMessage("§c幅と高さは1以上の整数で指定してください");
                    return;
                }
                String error = screenManager.createScreen(player, width, height);
                if (error != null) {
                    sender.sendMessage("§c[競馬] " + error);
                } else {
                    sender.sendMessage("§a大型スクリーンを設置しました（" + width + "×" + height
                            + " = " + (width * height) + "枚）");
                    sender.sendMessage("§7登録状態は /keiba admin screen info で確認できます");
                }
            }
            case "remove" -> {
                int removed = screenManager.removeAllScreens();
                if (removed == 0) {
                    sender.sendMessage("§7登録済みのスクリーンはありません");
                } else {
                    sender.sendMessage("§aスクリーンを " + removed + " 面撤去しました");
                }
            }
            case "info" -> {
                sender.sendMessage("§6=== 大型スクリーン ===");
                for (String line : screenManager.describeScreens()) {
                    sender.sendMessage(line);
                }
            }
            default -> sender.sendMessage("§c使い方: /keiba admin screen <create|remove|info>");
        }
    }

    /**
     * 出馬表ボードの管理サブコマンド。
     * <ul>
     *   <li>/keiba admin board create &lt;幅&gt; &lt;高さ&gt; … 見ている壁（約10ブロック以内）を
     *       左上として額縁マップのボードを設置する。サイズ上限なし（幅・高さは任意）</li>
     *   <li>/keiba admin board create &lt;幅&gt; &lt;高さ&gt; &lt;ワールド名&gt; &lt;x&gt; &lt;y&gt; &lt;z&gt;
     *       &lt;facing&gt; … 座標指定で設置する（コンソール可）。引数の意味はスクリーンと同じ</li>
     *   <li>/keiba admin board remove … 登録済みボードをすべて撤去</li>
     *   <li>/keiba admin board info … 登録状態（場所・サイズ・マップID）を表示</li>
     * </ul>
     * ボードの表示内容（出馬表／結果／待機）はレースの状態に合わせて自動で切り替わる。
     */
    private void handleBoard(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage("§c使い方: /keiba admin board <create|remove|info>");
            return;
        }
        switch (args[2].toLowerCase()) {
            case "create" -> {
                if (args.length > 5) {
                    // 座標形式（コンソール可）: create <幅> <高さ> <ワールド名> <x> <y> <z> <facing>
                    if (args.length < 10) {
                        sender.sendMessage("§c使い方: /keiba admin board create <幅> <高さ> <ワールド名> <x> <y> <z> <facing>");
                        return;
                    }
                    createByCoordinates(sender, args, "board",
                            (world, x, y, z, face, w, h) ->
                                    boardManager.createBoardAt(world, x, y, z, face, w, h));
                    return;
                }
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("§cこの形式はプレイヤーのみ使用できます（見ている壁を基準に設置するため）。"
                            + "コンソールからは座標形式で設置できます");
                    return;
                }
                if (args.length < 5) {
                    sender.sendMessage("§c使い方: /keiba admin board create <幅> <高さ>（サイズ上限なし）、"
                            + "または座標形式 create <幅> <高さ> <ワールド名> <x> <y> <z> <facing>");
                    return;
                }
                int width;
                int height;
                try {
                    width = Integer.parseInt(args[3]);
                    height = Integer.parseInt(args[4]);
                } catch (NumberFormatException e) {
                    sender.sendMessage("§c幅と高さは整数で指定してください");
                    return;
                }
                if (width < 1 || height < 1) {
                    sender.sendMessage("§c幅と高さは1以上の整数で指定してください");
                    return;
                }
                String error = boardManager.createBoard(player, width, height);
                if (error != null) {
                    sender.sendMessage("§c[競馬] " + error);
                } else {
                    sender.sendMessage("§a出馬表ボードを設置しました（" + width + "×" + height
                            + " = " + (width * height) + "枚）");
                    sender.sendMessage("§7登録状態は /keiba admin board info で確認できます");
                }
            }
            case "remove" -> {
                int removed = boardManager.removeAllBoards();
                if (removed == 0) {
                    sender.sendMessage("§7登録済みのボードはありません");
                } else {
                    sender.sendMessage("§aボードを " + removed + " 面撤去しました");
                }
            }
            case "info" -> {
                sender.sendMessage("§6=== 出馬表ボード ===");
                for (String line : boardManager.describeBoards()) {
                    sender.sendMessage(line);
                }
            }
            default -> sender.sendMessage("§c使い方: /keiba admin board <create|remove|info>");
        }
    }

    /** 座標形式の設置処理（スクリーン／ボード共通の受け口）。 */
    @FunctionalInterface
    private interface FramePlacer {
        /** @return エラーメッセージ。成功時は null */
        String place(World world, int x, int y, int z, BlockFace face, int width, int height);
    }

    /**
     * screen / board の create 座標形式を処理する（コンソールからも実行できる）。
     *
     * <p>引数の並びは両コマンド共通：
     * args[3]=幅、args[4]=高さ、args[5]=ワールド名、args[6]=x、args[7]=y、
     * args[8]=z、args[9]=facing。x/y/z は左上になる額縁のブロック座標（整数）、
     * facing は額縁が向く方向（観客側、north / south / east / west）。
     * ワールド・座標・向きの検証で問題があれば、その旨を送信して何も設置しない。
     * 壁の検証と設置はマネージャ側（プレイヤー形式と共通処理）が行う。</p>
     *
     * @param kind "screen" または "board"（メッセージの出し分け用）
     */
    private void createByCoordinates(CommandSender sender, String[] args, String kind,
                                     FramePlacer placer) {
        String label = kind.equals("screen") ? "大型スクリーン" : "出馬表ボード";
        int width;
        int height;
        int x;
        int y;
        int z;
        try {
            width = Integer.parseInt(args[3]);
            height = Integer.parseInt(args[4]);
            x = Integer.parseInt(args[6]);
            y = Integer.parseInt(args[7]);
            z = Integer.parseInt(args[8]);
        } catch (NumberFormatException e) {
            sender.sendMessage("§c幅・高さと座標は整数で指定してください");
            return;
        }
        if (width < 1 || height < 1) {
            sender.sendMessage("§c幅と高さは1以上の整数で指定してください");
            return;
        }
        World world = Bukkit.getWorld(args[5]);
        if (world == null) {
            sender.sendMessage("§cワールドが見つかりません: " + args[5]);
            return;
        }
        BlockFace face = parseFacing(args[9]);
        if (face == null) {
            sender.sendMessage("§c向き（facing）は north / south / east / west のいずれかで指定してください: "
                    + args[9]);
            return;
        }
        String error = placer.place(world, x, y, z, face, width, height);
        if (error != null) {
            sender.sendMessage("§c[競馬] " + error);
            return;
        }
        sender.sendMessage("§a" + label + "を設置しました（" + width + "×" + height
                + " = " + (width * height) + "枚）");
        sender.sendMessage("§7場所: " + world.getName() + " (" + x + ", " + y + ", " + z + ")"
                + " 向き=" + face.name().toLowerCase());
        sender.sendMessage("§7登録状態は /keiba admin " + kind + " info で確認できます");
    }

    /** facing 文字列（north / south / east / west、大文字小文字不問）を BlockFace に変換する。不正なら null。 */
    private static BlockFace parseFacing(String value) {
        return switch (value.toLowerCase()) {
            case "north" -> BlockFace.NORTH;
            case "south" -> BlockFace.SOUTH;
            case "east" -> BlockFace.EAST;
            case "west" -> BlockFace.WEST;
            default -> null;
        };
    }

    private Race findRace(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage("§cレースIDまたは名前を指定してください（/keiba admin list で確認）");
            return null;
        }
        Race race = raceManager.findRace(args[2]);
        if (race == null) {
            sender.sendMessage("§cレースが見つかりません: " + args[2]);
        }
        return race;
    }

    private void sendAdminHelp(CommandSender sender) {
        sender.sendMessage("§6=== /keiba admin ===");
        sender.sendMessage("§e/keiba admin create <名前> <距離> <クラス> <頭数> §7- レース作成（NPC馬を生成）");
        sender.sendMessage("§e/keiba admin open <ID> §7- 馬券販売開始");
        sender.sendMessage("§e/keiba admin start <ID> §7- 発走");
        sender.sendMessage("§e/keiba admin cancel <ID> §7- 中止（全額返金）");
        sender.sendMessage("§e/keiba admin list §7- レース一覧");
        sender.sendMessage("§e/keiba admin setstart / setgoal / setwp §7- コース地点設定（引数なし=現在位置）");
        sender.sendMessage("§e/keiba admin setstart [ワールド名] <x> <y> <z> §7- 座標指定（コンソール可、setgoal / setwp も同様）");
        sender.sendMessage("§e/keiba admin clearwp / courseinfo §7- ウェイポイント消去 / コース確認");
        sender.sendMessage("§e/keiba admin screen create <幅> <高さ> §7- 見ている壁に大型スクリーンを設置（サイズ上限なし・幅/高さは任意）");
        sender.sendMessage("§e/keiba admin screen create <幅> <高さ> <ワールド名> <x> <y> <z> <facing> §7- 座標指定でスクリーンを設置（コンソール可、x/y/z=左上の額縁の位置、facing=額縁の向き）");
        sender.sendMessage("§e/keiba admin screen remove / info §7- スクリーンの全撤去 / 登録状態の確認");
        sender.sendMessage("§e/keiba admin board create <幅> <高さ> §7- 見ている壁に出馬表ボードを設置（サイズ上限なし・幅/高さは任意）");
        sender.sendMessage("§e/keiba admin board create <幅> <高さ> <ワールド名> <x> <y> <z> <facing> §7- 座標指定でボードを設置（コンソール可、引数の意味はスクリーンと同じ）");
        sender.sendMessage("§e/keiba admin board remove / info §7- ボードの全撤去 / 登録状態の確認");
        sender.sendMessage("§e/keiba admin balance [試行回数] §7- 勝率バランス検証");
        sender.sendMessage("§e/keiba admin auto <on|off> §7- 自動レース（ランダム条件・5分ごと）の開始/停止（引数なし=状態表示）");
    }

    /**
     * コース地点コマンド（setstart / setgoal / setwp）の対象 Location を解決する。
     *
     * <ul>
     *   <li>座標引数なし: プレイヤーなら実行者の現在位置。コンソールはエラー</li>
     *   <li>{@code <x> <y> <z>}: ワールドはプレイヤーなら実行者のワールド、
     *       コンソールならサーバーの最初のワールド（通常ワールド）</li>
     *   <li>{@code <ワールド名> <x> <y> <z>}: 指定ワールドの座標</li>
     * </ul>
     *
     * <p>座標は小数可。yaw / pitch はコース側で進行方向から決まるため不要。
     * 解決できない場合はエラーメッセージを送信して null を返す。</p>
     *
     * @param offset 座標引数の開始位置（args の index）
     * @param sub    サブコマンド名（エラーメッセージ用）
     */
    private Location resolveCourseLocation(CommandSender sender, String[] args, int offset, String sub) {
        int remaining = args.length - offset;
        String usage = "§c使い方: /keiba admin " + sub + " [ワールド名] <x> <y> <z>"
                + "（引数なしの場合は実行者の現在位置。コンソールでは座標指定が必須です）";
        if (remaining == 0) {
            if (sender instanceof Player player) {
                return player.getLocation();
            }
            sender.sendMessage(usage);
            return null;
        }
        if (remaining != 3 && remaining != 4) {
            sender.sendMessage(usage);
            return null;
        }
        World world;
        int coordStart;
        if (remaining == 4) {
            world = Bukkit.getWorld(args[offset]);
            if (world == null) {
                sender.sendMessage("§cワールドが見つかりません: " + args[offset]);
                return null;
            }
            coordStart = offset + 1;
        } else if (sender instanceof Player player) {
            world = player.getWorld();
            coordStart = offset;
        } else {
            if (Bukkit.getWorlds().isEmpty()) {
                sender.sendMessage("§cワールドが存在しません");
                return null;
            }
            world = Bukkit.getWorlds().get(0);
            coordStart = offset;
        }
        try {
            double x = Double.parseDouble(args[coordStart]);
            double y = Double.parseDouble(args[coordStart + 1]);
            double z = Double.parseDouble(args[coordStart + 2]);
            return new Location(world, x, y, z);
        } catch (NumberFormatException e) {
            sender.sendMessage("§c座標は数字で指定してください");
            return null;
        }
    }

    /** 地点の表示（ワールド名と座標）。 */
    private String formatLoc(Location loc) {
        String worldName = loc.getWorld() != null ? loc.getWorld().getName() : "?";
        return String.format("%s (%.1f, %.1f, %.1f)", worldName, loc.getX(), loc.getY(), loc.getZ());
    }

    /** 地点の表示（未設定ならその旨）。 */
    private String formatLocOrUnset(Location loc) {
        return loc == null ? "未設定" : formatLoc(loc);
    }

    // ============================================================
    // タブ補完
    // ============================================================

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> result = new ArrayList<>();
        if (args.length == 1) {
            result.add("mybets");
            result.add("watch");
            if (sender.hasPermission(ADMIN_PERMISSION)) {
                result.add("admin");
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("watch")) {
            for (Race race : raceManager.getRaces()) {
                if (race.getState() == Race.State.RUNNING) {
                    result.add(race.getId());
                }
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("admin")) {
            result.addAll(List.of("create", "open", "start", "cancel", "list",
                    "setstart", "setgoal", "setwp", "clearwp", "courseinfo", "screen", "board", "balance", "auto"));
        } else if (args.length == 3 && args[0].equalsIgnoreCase("admin")
                && args[1].equalsIgnoreCase("auto")) {
            result.addAll(List.of("on", "off"));
        } else if (args.length == 3 && args[0].equalsIgnoreCase("admin")
                && (args[1].equalsIgnoreCase("screen") || args[1].equalsIgnoreCase("board"))) {
            result.addAll(List.of("create", "remove", "info"));
        } else if (args.length == 4 && args[0].equalsIgnoreCase("admin")
                && (args[1].equalsIgnoreCase("screen") || args[1].equalsIgnoreCase("board"))
                && args[2].equalsIgnoreCase("create")) {
            result.addAll(List.of("2", "4", "6", "8"));
        } else if (args.length == 5 && args[0].equalsIgnoreCase("admin")
                && (args[1].equalsIgnoreCase("screen") || args[1].equalsIgnoreCase("board"))
                && args[2].equalsIgnoreCase("create")) {
            result.addAll(List.of("1", "2", "3", "4"));
        } else if (args.length == 6 && args[0].equalsIgnoreCase("admin")
                && (args[1].equalsIgnoreCase("screen") || args[1].equalsIgnoreCase("board"))
                && args[2].equalsIgnoreCase("create")) {
            // 座標形式のワールド名
            for (World world : Bukkit.getWorlds()) {
                result.add(world.getName());
            }
        } else if (args.length >= 7 && args.length <= 9 && args[0].equalsIgnoreCase("admin")
                && (args[1].equalsIgnoreCase("screen") || args[1].equalsIgnoreCase("board"))
                && args[2].equalsIgnoreCase("create")) {
            // 座標形式の x / y / z: プレイヤーが見ているブロックの座標を候補にする
            if (sender instanceof Player player) {
                Block block = player.getTargetBlockExact(10);
                if (block != null) {
                    result.add(String.valueOf(args.length == 7 ? block.getX()
                            : args.length == 8 ? block.getY() : block.getZ()));
                }
            }
        } else if (args.length == 10 && args[0].equalsIgnoreCase("admin")
                && (args[1].equalsIgnoreCase("screen") || args[1].equalsIgnoreCase("board"))
                && args[2].equalsIgnoreCase("create")) {
            result.addAll(List.of("north", "south", "east", "west"));
        } else if (args.length == 3 && args[0].equalsIgnoreCase("admin")
                && (args[1].equalsIgnoreCase("open") || args[1].equalsIgnoreCase("start")
                || args[1].equalsIgnoreCase("cancel"))) {
            for (Race race : raceManager.getRaces()) {
                result.add(race.getId());
            }
        } else if (args.length == 4 && args[0].equalsIgnoreCase("admin") && args[1].equalsIgnoreCase("create")) {
            result.addAll(List.of("1200", "1600", "2000", "2400"));
        } else if (args.length == 5 && args[0].equalsIgnoreCase("admin") && args[1].equalsIgnoreCase("create")) {
            result.addAll(List.of("SHINBA", "MISHORI", "JOKEN", "JUSHO"));
        } else if (args.length == 6 && args[0].equalsIgnoreCase("admin") && args[1].equalsIgnoreCase("create")) {
            result.addAll(List.of("8", "10"));
        }
        String last = args[args.length - 1].toLowerCase();
        result.removeIf(s -> !s.toLowerCase().startsWith(last));
        return result;
    }
}
