package io.github.ilongake.ribboneconomy.feature.horserace;

import java.util.ArrayList;
import java.util.List;

/**
 * レース1件。出走馬は馬番順（index+1 = 馬番）に保持する。
 */
public class Race {

    /** レースの進行状態。 */
    public enum State {
        /** 出走登録済み・馬券販売前 */
        ENTRY,
        /** 馬券販売中 */
        BETTING,
        /** 発走済み（レース中） */
        RUNNING,
        /** 結果確定・払戻済み */
        FINISHED,
        /** 中止（返金済み） */
        CANCELLED
    }

    private final String id;
    private String name;
    private final int distance;          // m: 1200/1600/2000/2400
    private final RaceGrade grade;
    private int goingSoftness;           // 馬場状態 0=良 1=稍重 2=重 3=不良
    private State state;
    private final List<RaceHorse> entries = new ArrayList<>();
    /** 確定結果（馬番順ではなく着順リスト）。未確定は空。 */
    private final List<RaceSimulation.Result> results = new ArrayList<>();
    private long createdAt;

    public Race(String id, String name, int distance, RaceGrade grade, int goingSoftness) {
        this.id = id;
        this.name = name;
        this.distance = distance;
        this.grade = grade;
        this.goingSoftness = goingSoftness;
        this.state = State.ENTRY;
        this.createdAt = System.currentTimeMillis();
    }

    /** 永続化からの復元用。 */
    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    /** 馬場状態の表示名。 */
    public static String goingName(int softness) {
        return switch (softness) {
            case 0 -> "良";
            case 1 -> "稍重";
            case 2 -> "重";
            default -> "不良";
        };
    }

    /** 出走馬のシミュレーション入力リスト（馬番順）。 */
    public List<RaceSimulation.HorseInput> toInputs() {
        List<RaceSimulation.HorseInput> inputs = new ArrayList<>();
        for (RaceHorse horse : entries) {
            inputs.add(horse.toInput());
        }
        return inputs;
    }

    /** 馬番（1始まり）から馬を取得。範囲外は null。 */
    public RaceHorse getHorseByNumber(int number) {
        if (number < 1 || number > entries.size()) {
            return null;
        }
        return entries.get(number - 1);
    }

    /** 着順（1始まり）を馬番（1始まり）で引く。結果未確定なら -1。 */
    public int getPositionOf(int horseNumber) {
        for (RaceSimulation.Result r : results) {
            if (r.horseIndex == horseNumber - 1) {
                return r.position;
            }
        }
        return -1;
    }

    /** 着順（1始まり）から馬番（1始まり）を引く。結果未確定なら -1。 */
    public int getHorseNumberAtPosition(int position) {
        for (RaceSimulation.Result r : results) {
            if (r.position == position) {
                return r.horseIndex + 1;
            }
        }
        return -1;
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

    public int getDistance() {
        return distance;
    }

    public RaceGrade getGrade() {
        return grade;
    }

    public int getGoingSoftness() {
        return goingSoftness;
    }

    public void setGoingSoftness(int goingSoftness) {
        this.goingSoftness = goingSoftness;
    }

    public State getState() {
        return state;
    }

    public void setState(State state) {
        this.state = state;
    }

    public List<RaceHorse> getEntries() {
        return entries;
    }

    public List<RaceSimulation.Result> getResults() {
        return results;
    }

    public long getCreatedAt() {
        return createdAt;
    }
}
