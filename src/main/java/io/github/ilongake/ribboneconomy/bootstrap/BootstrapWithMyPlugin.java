package io.github.ilongake.ribboneconomy.bootstrap;

import io.github.ilongake.ribboneconomy.bootstrap.event_register.CommandExecution;
import io.github.ilongake.ribboneconomy.bootstrap.event_register.ListenerExecution;
import io.github.ilongake.ribboneconomy.core.DataManager;
import io.github.ilongake.ribboneconomy.core.EconomyService;
import io.github.ilongake.ribboneconomy.feature.horserace.HorseRaceFeature;
import io.github.ilongake.ribboneconomy.feature.jobs.JobManager;
import io.github.ilongake.ribboneconomy.feature.jobs.rewards.RewardManager;
import io.github.ilongake.ribboneconomy.feature.market.TradeGUI;
import io.github.ilongake.ribboneconomy.feature.market.TradeManager;
import io.github.ilongake.ribboneconomy.feature.mission.MissionManager;
import io.github.ilongake.ribboneconomy.feature.quest.QuestManager;
import io.github.ilongake.ribboneconomy.feature.slot.SlotService;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;


public class BootstrapWithMyPlugin {
    private DataManager data;
    private QuestManager quest;
    private MissionManager mission;
    private HorseRaceFeature keiba;
    public void start(JavaPlugin plugin, Economy economyInstance){
        //依存
        EconomyService economy = new EconomyService(economyInstance);

        //マネージャー登録
        data = new DataManager(plugin);
        JobManager job = new JobManager(data);
        RewardManager reward = new RewardManager(plugin);
        quest = new QuestManager(plugin,economy);
        mission = new MissionManager(plugin,economy);
        SlotService slotService = new SlotService(plugin,economy);
        TradeManager trade = new TradeManager(plugin,economy,job);

        //GUI
        TradeGUI tradeGUI = new TradeGUI(trade);

        //競馬
        keiba = new HorseRaceFeature(plugin, economy);
        keiba.horseRaceBootstrap();

        //コマンド,イベント登録
        CommandExecution commandExecution = new CommandExecution(plugin,economy,job, quest,mission,data,slotService,trade,tradeGUI);
        ListenerExecution listenerExecution = new ListenerExecution(plugin,economy,job,reward,quest,mission,data,slotService,trade,tradeGUI);


        commandExecution.setCommand();
        listenerExecution.setListener();
    }
    public void stop(){
        // =========================
        // 競馬の後片付け（開催中レースの中止・返金と保存）
        // =========================

        if (keiba != null) {
            keiba.shutdown();
        }


        // =========================
        // 全プレイヤーデータ保存
        // =========================

        if (data != null) {
            for (var entry :
                    data.getAllPlayers()
                            .entrySet()) {

                data.savePlayer(entry.getKey());
            }
        }


        // =========================
        // 依頼データ保存
        // =========================

        if (quest != null) {

            quest.saveQuests();
        }


        // =========================
        // 停止メッセージ
        // =========================

        Bukkit.getLogger().info(
                "RPGEconomyが停止しました！"
        );
    }
}
