package io.github.ilongake.ribboneconomy.feature.horserace;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 競走馬データ。
 *
 * <p>将来の馬主システムに備え、{@code owner} を持つ（NPC馬は null）。
 * プレイヤーが所有する馬は owner にそのプレイヤーの UUID が入る想定。</p>
 *
 * <p>見た目（{@link HorseAppearance}：毛色 × 模様）もデータとして保持する。
 * 同じ馬は常に同じ見た目になり、レース内では重複なしに割り当てられる。</p>
 */
public class RaceHorse {

    /** 1レース分の戦績。 */
    public static final class RaceRecord {
        public final String raceName;
        public final int distance;
        public final int position;   // 着順
        public final int fieldSize;  // 出走頭数
        public final long timestamp;

        public RaceRecord(String raceName, int distance, int position, int fieldSize, long timestamp) {
            this.raceName = raceName;
            this.distance = distance;
            this.position = position;
            this.fieldSize = fieldSize;
            this.timestamp = timestamp;
        }
    }

    private final String id;
    private String name;
    private UUID owner; // null = NPC馬
    private int speed;
    private int stamina;
    private int kick;
    private int temperament;
    private RunningStyle style;
    private int preferredDistanceBand; // 0-3
    private int preferredSoftness;     // 0-3
    private HorseAppearance appearance;
    private final List<RaceRecord> records = new ArrayList<>();

    public RaceHorse(String id, String name, UUID owner,
                     int speed, int stamina, int kick, int temperament,
                     RunningStyle style, int preferredDistanceBand, int preferredSoftness) {
        this(id, name, owner, speed, stamina, kick, temperament, style,
                preferredDistanceBand, preferredSoftness, HorseAppearance.defaultFor(id));
    }

    public RaceHorse(String id, String name, UUID owner,
                     int speed, int stamina, int kick, int temperament,
                     RunningStyle style, int preferredDistanceBand, int preferredSoftness,
                     HorseAppearance appearance) {
        this.id = id;
        this.name = name;
        this.owner = owner;
        this.speed = speed;
        this.stamina = stamina;
        this.kick = kick;
        this.temperament = temperament;
        this.style = style;
        this.preferredDistanceBand = preferredDistanceBand;
        this.preferredSoftness = preferredSoftness;
        this.appearance = appearance != null ? appearance : HorseAppearance.defaultFor(id);
    }

    /** シミュレーション入力へ変換する。 */
    public RaceSimulation.HorseInput toInput() {
        return new RaceSimulation.HorseInput(
                speed, stamina, kick, temperament, style, preferredDistanceBand, preferredSoftness);
    }

    public void addRecord(RaceRecord record) {
        records.add(record);
    }

    /** 戦績リスト（古い順）。 */
    public List<RaceRecord> getRecords() {
        return records;
    }

    /** 直近 n 件の戦績（新しい順）。 */
    public List<RaceRecord> getRecentRecords(int n) {
        List<RaceRecord> result = new ArrayList<>();
        for (int i = records.size() - 1; i >= 0 && result.size() < n; i--) {
            result.add(records.get(i));
        }
        return result;
    }

    /** 通算勝利数。 */
    public int getWins() {
        int wins = 0;
        for (RaceRecord r : records) {
            if (r.position == 1) {
                wins++;
            }
        }
        return wins;
    }

    /** 通算出走数。 */
    public int getStarts() {
        return records.size();
    }

    /** 戦績の要約表示（例: 「[3,1,5,2]」新しい順、実競馬の表記風）。 */
    public String getFormSummary() {
        StringBuilder sb = new StringBuilder("[");
        List<RaceRecord> recent = getRecentRecords(5);
        for (int i = 0; i < recent.size(); i++) {
            if (i > 0) {
                sb.append(",");
            }
            sb.append(recent.get(i).position);
        }
        sb.append("]");
        return sb.toString();
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public UUID getOwner() {
        return owner;
    }

    public void setOwner(UUID owner) {
        this.owner = owner;
    }

    public boolean isNpc() {
        return owner == null;
    }

    public int getSpeed() {
        return speed;
    }

    public void setSpeed(int speed) {
        this.speed = speed;
    }

    public int getStamina() {
        return stamina;
    }

    public void setStamina(int stamina) {
        this.stamina = stamina;
    }

    public int getKick() {
        return kick;
    }

    public void setKick(int kick) {
        this.kick = kick;
    }

    public int getTemperament() {
        return temperament;
    }

    public void setTemperament(int temperament) {
        this.temperament = temperament;
    }

    public RunningStyle getStyle() {
        return style;
    }

    public void setStyle(RunningStyle style) {
        this.style = style;
    }

    public int getPreferredDistanceBand() {
        return preferredDistanceBand;
    }

    public void setPreferredDistanceBand(int preferredDistanceBand) {
        this.preferredDistanceBand = preferredDistanceBand;
    }

    public int getPreferredSoftness() {
        return preferredSoftness;
    }

    public void setPreferredSoftness(int preferredSoftness) {
        this.preferredSoftness = preferredSoftness;
    }

    /** 見た目（毛色 × 模様）。null にはならない。 */
    public HorseAppearance getAppearance() {
        return appearance;
    }

    public void setAppearance(HorseAppearance appearance) {
        this.appearance = appearance != null ? appearance : HorseAppearance.defaultFor(id);
    }
}
