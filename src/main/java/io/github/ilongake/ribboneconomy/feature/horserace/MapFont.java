package io.github.ilongake.ribboneconomy.feature.horserace;

import java.awt.Font;
import java.awt.FontFormatException;
import java.io.IOException;
import java.io.InputStream;
import java.util.logging.Logger;

/**
 * マップ描画（出馬表ボード／GPSスクリーン）専用のフォント供給クラス。
 *
 * <p>描画に論理フォント SansSerif を使うと、サーバーの Java 実行環境に
 * 日本語フォントが入っていない場合に日本語がすべて豆腐（□）になってしまう。
 * そのため日本語フォント「M PLUS 1p」（SIL Open Font License 1.1）を
 * プラグインのリソース（/fonts/）に同梱し、ここから読み込んで使う。
 * 読み込みに失敗した場合は従来どおり SansSerif にフォールバックする。</p>
 *
 * <p>Bukkit 非依存。シーンクラスからは {@link #font(int, int)} を呼ぶだけでよく、
 * 初回呼び出し時に遅延読み込みされる。プラグイン起動時に
 * {@link #init(Logger)} を呼んでおくと、失敗時の警告をログに残せる。</p>
 */
public final class MapFont {

    private static final String REGULAR_RESOURCE = "/fonts/MPLUS1p-Regular.ttf";
    private static final String BOLD_RESOURCE = "/fonts/MPLUS1p-Bold.ttf";
    private static final String FALLBACK_FAMILY = "SansSerif";

    /** サイズ1で読み込んだ同梱フォント（Regular）。読み込めなければ null。 */
    private static Font regularBase;
    /** サイズ1で読み込んだ同梱フォント（Bold 実ファイル）。読み込めなければ null。 */
    private static Font boldBase;
    private static boolean attempted;

    private MapFont() {
    }

    /** プラグイン起動時に呼ぶ初期化。失敗しても例外は投げず、警告ログのみ。 */
    public static void init(Logger logger) {
        ensureLoaded(logger);
        if (logger != null) {
            if (regularBase != null) {
                logger.info("マップ描画用フォント（M PLUS 1p）を読み込みました。");
            } else {
                logger.warning("同梱フォント（M PLUS 1p）を読み込めなかったため、"
                        + "マップ描画は SansSerif で代用します（日本語が□になる環境があります）。");
            }
        }
    }

    private static synchronized void ensureLoaded(Logger logger) {
        if (attempted) {
            return;
        }
        attempted = true;
        regularBase = load(REGULAR_RESOURCE, logger);
        boldBase = load(BOLD_RESOURCE, logger);
    }

    private static Font load(String resourcePath, Logger logger) {
        try (InputStream in = MapFont.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                if (logger != null) {
                    logger.warning("同梱フォントのリソースが見つかりません: " + resourcePath);
                }
                return null;
            }
            return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (FontFormatException | IOException e) {
            if (logger != null) {
                logger.warning("同梱フォントの読み込みに失敗しました: " + resourcePath
                        + " (" + e.getMessage() + ")");
            }
            return null;
        }
    }

    /**
     * 指定スタイル・サイズの描画用フォントを返す。
     * 太字は同梱 Bold 実ファイルを優先し、なければ Regular の太字合成、
     * 同梱フォント自体がなければ SansSerif にフォールバックする。
     */
    public static Font font(int style, int size) {
        return font(style, (float) size);
    }

    /** {@link #font(int, int)} の float サイズ版。 */
    public static Font font(int style, float size) {
        ensureLoaded(null);
        boolean wantBold = (style & Font.BOLD) != 0;
        if (wantBold && boldBase != null) {
            // Bold 実ファイルを使うので、BOLD ビットは外して二重の太字合成を避ける
            return boldBase.deriveFont(style & ~Font.BOLD, size);
        }
        if (regularBase != null) {
            return regularBase.deriveFont(style, size);
        }
        if (boldBase != null) {
            return boldBase.deriveFont(style & ~Font.BOLD, size);
        }
        return new Font(FALLBACK_FAMILY, style, Math.max(1, Math.round(size)));
    }

    /** 同梱フォント（Regular）が読み込めているか。診断・テスト用。 */
    public static boolean isBundledLoaded() {
        ensureLoaded(null);
        return regularBase != null;
    }

    /** 同梱フォントのベース（サイズ1）。未読み込みなら null。診断・テスト用。 */
    public static Font baseFont(boolean bold) {
        ensureLoaded(null);
        return bold ? boldBase : regularBase;
    }
}
