package io.github.ilongake.ribboneconomy.feature.jobs.miner;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;

import java.util.List;

/**
 * 精錬台の構造判定。
 *
 * 中心（右クリックするブロック）= 溶鉱炉
 * +X方向 = 金床 / -X方向 = 砥石
 */
public class MinerStation {

    private final List<StractureRecord> smeltingStation;

    public MinerStation() {
        this.smeltingStation = List.of(
                new StractureRecord(0, 0, 0, Material.BLAST_FURNACE),
                new StractureRecord(1, 0, 0, Material.ANVIL),
                new StractureRecord(-1, 0, 0, Material.GRINDSTONE)
        );
    }

    public boolean match(Location origin) {
        for (StractureRecord record : smeltingStation) {
            Block block = origin.clone()
                    .add(record.x(), record.y(), record.z())
                    .getBlock();
            if (block.getType() != record.material()) {
                return false;
            }
        }
        return true;
    }
}
