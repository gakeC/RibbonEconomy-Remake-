package io.github.ilongake.ribboneconomy.feature.horserace;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 出馬表ボード（額縁マップ壁）に表示する1シーン全体の描画（Bukkit非依存、java.awt のみ）。
 *
 * <p>大型スクリーン（{@link RaceScreenScene}）と同じ流儀で、キャンバス全体
 * （幅タイル×128 × 高さタイル×128 px）を1枚の {@link BufferedImage} に描き、
 * タイルごとの MapRenderer が自分の領域だけを切り取って描く前提の絵を作る。</p>
 *
 * <pre>
 * ┌──────────────────────────────────────────────┐
 * │ ヘッダー帯：レース名（左）／距離・「結果」（右）    │
 * ├──────────────────────────────────────────────┤
 * │ [馬番] 馬名            脚質   単勝オッズ  人気   │
 * │ [馬番] 馬名            脚質   単勝オッズ  人気   │
 * │ 　　　　　　　　…（最大16頭）　　　　　　　　　　│
 * └──────────────────────────────────────────────┘
 * </pre>
 *
 * <ul>
 *   <li>レイアウトは適応型：キャンバス幅に応じて列数を最大4列まで増やし、
 *       1列あたりの行数を減らして行高とフォントを稼ぐ。列数は
 *       「全頭が収まり、かつ馬名の表示幅が最低限確保できる範囲で
 *       フォントが最大になる」よう選ぶ。行高に対するフォント比率は 3/4</li>
 *   <li>馬番は {@link HorsePalette} の色の箱＋数字で描く（スクリーンのドットと同じ色対応）</li>
 *   <li>結果表示では着順・馬番・馬名だけの表に切り替わる（列・フォントの決め方は出馬表と同じ）</li>
 *   <li>日本語テキストは {@link MapFont}（同梱の M PLUS 1p）で描く。
 *       サーバーJVMに日本語フォントがなくても漢字が出る（スクリーンと同じ）</li>
 * </ul>
 */
public final class RaceBoardScene {

    /** 表示モード。 */
    public enum Mode {
        /** レース待機中。 */
        IDLE,
        /** 出馬表（販売中・レース中とも同じ表示）。 */
        ENTRIES,
        /** ゴール後（結果表示）。 */
        RESULTS
    }

    /** 出馬表の1行（馬番・馬名・脚質・単勝オッズ・人気）。 */
    public static final class EntryRow {
        public final int number;     // 馬番（1始まり）
        public final String name;
        public final String style;   // 脚質の表示名
        public final double winOdds; // 単勝オッズ
        public final int popularity; // 人気（1始まり、勝率の高い順）

        public EntryRow(int number, String name, String style, double winOdds, int popularity) {
            this.number = number;
            this.name = name;
            this.style = style;
            this.winOdds = winOdds;
            this.popularity = popularity;
        }
    }

    /** 結果表示の1行（着順・馬番・馬名）。 */
    public static final class ResultRow {
        public final int position; // 着順（1始まり）
        public final int number;   // 馬番（1始まり）
        public final String name;

        public ResultRow(int position, int number, String name) {
            this.position = position;
            this.number = number;
            this.name = name;
        }
    }

    /** 描画入力一式。 */
    public static final class Data {
        public Mode mode = Mode.IDLE;
        /** ヘッダーのタイトル（レース名など）。 */
        public String title = "";
        /** ヘッダー右寄せのサブテキスト（距離「2000m」や「結果」）。null 可。 */
        public String subText;
        /** 画面中央に出すメインテキスト（待機中など）。null 可。 */
        public String centerText;
        /** 出馬表の行（馬番順）。 */
        public List<EntryRow> entries = new ArrayList<>();
        /** 結果の行（着順順）。 */
        public List<ResultRow> results = new ArrayList<>();
    }

    // 色（大型スクリーンと揃える）
    private static final Color BG = new Color(0x0A3520);        // 濃い緑
    private static final Color BG_PANEL = new Color(0x0E4630);  // ヘッダーの帯
    private static final Color ROW_ALT = new Color(0x0D4029);   // 偶数行の帯
    private static final Color TEXT_MAIN = new Color(0xFFFFFF);
    private static final Color TEXT_SUB = new Color(0xFFE082);
    private static final Color TEXT_DIM = new Color(0x9DB8A6);  // 列見出し・脚質

    /** 列数の上限。幅が広いボードほど列を増やして行高を稼ぐ。 */
    private static final int MAX_COLS = 4;
    /** 2列以上にするキャンバス幅の下限（px）。 */
    private static final int TWO_COL_MIN_WIDTH = 700;
    /** 3列以上にするキャンバス幅の下限（px）。 */
    private static final int THREE_COL_MIN_WIDTH = 1050;
    /** 4列にするキャンバス幅の下限（px）。 */
    private static final int FOUR_COL_MIN_WIDTH = 1500;
    /** 列見出し（馬名／脚質／単勝／人気）を描く行高の下限（px）。 */
    private static final int LABEL_MIN_ROW_H = 15;
    /** フォントサイズの上限（px）。 */
    private static final int MAX_FONT = 160;

