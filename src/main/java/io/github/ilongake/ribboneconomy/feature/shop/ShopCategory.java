package io.github.ilongake.ribboneconomy.feature.shop;

import org.bukkit.Material;

public enum ShopCategory {

    QUARTZ("ネザークォーツ系", Material.QUARTZ_BLOCK),
    BRICKS("レンガ系", Material.BRICKS),
    STONE("石系", Material.STONE),
    COPPER("銅系（蝋引き含む）", Material.COPPER_BLOCK),
    EARTH("土・天然系", Material.GRASS_BLOCK),
    COLD("雪・氷系", Material.SNOW_BLOCK),
    COLOR_A("テラコッタ・コンクリート", Material.TERRACOTTA),
    COLOR_B("羊毛・ガラス", Material.WHITE_WOOL),
    NETHER("ネザー系", Material.NETHERRACK),
    END("エンド系", Material.PURPUR_BLOCK),
    PLANT("植物系", Material.OAK_LEAVES),
    SEA("海系", Material.SEA_LANTERN),
    DECO("装飾・その他", Material.AMETHYST_BLOCK),
    WOOD("木材系", Material.OAK_LOG);

    private final String displayName;
    private final Material icon;

    ShopCategory(String displayName, Material icon) {
        this.displayName = displayName;
        this.icon = icon;
    }

    public String displayName() {
        return displayName;
    }

    public Material icon() {
        return icon;
    }
}
