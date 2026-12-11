package io.github.ilongake.ribboneconomy.feature.jobs;

import io.github.ilongake.ribboneconomy.core.EconomyService;
import io.github.ilongake.ribboneconomy.feature.gem.CashGem;
import io.github.ilongake.ribboneconomy.feature.gem.CashGemListener;
import io.github.ilongake.ribboneconomy.feature.jobs.farmer.CookingStationGUI;
import io.github.ilongake.ribboneconomy.feature.jobs.farmer.FarmerBreadListener;
import io.github.ilongake.ribboneconomy.feature.jobs.farmer.FarmerListener;
import io.github.ilongake.ribboneconomy.feature.jobs.farmer.SpecialBread;
import io.github.ilongake.ribboneconomy.feature.jobs.farmer.FarmerStation;
import io.github.ilongake.ribboneconomy.feature.jobs.farmer.FarmerChestListener;
import io.github.ilongake.ribboneconomy.feature.jobs.farmer.FarmerChestManager;
import io.github.ilongake.ribboneconomy.feature.jobs.miner.MinerListener;
import io.github.ilongake.ribboneconomy.feature.jobs.miner.MinerRewardListener;
import io.github.ilongake.ribboneconomy.feature.jobs.miner.MinerStation;
import io.github.ilongake.ribboneconomy.feature.jobs.miner.PlacedBlockListener;
import io.github.ilongake.ribboneconomy.feature.jobs.miner.PlacedBlockTracker;
import io.github.ilongake.ribboneconomy.feature.jobs.miner.PolishingAgent;
import io.github.ilongake.ribboneconomy.feature.jobs.miner.Smelter;
import io.github.ilongake.ribboneconomy.feature.jobs.miner.ForgeListener;
import io.github.ilongake.ribboneconomy.feature.jobs.miner.SpecialGear;
import io.github.ilongake.ribboneconomy.feature.jobs.miner.SpecialOre;
import io.github.ilongake.ribboneconomy.feature.jobs.hunter.HunterFleshListener;
import io.github.ilongake.ribboneconomy.feature.jobs.lumberjack.LumberjackMushroomListener;
import io.github.ilongake.ribboneconomy.feature.jobs.lumberjack.LumberjackSmeltListener;
import io.github.ilongake.ribboneconomy.feature.jobs.lumberjack.SpecialMushroom;
import io.github.ilongake.ribboneconomy.feature.jobs.lumberjack.SpecialCharcoal;
import io.github.ilongake.ribboneconomy.feature.jobs.rewards.RewardListener;
import io.github.ilongake.ribboneconomy.feature.jobs.rewards.RewardManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.plugin.java.JavaPlugin;

public class JobsFeature {
    private final RewardManager reward;
    private final JobManager job;
    private final JavaPlugin plugin;
    private final EconomyService economy;
    public JobsFeature(JavaPlugin plugin, JobManager job, RewardManager reward, EconomyService economy){
        this.plugin = plugin;
        this.job = job;
        this.reward = reward;
        this.economy = economy;
    }

    public void jobsBootstrap(){

        // =========================
        // 職業GUI
        // =========================

        plugin.getServer()
                .getPluginManager()
                .registerEvents(
                        new JobGUIListener(
                                job
                        ),
                        plugin
                );

        //Rewards（農家・木こり・狩人）
        plugin.getServer()
                .getPluginManager()
                .registerEvents(
                        new RewardListener(job,reward,economy),
                        plugin
                );

        //hunter（腐肉ドロップ倍増）
        plugin.getServer()
                .getPluginManager()
                .registerEvents(
                        new HunterFleshListener(job),
                        plugin
                );

        //farmer
        FarmerStation farmerStation = new FarmerStation();
        CookingStationGUI cookingStationGUI = new CookingStationGUI(plugin);
        plugin.getServer()
                .getPluginManager()
                .registerEvents(
                        new FarmerListener(farmerStation,cookingStationGUI,job),
                        plugin
                );

        //特殊パン（変換と効果）
        SpecialBread specialBread = new SpecialBread(plugin);
        plugin.getServer()
                .getPluginManager()
                .registerEvents(
                        new FarmerBreadListener(plugin, job, specialBread),
                        plugin
                );

        //farmer chest（専用チェスト＋就寝売却）※登録コード追加済み
        FarmerChestManager farmerChestManager =
                new FarmerChestManager(plugin, economy, job);
        plugin.getServer()
                .getPluginManager()
                .registerEvents(
                        new FarmerChestListener(plugin, farmerChestManager),
                        plugin
                );

        //lumberjack（特殊石炭「備長炭」）
        SpecialCharcoal specialCharcoal = new SpecialCharcoal(plugin);
        plugin.getServer()
                .getPluginManager()
                .registerEvents(
                        new LumberjackSmeltListener(plugin, job, specialCharcoal),
                        plugin
                );

        //miner
        PlacedBlockTracker placedBlocks = new PlacedBlockTracker(plugin);

        //木こり（特殊キノコのドロップ）
        SpecialMushroom specialMushroom = new SpecialMushroom(plugin);
        plugin.getServer()
                .getPluginManager()
                .registerEvents(
                        new LumberjackMushroomListener(job, placedBlocks, specialMushroom),
                        plugin
                );

        //換金宝石（全職共通のレアドロップ＋右クリック換金）
        CashGem cashGem = new CashGem(plugin);
        plugin.getServer()
                .getPluginManager()
                .registerEvents(
                        new CashGemListener(job, economy, placedBlocks, cashGem),
                        plugin
                );

        MinerStation minerStation = new MinerStation();
        PolishingAgent polishingAgent = new PolishingAgent(plugin);
        SpecialOre specialOre = new SpecialOre(plugin);
        Smelter smelter = new Smelter(polishingAgent, specialOre);
        plugin.getServer()
                .getPluginManager()
                .registerEvents(
                        new MinerRewardListener(job, reward, economy, placedBlocks),
                        plugin
                );
        plugin.getServer()
                .getPluginManager()
                .registerEvents(
                        new PlacedBlockListener(placedBlocks),
                        plugin
                );
        plugin.getServer()
                .getPluginManager()
                .registerEvents(
                        new MinerListener(minerStation, job, plugin, smelter, specialOre),
                        plugin
                );

        //特殊鉱石 → 特殊装備の変換（作業台の真ん中）
        plugin.getServer()
                .getPluginManager()
                .registerEvents(
                        new ForgeListener(plugin, specialOre, new SpecialGear(plugin)),
                        plugin
                );

        //研磨剤のレシピ（備長炭＋フリント → 研磨剤）
        NamespacedKey recipeKey = new NamespacedKey(plugin, "polishing_agent");
        if (Bukkit.getRecipe(recipeKey) == null) {
            ShapelessRecipe recipe = new ShapelessRecipe(recipeKey, polishingAgent.create(1));
            recipe.addIngredient(new RecipeChoice.ExactChoice(specialCharcoal.create(1)));
            recipe.addIngredient(Material.FLINT);
            Bukkit.addRecipe(recipe);
        }
    }
}
