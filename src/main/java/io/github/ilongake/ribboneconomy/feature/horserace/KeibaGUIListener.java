package io.github.ilongake.ribboneconomy.feature.horserace;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

/**
 * 競馬GUIのクリック処理。実処理は {@link KeibaGUI#handleAction} に委譲する。
 */
public class KeibaGUIListener implements Listener {

    private final KeibaGUI gui;

    public KeibaGUIListener(KeibaGUI gui) {
        this.gui = gui;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof KeibaGUI.Holder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        // 上段（GUI側）のクリックだけ処理する
        if (event.getClickedInventory() == null
                || !event.getClickedInventory().equals(event.getInventory())) {
            return;
        }
        KeibaGUI.Action action = holder.actions.get(event.getSlot());
        if (action != null) {
            gui.handleAction(player, holder, action);
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof KeibaGUI.Holder) {
            event.setCancelled(true);
        }
    }
}
