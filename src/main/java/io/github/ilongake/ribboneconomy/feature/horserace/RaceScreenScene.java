package io.github.ilongake.ribboneconomy.feature.horserace;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * 大型スクリーン（額縁マップ壁）に表示する1シーン全体の描画（Bukkit非依存、java.awt のみ）。
 *
 * <p>キャンバス全体（幅タイル×128 × 高さタイル×128 px）を1枚の
 * {@link BufferedImage} に描き、タイルごとの MapRenderer が自分の領域だけを
 * 切り取って描く前提の絵を作る。レイアウトは画面の形で2通りある：</p>
 *
 * <p><b>横長レイアウト</b>（幅＞高さ かつ 幅400px以上。テレビのGPSパネル風）：</p>
 * <pre>
 * ┌──────────────────────────────────┬───────────────┐
 * │                                  │ レース名        │
 * │ 直線トラック帯＋馬ドット             │ 残り距離・速度   │
 * │                                  │ 先頭3頭         │
 * └──────────────────────────────────┴───────────────┘
 * </pre>
 *
 * <p><b>標準レイアウト</b>（縦長・正方形）：</p>
 * <pre>
 * ┌──────────────────────────────────────────────┐
 * │ ヘッダー帯：レース名（左）／残り距離・速度（右）  │
 * ├──────────────────────────────────┬───────────┤
 * │                                  │ 先頭3頭    │
 * │ 直線トラック帯＋馬ドット             │ ボックス   │
 * │                                  │ （広い場合） │
 * └──────────────────────────────────┴───────────┘
 * </pre>
 *
 * <ul>
 *   <li>標準レイアウトの先頭3頭ボックスは、横幅に余裕があればコース図の
 *       右パネル、なければヘッダー下の横帯（3行）に出す。どちらも入らない
 *       小さい画面では省略する</li>
 *   <li>1×1タイル（128×128）のような極小スクリーンではトラック帯のみに
 *       フォールバックする</li>
 *   <li>コース表示は実際のコース形状を描かず、画面に固定した
 *       <b>横一本の直線トラック帯</b>にする：左端がスタート、右端がゴールで、
 *       帯は面として描く（芝の面＋上下の縁取り線）。スタートライン（白）と
 *       ゴールライン（チェッカー）の目印入り。帯の太さはコースエリアの
 *       高さに比例する</li>
 *   <li>馬ドットは {@link HorsePalette} のRGBの円＋白／黒の馬番数字で、
 *       各馬の<b>進捗割合</b>（走行距離÷総距離、0.0〜1.0）に応じて帯の
 *       左→右に配置する。縦位置は帯の中央を基本に、馬番ごとに3レーンで
 *       上下にずらし、ドット同士が完全に重ならないようにする。
 *       進行率の小さい順に描く（先頭が一番上）</li>
 *   <li>発走カウントダウン中は {@link Data#bigCenterText} の数字を
 *       コースエリアの中央に大きく出す</li>
 *   <li>日本語テキストは {@link MapFont}（同梱の M PLUS 1p）で描く。
 *       サーバーJVMに日本語フォントがなくても漢字が出る</li>
 * </ul>
 */
public final class RaceScreenScene {

    /** 表示モード。 */
    public enum Mode {
        /** コース未設定。 */
        NO_COURSE,
        /** レース待機中。 */
        IDLE,
        /** 馬券販売中。 */
        BETTING,
        /** レース中（ライブ）。 */
        RUNNING,
        /** ゴール後（結果表示）。 */
        FINISHED
    }

    /** 馬ドット1頭分（馬番と進捗割合）。 */
    public static final class Dot {
        public final int number;      // 馬番（1始まり）
        public final double fraction; // 進捗割合 0.0〜1.0（ゴール後は1.0）

        public Dot(int number, double fraction) {
            this.number = number;
            this.fraction = fraction;
        }
    }

    /** 先頭3頭ボックスの1行（順位・馬番・馬名・単勝オッズ）。 */
    public static final class LeaderRow {
        public final int position; // 順位（1始まり）
        public final int number;   // 馬番（1始まり）
        public final String name;
        public final double winOdds;

        public LeaderRow(int position, int number, String name, double winOdds) {
            this.position = position;
            this.number = number;
            this.name = name;
            this.winOdds = winOdds;
        }
    }

    /** 結果表示の1行（着順テキストと、その馬の馬番＝チップの色用）。 */
    public static final class ResultRow {
        public final int number; // 馬番（1始まり）
        public final String text;

        public ResultRow(int number, String text) {
            this.number = number;
            this.text = text;
        }
    }

    /** 描画入力一式。 */
    public static final class Data {
        public Mode mode = Mode.IDLE;
        /** コースが設定済みか（トラック帯を描くかどうか）。false のときは「コース未設定」表示。 */
        public boolean courseReady = false;
        /** ヘッダー／パネルのタイトル（レース名など）。 */
        public String title = "";
        /** サブテキスト（残り距離など）。null 可。 */
        public String subText;
        /** 2行目のサブテキスト（先頭馬の速度「58.4 km/h」など）。null 可。 */
        public String speedText;
        /** 画面中央に出すメインテキスト（待機中など）。null 可。 */
        public String centerText;
        /** コースエリアの中央に大きく出すテキスト（発走カウントダウンの数字など）。null 可。 */
        public String bigCenterText;
        /** 馬ドット（レース中・結果表示）。進捗割合で帯の上に配置する。 */
        public List<Dot> dots = new ArrayList<>();
        /** 先頭3頭（レース中のみ）。 */
        public List<LeaderRow> leaders = new ArrayList<>();
        /** 結果行（ゴール後のみ）。 */
        public List<ResultRow> results = new ArrayList<>();
    }

    // 色
    private static final Color BG = new Color(0x0A3520);        // 濃い緑
    private static final Color BG_PANEL = new Color(0x0E4630);  // ヘッダー・パネルの帯
    private static final Color TRACK_EDGE = new Color(0x1F7A4D);  // トラック帯の縁取り
    private static final Color TRACK_TURF = new Color(0x2F9E63);  // トラック帯の芝の面
    private static final Color TRACK_INNER = new Color(0x8FE3AE); // トラック帯の内側（明るい濃淡）
    private static final Color TEXT_MAIN = new Color(0xFFFFFF);
    private static final Color TEXT_SUB = new Color(0xFFE082);

    /** これ以下のキャンバスはトラック帯のみにフォールバックする（1×1タイル相当）。 */
    private static final int TINY_LIMIT = 140;
    /** 横長レイアウトにするキャンバス幅の下限（px）。これ未満は標準レイアウト。 */
    private static final int WIDE_MIN_WIDTH = 400;

    private RaceScreenScene() {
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

        boolean hasCourse = data.courseReady;

        // 極小スクリーン（1×1タイル相当）はトラック帯のみ
        if (w <= TINY_LIMIT && h <= TINY_LIMIT) {
            if (hasCourse) {
                Band band = new Band(4, 4, w - 8, h - 8);
                drawTrack(g, band);
                if (data.mode == Mode.RUNNING || data.mode == Mode.FINISHED) {
                    drawDots(g, data, band);
                }
            } else {
                drawCenterText(g, w / 2, 0, h, "コース未設定", 12, w - 12);
            }
            return;
        }

        // 横長スクリーンはGPSパネル風レイアウト（左=トラック帯／右=情報パネル）
        if (w > h && w >= WIDE_MIN_WIDTH) {
            paintWide(g, w, h, data, hasCourse);
            return;
        }
        paintStandard(g, w, h, data, hasCourse);
    }

    // ============================================================
    // 横長レイアウト（左=トラック帯／右=情報パネル、ヘッダー帯なし）
    // ============================================================

    private static void paintWide(Graphics2D g, int w, int h, Data data, boolean hasCourse) {
        int margin = Math.max(6, Math.min(w, h) / 16);

        // 右パネル（レース名・残り距離・速度・先頭3頭／結果をまとめる）
        int panelW = clamp(w * 34 / 100, 200, Math.max(420, w / 2));
        int panelX = w - margin - panelW;
        int panelY = margin;
        int panelH = h - margin * 2;

        // トラック帯の描画エリア（パネルの左側いっぱい）
        int areaX = margin;
        int areaY = margin;
        int areaW = panelX - margin - areaX;
        int areaH = h - margin * 2;

        g.setColor(BG_PANEL);
        g.fillRect(panelX, panelY, panelW, panelH);
        drawWidePanel(g, data, panelX, panelY, panelW, panelH);

        Band band = null;
        if (hasCourse && areaW > 10 && areaH > 10) {
            band = new Band(areaX, areaY, areaW, areaH);
            drawTrack(g, band);
        } else if (data.mode == Mode.NO_COURSE) {
            drawCenterText(g, areaX + areaW / 2, areaY, Math.max(10, areaH),
                    "コース未設定", clamp(h / 8, 10, 96), Math.max(10, areaW - 12));
        }

        switch (data.mode) {
            case RUNNING, FINISHED -> {
                if (band != null) {
                    drawDots(g, data, band);
                }
            }
            case IDLE, BETTING -> {
                if (data.centerText != null && !data.centerText.isEmpty()) {
                    drawCenterText(g, areaX + areaW / 2, areaY, Math.max(10, areaH),
                            data.centerText, clamp(h / 7, 11, 96), Math.max(10, areaW - 12));
                }
            }
            default -> {
            }
        }

        if (data.bigCenterText != null && !data.bigCenterText.isEmpty()
                && areaW > 10 && areaH > 10) {
            drawBigCenterText(g, data.bigCenterText, areaX, areaY, areaW, areaH);
        }
    }

    /** 横長レイアウトの右パネル：タイトル→残り距離・速度→先頭3頭（または結果）。 */
    private static void drawWidePanel(Graphics2D g, Data data, int x, int y, int panelW, int panelH) {
        int pad = 8;
        int innerX = x + pad;
        int innerW = panelW - pad * 2;
        int cursorY = y + pad;

        // タイトル（レース名）。パネル幅に収まるよう必要ならフォントを縮める
        String title = data.title == null ? "" : data.title;
        int titleFontSize = clamp(panelH * 16 / 100, 10, 64);
        Font titleFont = MapFont.font(Font.BOLD, titleFontSize);
        while (titleFontSize > 10
                && g.getFontMetrics(titleFont).stringWidth(title) > Math.max(10, innerW)) {
            titleFontSize -= 2;
            titleFont = MapFont.font(Font.BOLD, titleFontSize);
        }
        g.setFont(titleFont);
        FontMetrics tfm = g.getFontMetrics();
        g.setColor(TEXT_MAIN);
        g.drawString(truncate(g, title, Math.max(10, innerW)),
                innerX, cursorY + tfm.getAscent());
        cursorY += tfm.getHeight() + pad;

        // サブテキスト（残り距離／結果確定／馬券販売中など）
        int infoFontSize = clamp(panelH * 12 / 100, 9, 48);
        Font infoFont = MapFont.font(Font.BOLD, infoFontSize);
        FontMetrics ifm = g.getFontMetrics(infoFont);
        if (data.subText != null && !data.subText.isEmpty()) {
            g.setFont(infoFont);
            g.setColor(TEXT_SUB);
            g.drawString(truncate(g, data.subText, Math.max(10, innerW)),
                    innerX, cursorY + ifm.getAscent());
            cursorY += ifm.getHeight() + 2;
        }
        if (data.speedText != null && !data.speedText.isEmpty()) {
            g.setFont(infoFont);
            g.setColor(TEXT_MAIN);
            g.drawString(truncate(g, data.speedText, Math.max(10, innerW)),
                    innerX, cursorY + ifm.getAscent());
            cursorY += ifm.getHeight() + 2;
        }
        cursorY += pad;

        int remainH = y + panelH - pad - cursorY;
        if (remainH <= 0) {
            return;
        }
        if (data.mode == Mode.RUNNING && !data.leaders.isEmpty()) {
            int rows = Math.min(3, data.leaders.size());
            int rowH = clamp(remainH / rows, 14, 120);
            Font font = MapFont.font(Font.BOLD, clamp(rowH * 3 / 5, 8, 72));
            for (int i = 0; i < rows; i++) {
                drawLeaderRow(g, innerX, cursorY + i * rowH, innerW, rowH, data.leaders.get(i), font);
            }
        } else if (data.mode == Mode.FINISHED && !data.results.isEmpty()) {
            int rows = data.results.size();
            int rowH = clamp(remainH / rows, 14, 120);
            Font font = MapFont.font(Font.BOLD, clamp(rowH * 3 / 5, 8, 72));
            g.setFont(font);
            FontMetrics fm = g.getFontMetrics();
            int chip = Math.max(6, rowH - 8);
            for (int i = 0; i < rows; i++) {
                ResultRow row = data.results.get(i);
                int rowY = cursorY + i * rowH;
                int baseline = rowY + (rowH - fm.getHeight()) / 2 + fm.getAscent();
                int chipY = rowY + (rowH - chip) / 2;
                int rgb = HorsePalette.rgb(row.number);
                g.setColor(new Color(rgb));
                g.fillRect(innerX, chipY, chip, chip);
                g.setColor(Color.BLACK);
                g.drawRect(innerX, chipY, chip, chip);
                g.setColor(TEXT_MAIN);
                g.drawString(truncate(g, row.text, Math.max(10, innerW - chip - 8)),
                        innerX + chip + 8, baseline);
            }
        }
    }

    // ============================================================
    // 標準レイアウト（縦長・正方形）
    // ============================================================

    private static void paintStandard(Graphics2D g, int w, int h, Data data, boolean hasCourse) {
        int margin = Math.max(6, Math.min(w, h) / 16);
        int headerH = Math.max(18, h / 6);

        // 先頭3頭の置き場所を決める
        boolean showLeaders = data.mode == Mode.RUNNING && !data.leaders.isEmpty();
        boolean leaderPanel = showLeaders && w >= 380;
        boolean leaderStrip = showLeaders && !leaderPanel && h >= 300;

        // ヘッダー帯
        g.setColor(BG_PANEL);
        g.fillRect(0, 0, w, headerH);
        drawHeader(g, w, margin, headerH, data);

        // トラック帯の描画エリア
        int areaX = margin;
        int areaY = headerH + margin;
        int areaW = w - margin * 2;
        int areaH = h - areaY - margin;
        if (leaderStrip) {
            int stripH = leaderRowHeight(Math.min(w, h)) * Math.min(3, data.leaders.size()) + 4;
            drawLeaderStrip(g, areaX, areaY, areaW, data.leaders, Math.min(w, h));
            areaY += stripH + margin / 2;
            areaH -= stripH + margin / 2;
        }
        int panelW = 0;
        if (leaderPanel) {
            panelW = clamp(w * 32 / 100, 140, Math.max(420, w / 2));
            areaW -= panelW + margin;
        }

        Band band = null;
        if (hasCourse && areaW > 10 && areaH > 10) {
            band = new Band(areaX, areaY, areaW, areaH);
            drawTrack(g, band);
        } else if (data.mode == Mode.NO_COURSE) {
            drawCenterText(g, w / 2, areaY, Math.max(10, areaH), "コース未設定",
                    clamp(h / 8, 10, 96), w - 12);
        }

        switch (data.mode) {
            case RUNNING -> {
                if (band != null) {
                    drawDots(g, data, band);
                }
                if (leaderPanel) {
                    drawLeaderPanel(g, w - margin - panelW, headerH + margin,
                            panelW, h - headerH - margin * 2,
                            data.leaders, Math.min(w, h));
                }
            }
            case FINISHED -> {
                if (band != null) {
                    drawDots(g, data, band);
                }
                drawResults(g, data, areaX, areaY, areaW, Math.min(w, h));
            }
            case IDLE, BETTING -> {
                if (data.centerText != null && !data.centerText.isEmpty()) {
                    drawCenterText(g, w / 2, areaY, Math.max(10, areaH), data.centerText,
                            clamp(h / 7, 11, 96), w - 12);
                }
            }
            default -> {
            }
        }

        if (data.bigCenterText != null && !data.bigCenterText.isEmpty()
                && areaW > 10 && areaH > 10) {
            drawBigCenterText(g, data.bigCenterText, areaX, areaY, areaW, areaH);
        }
    }

    // ============================================================
    // ヘッダーと先頭3頭
    // ============================================================

    private static void drawHeader(Graphics2D g, int w, int margin, int headerH, Data data) {
        String sub = data.subText;
        String speed = data.speedText;
        boolean twoLines = speed != null && !speed.isEmpty() && headerH >= 32;
        // 2行表示のときは、2行分がヘッダー帯に収まるよう少し小さくする
        int fontSize = twoLines
                ? clamp(headerH * 2 / 5, 9, 120)
                : clamp(headerH * 3 / 5, 9, 120);
        Font font = MapFont.font(Font.BOLD, fontSize);
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        Font small = twoLines
                ? MapFont.font(Font.BOLD, Math.max(8, fontSize * 2 / 3)) : null;
        FontMetrics sm = twoLines ? g.getFontMetrics(small) : null;

        int subWidth = 0;
        if (sub != null && !sub.isEmpty()) {
            subWidth = Math.max(subWidth, fm.stringWidth(sub));
        }
        if (twoLines) {
            subWidth = Math.max(subWidth, sm.stringWidth(speed));
        }

        // タイトル（左）
        int titleMaxWidth = w - margin * 2 - (subWidth > 0 ? subWidth + margin : 0);
        int titleBaseline = (headerH - fm.getHeight()) / 2 + fm.getAscent();
        g.setColor(TEXT_MAIN);
        g.drawString(truncate(g, data.title == null ? "" : data.title,
                Math.max(10, titleMaxWidth)), margin, titleBaseline);

        // 右側：残り距離（1行目）と速度（2行目）
        if (twoLines) {
            // 2行ブロック全体を帯の中央に置く
            int top = Math.max(0, (headerH - (fm.getHeight() + sm.getHeight())) / 2);
            if (sub != null && !sub.isEmpty()) {
                g.setColor(TEXT_SUB);
                g.drawString(sub, w - margin - fm.stringWidth(sub), top + fm.getAscent());
            }
            g.setFont(small);
            g.setColor(TEXT_MAIN);
            g.drawString(speed, w - margin - sm.stringWidth(speed),
                    top + fm.getHeight() + sm.getAscent());
            g.setFont(font);
        } else if (sub != null && !sub.isEmpty()) {
            int baseline = (headerH - fm.getHeight()) / 2 + fm.getAscent();
            g.setColor(TEXT_SUB);
            g.drawString(sub, w - margin - fm.stringWidth(sub), baseline);
        }
    }

    /** 先頭3頭ボックスの1行の高さ。 */
    private static int leaderRowHeight(int minDim) {
        return clamp(minDim / 12, 14, 120);
    }

    /** 先頭3頭を右パネルに描く。 */
    private static void drawLeaderPanel(Graphics2D g, int x, int y, int panelW, int panelH,
                                        List<LeaderRow> leaders, int minDim) {
        g.setColor(BG_PANEL);
        g.fillRect(x, y, panelW, panelH);
        int rowH = leaderRowHeight(minDim);
        int fontSize = clamp(rowH * 3 / 5, 8, 72);
        Font font = MapFont.font(Font.BOLD, fontSize);
        g.setFont(font);
        int rows = Math.min(3, leaders.size());
        int totalH = rowH * rows;
        int startY = y + Math.max(4, (panelH - totalH) / 2);
        for (int i = 0; i < rows; i++) {
            drawLeaderRow(g, x + 6, startY + i * rowH, panelW - 12, rowH, leaders.get(i), font);
        }
    }

    /** 先頭3頭をヘッダー下の横帯（3行）に描く。 */
    private static void drawLeaderStrip(Graphics2D g, int x, int y, int stripW,
                                        List<LeaderRow> leaders, int minDim) {
        int rowH = leaderRowHeight(minDim);
        int fontSize = clamp(rowH * 3 / 5, 8, 72);
        Font font = MapFont.font(Font.BOLD, fontSize);
        g.setFont(font);
        int rows = Math.min(3, leaders.size());
        for (int i = 0; i < rows; i++) {
            drawLeaderRow(g, x, y + i * rowH, stripW, rowH, leaders.get(i), font);
        }
    }

    /** 先頭3頭の1行：順位・色チップ・馬番・馬名・単勝オッズ。 */
    private static void drawLeaderRow(Graphics2D g, int x, int y, int rowW, int rowH,
                                      LeaderRow row, Font font) {
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        int baseline = y + (rowH - fm.getHeight()) / 2 + fm.getAscent();
        int chip = Math.max(6, rowH - 8);
        int chipY = y + (rowH - chip) / 2;

        // オッズは右寄せ
        String oddsText = String.format(java.util.Locale.US, "%.1f倍", row.winOdds);
        int oddsWidth = fm.stringWidth(oddsText);

        int cx = x;
        g.setColor(TEXT_SUB);
        String posText = row.position + " ";
        g.drawString(posText, cx, baseline);
        cx += fm.stringWidth(posText);

        int rgb = HorsePalette.rgb(row.number);
        g.setColor(new Color(rgb));
        g.fillRect(cx, chipY, chip, chip);
        g.setColor(Color.BLACK);
        g.drawRect(cx, chipY, chip, chip);
        cx += chip + 4;

        g.setColor(TEXT_MAIN);
        String main = row.number + "番 " + row.name;
        int mainMax = rowW - (cx - x) - oddsWidth - 8;
        g.drawString(truncate(g, main, Math.max(10, mainMax)), cx, baseline);

        g.setColor(TEXT_SUB);
        g.drawString(oddsText, x + rowW - oddsWidth, baseline);
    }

    // ============================================================
    // トラック帯と馬
    // ============================================================

    /**
     * 直線トラック帯の配置（描画エリア内での帯の矩形とドット配置）。
     *
     * <p>帯は描画エリアの縦中央に置く。太さはエリアの高さに比例させ、
     * ドット（直径＋上下のレーンずれ）が帯からはみ出さない太さにする。
     * ドットの中心 x は進捗割合で左端（スタート）→右端（ゴール）に線形に動き、
     * 中心 y は馬番で決まる3レーン（上・中央・下）のいずれかになる。</p>
     */
    private static final class Band {
        final int x;     // 帯の左端
        final int y;     // 帯の上端
        final int w;     // 帯の幅
        final int h;     // 帯の太さ
        final int r;     // ドット半径
        final int runX0; // ドット中心の左端（進捗0.0の位置）
        final int runX1; // ドット中心の右端（進捗1.0の位置）

        Band(int areaX, int areaY, int areaW, int areaH) {
            int bandH = clamp(areaH * 45 / 100, 12, 220);
            // 横に細長いエリアでは太さが幅を圧迫しないよう抑える
            bandH = Math.min(bandH, Math.max(12, areaW / 2));
            this.h = bandH;
            this.x = areaX;
            this.w = areaW;
            this.y = areaY + (areaH - bandH) / 2;
            this.r = clamp(bandH / 4, 3, 60);
            int pad = r + Math.max(2, bandH / 12);
            this.runX0 = areaX + pad;
            this.runX1 = areaX + areaW - pad;
        }

        int centerY() {
            return y + h / 2;
        }

        /** 進捗割合（0.0〜1.0）→ ドット中心の x 座標。 */
        int dotX(double fraction) {
            double f = Math.max(0.0, Math.min(1.0, fraction));
            return (int) Math.round(runX0 + f * (runX1 - runX0));
        }

        /** 馬番 → ドット中心の y 座標（3レーンに振り分け）。 */
        int dotY(int number) {
            int lane = (number - 1) % 3 - 1; // -1（上）, 0（中央）, +1（下）
            return centerY() + lane * (r * 3 / 4);
        }
    }

    /**
     * 直線トラック帯を描く：縁取り（上下）→芝の面→内側の明るい帯の3層で
     * 「面」として描き、左端にスタートライン（白）、右端にゴールライン
     * （チェッカー）を入れる。
     */
    private static void drawTrack(Graphics2D g, Band band) {
        int edge = Math.max(2, band.h / 10);
        // 縁取り
        g.setColor(TRACK_EDGE);
        g.fillRect(band.x, band.y, band.w, band.h);
        // 芝の面
        g.setColor(TRACK_TURF);
        g.fillRect(band.x, band.y + edge, band.w, band.h - edge * 2);
        // 内側の明るい帯（中央）
        int innerH = Math.max(2, band.h * 2 / 5);
        g.setColor(TRACK_INNER);
        g.fillRect(band.x, band.centerY() - innerH / 2, band.w, innerH);

        // スタートライン（白の縦線、進捗0.0の位置）
        int lineW = Math.max(3, band.h / 8);
        g.setColor(Color.WHITE);
        g.fillRect(band.runX0 - lineW / 2, band.y, lineW, band.h);
        // ゴールライン（チェッカー、進捗1.0の位置を中心に）
        drawGoalLine(g, band);
    }

    /** ゴールライン：黒白のチェッカーを縦帯状に描く。 */
    private static void drawGoalLine(Graphics2D g, Band band) {
        int cols = 2;
        int rows = 6;
        int cellW = Math.max(3, band.h / 8);
        int cellH = band.h / rows;
        int x0 = band.runX1 - cellW * cols / 2;
        for (int row = 0; row < rows; row++) {
            int y0 = band.y + row * cellH;
            int y1 = row == rows - 1 ? band.y + band.h : y0 + cellH;
            for (int col = 0; col < cols; col++) {
                g.setColor((row + col) % 2 == 0 ? Color.BLACK : Color.WHITE);
                g.fillRect(x0 + col * cellW, y0, cellW, y1 - y0);
            }
        }
    }

    /**
     * 馬ドットを進捗割合で帯の上に描く。
     * 進行率の小さい順に描く（先頭が最後＝一番上）。
     */
    private static void drawDots(Graphics2D g, Data data, Band band) {
        if (data.dots.isEmpty()) {
            return;
        }
        int r = band.r;
        List<Dot> sorted = new ArrayList<>(data.dots);
        sorted.sort((a, b) -> Double.compare(a.fraction, b.fraction));

        Font numFont = MapFont.font(Font.BOLD, Math.max(8, (int) (r * 1.45)));
        g.setFont(numFont);
        FontMetrics fm = g.getFontMetrics();
        for (Dot dot : sorted) {
            int cx = band.dotX(dot.fraction);
            int cy = band.dotY(dot.number);
            int rgb = HorsePalette.rgb(dot.number);
            g.setColor(new Color(rgb));
            g.fillOval(cx - r, cy - r, r * 2, r * 2);
            g.setColor(Color.BLACK);
            g.setStroke(new BasicStroke(1.2f));
            g.drawOval(cx - r, cy - r, r * 2, r * 2);
            String label = String.valueOf(dot.number);
            int tx = cx - fm.stringWidth(label) / 2;
            int ty = cy - fm.getHeight() / 2 + fm.getAscent();
            g.setColor(HorsePalette.isDark(dot.number) ? Color.WHITE : Color.BLACK);
            g.drawString(label, tx, ty);
        }
    }

    // ============================================================
    // テキスト類
    // ============================================================

    private static void drawResults(Graphics2D g, Data data,
                                    int areaX, int areaY, int areaW, int minDim) {
        if (data.results.isEmpty()) {
            return;
        }
        int fontSize = clamp(minDim / 11, 9, 96);
        Font font = MapFont.font(Font.BOLD, fontSize);
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        int rowH = fm.getHeight() + 4;
        int chip = Math.max(6, fontSize - 2);
        int y = areaY + fm.getAscent();
        for (ResultRow row : data.results) {
            int rgb = HorsePalette.rgb(row.number);
            g.setColor(new Color(rgb));
            g.fillRect(areaX, y - chip + 2, chip, chip);
            g.setColor(Color.BLACK);
            g.drawRect(areaX, y - chip + 2, chip, chip);
            g.setColor(TEXT_MAIN);
            g.drawString(truncate(g, row.text, areaW - chip - 8), areaX + chip + 8, y);
            y += rowH;
        }
    }

    /** 中央テキストを描く。cx はテキスト中心の x 座標、maxWidth は切り詰め幅。 */
    private static void drawCenterText(Graphics2D g, int cx, int areaY, int areaH,
                                       String text, int fontSize, int maxWidth) {
        Font font = MapFont.font(Font.BOLD, fontSize);
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        String shown = truncate(g, text, Math.max(10, maxWidth));
        int x = cx - fm.stringWidth(shown) / 2;
        int y = areaY + areaH / 2 - fm.getHeight() / 2 + fm.getAscent();
        g.setColor(TEXT_MAIN);
        g.drawString(shown, x, y);
    }

    /** カウントダウン数字などをコースエリア中央に大きく描く（黒い影つき）。 */
    private static void drawBigCenterText(Graphics2D g, String text,
                                          int areaX, int areaY, int areaW, int areaH) {
        int fontSize = clamp(Math.min(areaW, areaH) * 55 / 100, 20, 220);
        Font font = MapFont.font(Font.BOLD, fontSize);
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        int x = areaX + (areaW - fm.stringWidth(text)) / 2;
        int y = areaY + areaH / 2 - fm.getHeight() / 2 + fm.getAscent();
        g.setColor(Color.BLACK);
        g.drawString(text, x + 3, y + 3);
        g.setColor(TEXT_SUB);
        g.drawString(text, x, y);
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
