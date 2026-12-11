package io.github.ilongake.ribboneconomy.feature.horserace;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;

public class HorseGenerator {

    private static final String[] NAME_POOL = {
            "シトラスキング",
            "リボンスター",
            "ベルベットムーン",
            "ミントフラッシュ",
            "サファイアウィング",
            "カナリアソング",
            "プラチナオーラ",
            "キャラメルドリフト",
            "エメラルドノヴァ",
            "レモンソルベ",
            "マカロンナイト",
            "コバルトブレイズ",
            "パプリカダッシュ",
            "シルキーパール",
            "ラベンダーミスト",
            "アンバーライト",
            "カシスベリー",
            "バニラクラウド",
            "クリムゾンアロー",
            "ペパーミント",
            "トパーズハーツ",
            "ピスタチオサン",
            "ローズマリークイーン",
            "セピアメモリ",
            "ガーネットソウル",
            "オレンジスカッシュ",
            "アイボリーロード",
            "アズールクレスト",
            "マスカットゼリー",
            "シャンパンバブル",
            "フローラルダンス",
            "シナモンブリーズ",
            "マリンチェリー",
            "サンセットグロウ",
            "アクアベル",
            "ルビーフォックス",
            "ネオンストライプ",
            "ホイップクリーム",
            "メープルリーフ",
            "コスモランナー",
            "ピーチブロッサム",
            "ソーダポップ",
            "ミッドナイトベル",
            "プリズムテイル",
            "クローバーエース",
            "ジンジャーエール",
            "ターコイズブルー",
            "ベルガモット",
            "ヨシナオキラー"
    };

    /** 1頭生成する（見た目・名前はランダム。重複を問わない場面用）。 */
    public RaceHorse generate(RaceGrade grade, int raceDistance, Random random) {
        String name = NAME_POOL[random.nextInt(NAME_POOL.length)];
        return generate(grade, raceDistance, random, HorseAppearance.randomOne(random), name);
    }

    /**
     * 1レース分をまとめて生成する。
     * 見た目（毛色 × 模様）は {@link HorseAppearance#assignUnique} で、
     * 馬名は名前プールのシャッフルで、それぞれレース内に重複がないよう割り当てる。
     * （プール49件・頭数上限10頭なので、数字の接尾辞は付けない）
     */
    public List<RaceHorse> generateField(RaceGrade grade, int raceDistance, int fieldSize, Random random) {
        List<HorseAppearance> appearances = HorseAppearance.assignUnique(fieldSize, random);
        List<String> names = new ArrayList<>(Arrays.asList(NAME_POOL));
        Collections.shuffle(names, random);
        List<RaceHorse> horses = new ArrayList<>();
        for (int i = 0; i < fieldSize; i++) {
            horses.add(generate(grade, raceDistance, random, appearances.get(i), names.get(i)));
        }
        return horses;
    }

    /** 1頭生成する（見た目と名前を指定）。 */
    private RaceHorse generate(RaceGrade grade, int raceDistance, Random random,
                               HorseAppearance appearance, String name) {
        String id = UUID.randomUUID().toString();

        double overall = grade.getBaseRating() + random.nextGaussian() * 4.65;
        int speed = clamp(Math.round(overall + random.nextGaussian() * 3.0), 40, 98);
        int stamina = clamp(Math.round(overall + random.nextGaussian() * 3.0), 40, 98);
        int kick = clamp(Math.round(overall + random.nextGaussian() * 3.0), 40, 98);
        int temperament = clamp(Math.round(68.0 + random.nextGaussian() * 11.0), 40, 98);

        RunningStyle[] styles = RunningStyle.values();
        RunningStyle style = styles[random.nextInt(styles.length)];

        int raceBand = RaceSimulation.distanceBand(raceDistance);
        double bandRoll = random.nextDouble();
        int bandOffset;
        if (bandRoll < 0.60) {
            bandOffset = 0;
        } else if (bandRoll < 0.85) {
            bandOffset = random.nextBoolean() ? 1 : -1;
        } else {
            bandOffset = random.nextBoolean() ? 2 : -2;
        }
        int preferredDistanceBand = clamp(raceBand + bandOffset, 0, 3);

        int preferredSoftness = clamp(Math.round(1.5 + random.nextGaussian() * 0.9), 0, 3);

        return new RaceHorse(
                id,
                name,
                null,
                speed,
                stamina,
                kick,
                temperament,
                style,
                preferredDistanceBand,
                preferredSoftness,
                appearance
        );
    }

    private static int clamp(long value, int min, int max) {
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return (int) value;
    }
}