    private RaceBoardScene() {
    }

    /** シーン全体を描いて返す。 */
    public static BufferedImage render(int widthPx, int heightPx, Data data) {
        BufferedImage image = new BufferedImage(
                Math.max(1, widthPx), Math.max(1, heightPx), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            paint(g, image.getWidth(), image.getHeight(), data);
        } finally {
            g.dispose();
        }
        return image;
    }

    private static void paint(Graphics2D g, int w, int h, Data data) {
        g.setColor(BG);
        g.fillRect(0, 0, w, h);

        int margin = Math.max(6, Math.min(w, h) / 16);
        int headerH = Math.max(18, h / 7);

        // ヘッダー帯
        g.setColor(BG_PANEL);
        g.fillRect(0, 0, w, headerH);
        drawHeader(g, w, margin, headerH, data);

        int areaY = headerH + margin / 2;
        int areaH = h - areaY - margin / 2;

        switch (data.mode) {
            case ENTRIES -> drawEntries(g, margin, areaY, w - margin * 2, areaH, data.entries);
            case RESULTS -> drawResults(g, margin, areaY, w - margin * 2, areaH, data.results);
            case IDLE -> {
                if (data.centerText != null && !data.centerText.isEmpty()) {
                    drawCenterText(g, w, areaY, Math.max(10, areaH), data.centerText,
                            clamp(h / 7, 11, MAX_FONT));
                }
            }
        }
    }

    // ============================================================
    // ヘッダー
    // ============================================================

    private static void drawHeader(Graphics2D g, int w, int margin, int headerH, Data data) {
        int fontSize = clamp(headerH * 3 / 5, 9, 120);
        g.setFont(MapFont.font(Font.BOLD, fontSize));
        FontMetrics fm = g.getFontMetrics();
        int baseline = (headerH - fm.getHeight()) / 2 + fm.getAscent();

        String sub = data.subText;
        int subWidth = (sub == null || sub.isEmpty()) ? 0 : fm.stringWidth(sub);

        g.setColor(TEXT_MAIN);
        int titleMax = w - margin * 2 - (subWidth > 0 ? subWidth + margin : 0);
        g.drawString(truncate(g, data.title == null ? "" : data.title,
                Math.max(10, titleMax)), margin, baseline);

        if (subWidth > 0) {
            g.setColor(TEXT_SUB);
            g.drawString(sub, w - margin - subWidth, baseline);
        }
    }

    // ============================================================
    // レイアウト決定（列数・行高・フォント）
    // ============================================================

    /** 割り付け結果。 */
    private static final class Layout {
        int cols;
        int rowsPerCol;
        int colW;
        int labelH;
        int rowH;
        int fontSize;
    }

    /**
     * 列数・行高・フォントを決める。
     *
     * <p>列数ごとに「行高から決まるフォント」を求め、馬名の表示幅が
     * 4文字分以上確保できない場合はその列数の中でフォントを幅に合わせて
     * 縮める。そのうえで、最終フォントが最大になる列数を採用する
     * （同点なら列が少ない＝馬名が広い方）。列が多いほど1列の行数が減って
     * 行高は稼げるが、人気・単勝・脚質の固定セグメントもフォントに比例して
     * 広がるため、大きいボードでは2〜3列が最適になることが多い。</p>
     *
     * @param withLabel 列見出し行を置くか（出馬表のみ true）
     */
    private static Layout chooseLayout(Graphics2D g, int areaW, int areaH, int count, boolean withLabel) {
        int maxCols = areaW >= FOUR_COL_MIN_WIDTH ? MAX_COLS
                : areaW >= THREE_COL_MIN_WIDTH ? 3
                : areaW >= TWO_COL_MIN_WIDTH ? 2 : 1;
        maxCols = Math.min(maxCols, Math.max(1, count));
        int colGap = clamp(areaW / 96, 16, 96);

        Layout best = null;
        for (int cols = 1; cols <= maxCols; cols++) {
            Layout lay = new Layout();
            lay.cols = cols;
            lay.rowsPerCol = (count + cols - 1) / cols;
            lay.colW = (areaW - colGap * (cols - 1)) / cols;

            int rowH = Math.max(9, areaH / lay.rowsPerCol);
            lay.labelH = 0;
            if (withLabel && rowH >= LABEL_MIN_ROW_H) {
                lay.labelH = Math.max(10, rowH * 2 / 3);
                rowH = Math.max(9, (areaH - lay.labelH) / lay.rowsPerCol);
            }
            lay.rowH = rowH;
            lay.fontSize = clamp(rowH * 3 / 4, 7, MAX_FONT);
            // 幅に収まるまでフォントを縮める（馬名4文字分が最低ライン）
            while (lay.fontSize > 7 && !nameFits(g, lay)) {
                lay.fontSize = Math.max(7, lay.fontSize - Math.max(1, lay.fontSize / 12));
            }
            if (best == null || lay.fontSize > best.fontSize) {
                best = lay;
            }
        }
        return best;
    }

