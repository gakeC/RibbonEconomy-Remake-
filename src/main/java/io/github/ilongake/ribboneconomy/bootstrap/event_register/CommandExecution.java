package io.github.ilongake.ribboneconomy.bootstrap.event_register;

import io.github.ilongake.ribboneconomy.core.DataManager;
import io.github.ilongake.ribboneconomy.core.EconomyService;
import io.github.ilongake.ribboneconomy.feature.jobs.command.JobAdminCommand;
import io.github.ilongake.ribboneconomy.feature.jobs.command.JobCommand;
import io.github.ilongake.ribboneconomy.feature.jobs.JobManager;
import io.github.ilongake.ribboneconomy.feature.market.TradeCommand;
import io.github.ilongake.ribboneconomy.feature.market.TradeGUI;
import io.github.ilongake.ribboneconomy.feature.market.TradeManager;
import io.github.ilongake.ribboneconomy.feature.mission.MissionCommand;
import io.github.ilongake.ribboneconomy.feature.mission.MissionManager;
import io.github.ilongake.ribboneconomy.feature.money.BalanceTopCommand;
import io.github.ilongake.ribboneconomy.feature.money.ExchangeCommand;
import io.github.ilongake.ribboneconomy.feature.money.MoneyCommand;
import io.github.ilongake.ribboneconomy.feature.money.PayCommand;
import io.github.ilongake.ribboneconomy.feature.quest.QuestCommand;
import io.github.ilongake.ribboneconomy.feature.quest.QuestManager;
import io.github.ilongake.ribboneconomy.feature.shop.ShopCommand;
import io.github.ilongake.ribboneconomy.feature.slot.GiveSlotCommand;
import io.github.ilongake.ribboneconomy.feature.slot.SlotService;
import org.bukkit.plugin.java.JavaPlugin;

public class CommandExecution {
    private final JavaPlugin plugin;
    private final EconomyService economy;
    private final JobManager jobs;
    private final QuestManager quest;
    private final MissionManager mission;
    private final DataManager data;
    private final SlotService slotService;
    private final TradeManager trade;
    private final TradeGUI tradeGUI;

    public CommandExecution(
            JavaPlugin plugin, EconomyService economy, JobManager jobs, QuestManager quest,
            MissionManager mission, DataManager data, SlotService slotService, TradeManager trade, TradeGUI tradeGUI

    ) {
        this.plugin = plugin;
        this.economy = economy;
        this.jobs = jobs;
        this.quest = quest;
        this.mission = mission;
        this.data = data;
        this.slotService = slotService;
        this.trade = trade;
        this.tradeGUI = tradeGUI;
    }

    public void setCommand(){

        plugin.getCommand("mission").setExecutor(
                new MissionCommand(mission)
        );

        // =========================
        // 経済コマンド
        // =========================
        plugin.getCommand("balancetop").setExecutor(
                new BalanceTopCommand(
                        economy
                )
        );
        plugin.getCommand("money").setExecutor(
                new MoneyCommand(
                        economy
                )
        );

        plugin.getCommand("pay").setExecutor(
                new PayCommand(
                        economy
                )
        );
        plugin.getCommand("exchange").setExecutor(new ExchangeCommand());

        // =========================
        // 職業コマンド
        // =========================

        plugin.getCommand("job").setExecutor(
                new JobCommand(
                        jobs
                )
        );

        plugin.getCommand("jobadmin").setExecutor(
                new JobAdminCommand(
                        jobs,data,plugin
                )
        );

        // =========================
        // 依頼コマンド
        // =========================

        plugin.getCommand("quest").setExecutor(
                new QuestCommand(
                        quest
                )
        );
        //slot
        plugin.getCommand("giveslot").setExecutor(
                new GiveSlotCommand(
                        slotService
                )
        );
        //trade
        plugin.getCommand("market").setExecutor(
                new TradeCommand(
                        trade,tradeGUI
                )
        );
        //shop
        plugin.getCommand("shop").setExecutor(
                new ShopCommand(
                        plugin
                )
        );
    }
}
