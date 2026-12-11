package io.github.ilongake.ribboneconomy.feature.jobs.miner;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.Map;
import java.util.Random;

/**
 * 精錬の計算ロジック。
 *
 * ・シルクタッチで掘った鉱石ブロックを、素材アイテムに変換する
 * ・バフレベル（＝消費した研磨剤の数）が幸運のレベルになる
 * ・バフレベルが高いほど、特殊鉱石の確率が上がる
 * ・特殊鉱石は鉱石ごとに決まる（鉄鉱石→鉄特殊鉱石 など）
 */
public class Smelter {

    private final PolishingAgent polishingAgent;
    private final SpecialOre specialOre;
    private final Random random = new Random();

    // 鉱石ブロック → 素材（最小個数〜最大個数）
    private record Output(Material material, int min, int max, boolean fortuneApplies) {}

    private static final Map<Material, Output> TABLE = Map.ofEntries(
            Map.entry(Material.COAL_ORE, new Output(Material.COAL, 1, 1, true)),
            Map.entry(Material.DEEPSLATE_COAL_ORE, new Output(Material.COAL, 1, 1, true)),
            Map.entry(Material.IRON_ORE, new Output(Material.RAW_IRON, 1, 1, true)),
            Map.entry(Material.DEEPSLATE_IRON_ORE, new Output(Material.RAW_IRON, 1, 1, true)),
            Map.entry(Material.GOLD_ORE, new Output(Material.RAW_GOLD, 1, 1, true)),
            Map.entry(Material.DEEPSLATE_GOLD_ORE, new Output(Material.RAW_GOLD, 1, 1, true)),
            Map.entry(Material.COPPER_ORE, new Output(Material.RAW_COPPER, 2, 5, true)),
            Map.entry(Material.DEEPSLATE_COPPER_ORE, new Output(Material.RAW_COPPER, 2, 5, true)),
            Map.entry(Material.REDSTONE_ORE, new Output(Material.REDSTONE, 4, 5, true)),
            Map.entry(Material.DEEPSLATE_REDSTONE_ORE, new Output(Material.REDSTONE, 4, 5, true)),
            Map.entry(Material.LAPIS_ORE, new Output(Material.LAPIS_LAZULI, 4, 9, true)),
            Map.entry(Material.DEEPSLATE_LAPIS_ORE, new Output(Material.LAPIS_LAZULI, 4, 9, true)),
            Map.entry(Material.DIAMOND_ORE, new Output(Material.DIAMOND, 1, 1, true)),
            Map.entry(Material.DEEPSLATE_DIAMOND_ORE, new Output(Material.DIAMOND, 1, 1, true)),
            Map.entry(Material.EMERALD_ORE, new Output(Material.EMERALD, 1, 1, true)),
            Map.entry(Material.DEEPSLATE_EMERALD_ORE, new Output(Material.EMERALD, 1, 1, true)),
            Map.entry(Material.NETHER_QUARTZ_ORE, new Output(Material.QUARTZ, 1, 1, true)),
            Map.entry(Material.NETHER_GOLD_ORE, new Output(Material.GOLD_NUGGET, 2, 6, true)),
            // 古代の残骸は幸運が乗らない代わりに、そのままスクラップになる
            Map.entry(Material.ANCIENT_DEBRIS, new Output(Material.NETHERITE_SCRAP, 1, 1, false))
    );

    // 鉱石ブロック → 特殊鉱石の素材（装備が作れる素材だけ）
    private static final Map<Material, SpecialOre.OreType> SPECIAL_TYPES = Map.ofEntries(
            Map.entry(Material.IRON_ORE, SpecialOre.OreType.IRON),
            Map.entry(Material.DEEPSLATE_IRON_ORE, SpecialOre.OreType.IRON),
            Map.entry(Material.GOLD_ORE, SpecialOre.OreType.GOLD),
            Map.entry(Material.DEEPSLATE_GOLD_ORE, SpecialOre.OreType.GOLD),
            Map.entry(Material.NETHER_GOLD_ORE, SpecialOre.OreType.GOLD),
            Map.entry(Material.COPPER_ORE, SpecialOre.OreType.COPPER),
            Map.entry(Material.DEEPSLATE_COPPER_ORE, SpecialOre.OreType.COPPER),
            Map.entry(Material.DIAMOND_ORE, SpecialOre.OreType.DIAMOND),
            Map.entry(Material.DEEPSLATE_DIAMOND_ORE, SpecialOre.OreType.DIAMOND),
            Map.entry(Material.ANCIENT_DEBRIS, SpecialOre.OreType.NETHERITE)
    );

    // バフレベルごとの特殊鉱石の確率
    private static final double[] SPECIAL_CHANCE = {0.0, 0.003, 0.006, 0.010};

    public static final int MAX_BUFF_LEVEL = 3;

    public Smelter(PolishingAgent polishingAgent, SpecialOre specialOre) {
        this.polishingAgent = polishingAgent;
        this.specialOre = specialOre;
    }

    public boolean isOreBlock(Material material) {
        return TABLE.containsKey(material);
    }

    public boolean isAgent(ItemStack item) {
        return polishingAgent.isAgent(item);
    }

    public double specialChance(int buffLevel) {
        return SPECIAL_CHANCE[clampLevel(buffLevel)];
    }

    /**
     * 精錬を実行する。
     *
     * @param oreBlock   鉱石ブロックの種類
     * @param buffLevel  バフレベル（0〜3）＝幸運レベル
     * @return 精錬結果（特殊鉱石の場合もある）
     */
    public ItemStack smelt(Material oreBlock, int buffLevel) {
        Output output = TABLE.get(oreBlock);
        if (output == null) {
            return null;
        }

        int level = clampLevel(buffLevel);

        // 特殊鉱石の抽選（通常の素材の代わりに出る）
        SpecialOre.OreType specialType = SPECIAL_TYPES.get(oreBlock);
        if (specialType != null && random.nextDouble() < SPECIAL_CHANCE[level]) {
            return specialOre.create(1, specialType);
        }

        // 基本個数
        int base = output.min();
        if (output.max() > output.min()) {
            base += random.nextInt(output.max() - output.min() + 1);
        }

        // 幸運の倍率（バニラと同じ計算）
        int amount = base;
        if (output.fortuneApplies() && level > 0) {
            int roll = random.nextInt(level + 2) - 1;
            if (roll < 0) {
                roll = 0;
            }
            amount = base * (roll + 1);
        }

        return new ItemStack(output.material(), amount);
    }

    private int clampLevel(int level) {
        if (level < 0) {
            return 0;
        }
        return Math.min(level, MAX_BUFF_LEVEL);
    }
}