    /** その割り付けで馬名の表示幅（4文字分以上）が確保できるか。 */
    private static boolean nameFits(Graphics2D g, Layout lay) {
        g.setFont(MapFont.font(Font.BOLD, lay.fontSize));
        int[] seg = segments(g, lay.colW, lay.fontSize);
        int nameAvail = seg[0] - chipSize(lay.rowH, lay.fontSize) - 6;
        return nameAvail >= lay.fontSize * 4;
    }

    /** 馬番チップの一辺。行高に追随しつつ、フォントより極端に大きくはしない。 */
    private static int chipSize(int rowH, int fontSize) {
        return Math.max(8, Math.min(rowH - 6, fontSize + 10));
    }

    // ============================================================
    // 出馬表
    // ============================================================

    private static void drawEntries(Graphics2D g, int areaX, int areaY, int areaW, int areaH,
                                    List<EntryRow> entries) {
        if (entries.isEmpty() || areaH <= 0) {
            return;
        }
        Layout lay = chooseLayout(g, areaW, areaH, entries.size(), true);
        int colGap = clamp(areaW / 96, 16, 96);
        Font font = MapFont.font(Font.BOLD, lay.fontSize);
        g.setFont(font);

        for (int c = 0; c < lay.cols; c++) {
            int colX = areaX + c * (lay.colW + colGap);
            if (lay.labelH > 0) {
                drawColumnLabels(g, colX, areaY, lay.colW, lay.labelH, lay.fontSize);
            }
            for (int r = 0; r < lay.rowsPerCol; r++) {
                int index = c * lay.rowsPerCol + r;
                if (index >= entries.size()) {
                    break;
                }
                int rowY = areaY + lay.labelH + r * lay.rowH;
                if ((index % 2) == 1) {
                    g.setColor(ROW_ALT);
                    g.fillRect(colX, rowY, lay.colW, lay.rowH);
                }
                drawEntryRow(g, colX, rowY, lay.colW, lay.rowH, entries.get(index), font);
            }
        }
    }

    /** 列見出し（脚質／単勝／人気）を各列の右寄せ位置に合わせて描く。 */
    private static void drawColumnLabels(Graphics2D g, int x, int y, int colW, int labelH, int fontSize) {
        Font labelFont = MapFont.font(Font.PLAIN, Math.max(7, fontSize - 2));
        g.setFont(labelFont);
        FontMetrics fm = g.getFontMetrics();
        int baseline = y + (labelH - fm.getHeight()) / 2 + fm.getAscent();
        g.setColor(TEXT_DIM);
        int[] seg = segments(g, colW, fontSize);
        drawRight(g, "人気", x + seg[3], baseline);
        drawRight(g, "単勝", x + seg[2], baseline);
        drawRight(g, "脚質", x + seg[1], baseline);
    }

    /**
     * 1列分の区間境界 [名前の終わり, 脚質の右端, 単勝の右端, 人気の右端]（列左端からの px）。
     * 人気・単勝・脚質は右寄せの固定幅で、名前が残り幅を使う。
     * 計測は g の現在のフォントで行うため、呼び出し前に本文フォントを設定すること。
     */
    private static int[] segments(Graphics2D g, int colW, int fontSize) {
        FontMetrics fm = g.getFontMetrics();
        int popW = fm.stringWidth("16番人気") + 8;
        int oddsW = fm.stringWidth("999.9倍") + 8;
        int styleW = fm.stringWidth("追込") + 10;
        int popEnd = colW;
        int oddsEnd = popEnd - popW;
        int styleEnd = oddsEnd - oddsW;
        int nameEnd = styleEnd - styleW;
        return new int[]{Math.max(30, nameEnd), styleEnd, oddsEnd, popEnd};
    }

