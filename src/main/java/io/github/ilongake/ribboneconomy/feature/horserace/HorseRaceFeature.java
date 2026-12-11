package io.github.ilongake.ribboneconomy.feature.horserace;

import io.github.ilongake.ribboneconomy.core.EconomyService;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * 競馬機能の組み立て（JobsFeature と同じ流儀）。
 * マネージャ群を生成し、リスナーと /keiba コマンドを登録する。
 */
public class HorseRaceFeature {

    private final JavaPlugin plugin;
    private final EconomyService economy;
    private final CourseManager courseManager;
    private final BettingManager bettingManager;
    private final RaceManager raceManager;
    private final KeibaGUI gui;
    private final RaceSidebarBoard sidebarBoard;
    private final RaceScreenManager screenManager;
    private final RaceBoardManager boardManager;
    private final AutoRaceScheduler autoScheduler;

    public HorseRaceFeature(JavaPlugin plugin, EconomyService economy) {
        this.plugin = plugin;
        this.economy = economy;
        // マップ描画用フォント（同梱の M PLUS 1p）を先に読み込んでおく。
        // 失敗しても警告ログのみで、描画側は SansSerif にフォールバックする。
        MapFont.init(plugin.getLogger());
        this.courseManager = new CourseManager(plugin);
        this.bettingManager = new BettingManager(plugin, economy);
        this.raceManager = new RaceManager(plugin, bettingManager, courseManager);
        this.autoScheduler = new AutoRaceScheduler(plugin, raceManager);
        this.gui = new KeibaGUI(plugin, raceManager);
        this.sidebarBoard = new RaceSidebarBoard(plugin, raceManager);
        this.screenManager = new RaceScreenManager(plugin, raceManager, courseManager);
        this.boardManager = new RaceBoardManager(plugin, raceManager);

        // 発走時に、そのレースの馬券購入者（オンライン全員）のサイドバー
        // （スコアボード）にGPS風の順位表示を出す。中止時は即座に止める。
        // 観戦画面（GUI）は自動では開かず、/keiba watch や出馬表のボタンから
        // 任意で開く補助機能として残してある。
        raceManager.setRaceStartListener(race -> {
            sidebarBoard.start(race);
        });
        raceManager.setRaceCancelListener(race -> {
            sidebarBoard.stop(race.getId());
        });
    }

    public void horseRaceBootstrap() {
        // GUIリスナー
        plugin.getServer()
                .getPluginManager()
                .registerEvents(
                        new KeibaGUIListener(gui),
                        plugin
                );

        // サイドバー表示のリスナー（ログアウト時の後片付け）
        plugin.getServer()
                .getPluginManager()
                .registerEvents(
                        sidebarBoard,
                        plugin
                );

        // 大型スクリーン（GPSライブ中継）の画面更新タスク
        screenManager.start();

        // 出馬表ボードの画面更新タスク
        boardManager.start();

        // 自動レースの周期チェック（ON のまま再起動した場合はサイクルを再開する）
        autoScheduler.start();

        // /keiba コマンド（plugin.yml に commands.keiba が必要）
        PluginCommand command = plugin.getCommand("keiba");
        if (command != null) {
            KeibaCommand executor = new KeibaCommand(plugin, raceManager, gui, screenManager, boardManager, autoScheduler);
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        } else {
            plugin.getLogger().warning("plugin.yml に keiba コマンドが定義されていないため、"
                    + "/keiba は登録されませんでした");
        }
    }

    /** プラグイン停止時の後片付け（開催中レースの中止・返金とデータ保存）。 */
    public void shutdown() {
        autoScheduler.stop();
        sidebarBoard.stopAll();
        screenManager.shutdown();
        boardManager.shutdown();
        raceManager.shutdown();
    }

    public RaceManager getRaceManager() {
        return raceManager;
    }

    public BettingManager getBettingManager() {
        return bettingManager;
    }

    public CourseManager getCourseManager() {
        return courseManager;
    }

    public KeibaGUI getGui() {
        return gui;
    }

    public RaceSidebarBoard getSidebarBoard() {
        return sidebarBoard;
    }

    public RaceScreenManager getScreenManager() {
        return screenManager;
    }

    public RaceBoardManager getBoardManager() {
        return boardManager;
    }

    public AutoRaceScheduler getAutoScheduler() {
        return autoScheduler;
    }

    public EconomyService getEconomy() {
        return economy;
    }
}
