package io.github.ilongake.ribboneconomy.feature.jobs.miner;

import org.bukkit.Chunk;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

/**
 * プレイヤーが設置したブロックの位置を、チャンクのPDCに記録する。
 *
 * 設置したブロックを掘り直して職業の経験値・お金を
 * 無限に稼ぐのを防ぐためのもの。
 *
 * ・サーバー再起動でも消えない（チャンク保存に乗る）
 * ・ピストンで動かされたブロックまでは追跡しない（割り切り）
 */
public class PlacedBlockTracker {

    private final NamespacedKey key;

    public PlacedBlockTracker(JavaPlugin plugin) {
        this.key = new NamespacedKey(plugin, "placed_blocks");
    }

    // チャンク内の相対座標を1つのlongに詰める
    private long pack(Block block) {
        int localX = block.getX() & 15;
        int localZ = block.getZ() & 15;
        int y = block.getY() + 64; // -64〜319 → 0〜383
        return ((long) y << 8) | ((long) localX << 4) | localZ;
    }

    public void mark(Block block) {
        PersistentDataContainer pdc = block.getChunk().getPersistentDataContainer();
        long packed = pack(block);

        List<Long> list = read(pdc);
        if (list.contains(packed)) {
            return; // 登録済み
        }
        list.add(packed);
        write(pdc, list);
    }

    public boolean isPlaced(Block block) {
        PersistentDataContainer pdc = block.getChunk().getPersistentDataContainer();
        return read(pdc).contains(pack(block));
    }

    public void unmark(Block block) {
        PersistentDataContainer pdc = block.getChunk().getPersistentDataContainer();
        List<Long> list = read(pdc);
        if (list.remove(pack(block))) {
            write(pdc, list);
        }
    }

    private List<Long> read(PersistentDataContainer pdc) {
        long[] current = pdc.get(key, PersistentDataType.LONG_ARRAY);
        List<Long> list = new ArrayList<>();
        if (current != null) {
            for (long v : current) {
                list.add(v);
            }
        }
        return list;
    }

    private void write(PersistentDataContainer pdc, List<Long> list) {
        if (list.isEmpty()) {
            pdc.remove(key);
            return;
        }
        long[] next = new long[list.size()];
        for (int i = 0; i < list.size(); i++) {
            next[i] = list.get(i);
        }
        pdc.set(key, PersistentDataType.LONG_ARRAY, next);
    }
}