    private static void drawEntryRow(Graphics2D g, int x, int y, int colW, int rowH,
                                     EntryRow row, Font font) {
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        int baseline = y + (rowH - fm.getHeight()) / 2 + fm.getAscent();
        int[] seg = segments(g, colW, font.getSize());

        // 馬番チップ（パレット色の箱＋数字）
        int chip = chipSize(rowH, font.getSize());
        int chipY = y + (rowH - chip) / 2;
        int rgb = HorsePalette.rgb(row.number);
        g.setColor(new Color(rgb));
        g.fillRect(x, chipY, chip, chip);
        g.setColor(Color.BLACK);
        g.drawRect(x, chipY, chip, chip);
        String num = String.valueOf(row.number);
        int numFontSize = Math.max(7, chip * 3 / 4);
        g.setFont(MapFont.font(Font.BOLD, numFontSize));
        FontMetrics nfm = g.getFontMetrics();
        g.setColor(HorsePalette.isDark(row.number) ? Color.WHITE : Color.BLACK);
        g.drawString(num, x + (chip - nfm.stringWidth(num)) / 2,
                chipY + (chip - nfm.getHeight()) / 2 + nfm.getAscent());
        g.setFont(font);

        // 馬名（残り幅いっぱい、溢れたら切り詰め）
        int nameX = x + chip + 6;
        g.setColor(TEXT_MAIN);
        g.drawString(truncate(g, row.name, Math.max(10, seg[0] - (nameX - x))), nameX, baseline);

        // 脚質（淡色・右寄せ）
        g.setColor(TEXT_DIM);
        drawRight(g, row.style, x + seg[1], baseline);

        // 単勝オッズ（黄色・右寄せ）
        g.setColor(TEXT_SUB);
        drawRight(g, String.format(Locale.US, "%.1f倍", row.winOdds), x + seg[2], baseline);

        // 人気（白・右寄せ）
        g.setColor(TEXT_MAIN);
        drawRight(g, row.popularity + "番人気", x + seg[3], baseline);
    }

    // ============================================================
    // 結果
    // ============================================================

    private static void drawResults(Graphics2D g, int areaX, int areaY, int areaW, int areaH,
                                    List<ResultRow> results) {
        if (results.isEmpty() || areaH <= 0) {
            return;
        }
        Layout lay = chooseLayout(g, areaW, areaH, results.size(), false);
        int colGap = clamp(areaW / 96, 16, 96);
        Font font = MapFont.font(Font.BOLD, lay.fontSize);
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();

        for (int c = 0; c < lay.cols; c++) {
            int colX = areaX + c * (lay.colW + colGap);
            for (int r = 0; r < lay.rowsPerCol; r++) {
                int index = c * lay.rowsPerCol + r;
                if (index >= results.size()) {
                    break;
                }
                ResultRow row = results.get(index);
                int rowY = areaY + r * lay.rowH;
                if ((index % 2) == 1) {
                    g.setColor(ROW_ALT);
                    g.fillRect(colX, rowY, lay.colW, lay.rowH);
                }
                int baseline = rowY + (lay.rowH - fm.getHeight()) / 2 + fm.getAscent();
                int cx = colX;
                g.setColor(TEXT_SUB);
                String posText = row.position + "着 ";
                g.drawString(posText, cx, baseline);
                cx += fm.stringWidth(posText);

                int chip = chipSize(lay.rowH, lay.fontSize);
                int chipY = rowY + (lay.rowH - chip) / 2;
                int rgb = HorsePalette.rgb(row.number);
                g.setColor(new Color(rgb));
                g.fillRect(cx, chipY, chip, chip);
                g.setColor(Color.BLACK);
                g.drawRect(cx, chipY, chip, chip);
                cx += chip + 6;

                g.setColor(TEXT_MAIN);
                String main = row.number + "番 " + row.name;
                g.drawString(truncate(g, main, Math.max(10, lay.colW - (cx - colX))), cx, baseline);
            }
        }
    }

    // ============================================================
    // テキスト類
    // ============================================================

    private static void drawCenterText(Graphics2D g, int w, int areaY, int areaH,
                                       String text, int fontSize) {
        Font font = MapFont.font(Font.BOLD, fontSize);
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        String shown = truncate(g, text, w - 12);
        int x = (w - fm.stringWidth(shown)) / 2;
        int y = areaY + areaH / 2 - fm.getHeight() / 2 + fm.getAscent();
        g.setColor(TEXT_MAIN);
        g.drawString(shown, x, y);
    }

    /** 右寄せで文字列を描く（rightX は右端の座標）。 */
    private static void drawRight(Graphics2D g, String text, int rightX, int baseline) {
        FontMetrics fm = g.getFontMetrics();
        g.drawString(text, rightX - fm.stringWidth(text), baseline);
    }

    /** 幅に収まるよう文字列を切り詰める（末尾に …）。 */
    private static String truncate(Graphics2D g, String text, int maxWidth) {
        if (text == null) {
            return "";
        }
        FontMetrics fm = g.getFontMetrics();
        if (fm.stringWidth(text) <= maxWidth) {
            return text;
        }
        String suffix = "…";
        String s = text;
        while (!s.isEmpty() && fm.stringWidth(s + suffix) > maxWidth) {
            s = s.substring(0, s.length() - 1);
        }
        return s + suffix;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
