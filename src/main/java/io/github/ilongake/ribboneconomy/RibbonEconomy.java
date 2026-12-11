package io.github.ilongake.ribboneconomy;

import io.github.ilongake.ribboneconomy.bootstrap.BootstrapWithMyPlugin;
import io.github.ilongake.ribboneconomy.bootstrap.BootstrapWithVault;
import io.github.ilongake.ribboneconomy.feature.ownerboss.OwnerBossFeature;
import io.github.ilongake.ribboneconomy.feature.party.PartyManager;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.plugin.java.JavaPlugin;

public class RibbonEconomy extends JavaPlugin {
    private BootstrapWithMyPlugin myPlugin;
    @Override
    public void onDisable(){
        getLogger().info(String.format("[%s] Disabled Version %s", getDescription().getName(), getDescription().getVersion()));
        myPlugin.stop();
    }

    @Override
    public void onEnable(){
        BootstrapWithVault vaultSetup = new BootstrapWithVault();
        Economy vault = vaultSetup.setup(this);
        myPlugin = new BootstrapWithMyPlugin();
        myPlugin.start(this, vault);

        // ビルド（パーティ）機能
        PartyManager partyManager = new PartyManager(this);
        partyManager.register();

        // ワールドオーナーボスダンジョン
        new OwnerBossFeature(this, partyManager).register();
    }
}
