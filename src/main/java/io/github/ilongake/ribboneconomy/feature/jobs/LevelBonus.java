package io.github.ilongake.ribboneconomy.feature.jobs;

import io.github.ilongake.ribboneconomy.core.EconomyService;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.Map;

/**
 * 職業レベル到達ボーナス
 *
 * 職業レベルが節目（10/20/30/40/50）に到達したとき、
 * 一度だけ賞金がもらえる。
 * 進捗によるレベルアップのときだけ対象
 * （/jobadmin level での変更では出ない）。
 */
public final class LevelBonus {

    // 到達レベル → 賞金
    private static final Map<Integer, Long> BONUS = Map.of(
            10, 1000L,
            20, 3000L,
            30, 6000L,
            40, 10000L,
            50, 20000L
    );

    private LevelBonus() {
    }

    /**
     * レベルアップに伴うボーナスを付与する
     * （節目を跨いだ分だけ）
     */
    public static void award(
            EconomyService economy,
            Player player,
            JobType jobType,
            int oldLevel,
            int newLevel
    ) {

        for (Map.Entry<Integer, Long> entry : BONUS.entrySet()) {

            int milestone = entry.getKey();

            if (oldLevel < milestone && newLevel >= milestone) {

                long amount = entry.getValue();

                economy.deposit(
                        player.getUniqueId(),
                        amount
                );

                player.sendMessage(
                        "§6§lレベル到達ボーナス！"
                );

                player.sendMessage(
                        "§e" + jobType.getDisplayName()
                                + " Lv." + milestone
                                + " 到達で §6" + amount + "円"
                                + " §eを獲得！"
                );

                player.playSound(
                        player.getLocation(),
                        Sound.ENTITY_PLAYER_LEVELUP,
                        1.0f,
                        1.2f
                );
            }
        }
    }
}
