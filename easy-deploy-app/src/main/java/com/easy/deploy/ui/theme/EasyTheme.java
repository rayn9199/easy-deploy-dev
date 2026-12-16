package com.easy.deploy.ui.theme;

import javafx.css.PseudoClass;
import javafx.scene.Scene;

/**
 * 全局主题入口：统一加载样式表并提供共享样式类与伪类。
 */
public final class EasyTheme {

    /** 全局样式表资源路径 */
    public static final String STYLESHEET_PATH = "ui/easy-deploy.css";

    /** 操作层级样式类 */
    public static final String BTN_PRIMARY = "primary";
    public static final String BTN_SECONDARY = "secondary";
    public static final String BTN_DANGER = "danger";
    public static final String BTN_COMPACT = "compact";

    /** 技术数据等宽字体 */
    public static final String MONO = "mono";

    /** 状态伪类：success / warning / error / info 表示语义状态 */
    public static final PseudoClass ERROR = PseudoClass.getPseudoClass("error");

    private static final String[] FONT_RESOURCES = {
            "Inter-Regular.ttf", "Inter-Medium.ttf", "Inter-SemiBold.ttf", "Inter-Bold.ttf",
            "NotoSansSC-Regular.ttf", "NotoSansSC-Medium.ttf", "NotoSansSC-SemiBold.ttf", "NotoSansSC-Bold.ttf",
            "JetBrainsMono-Regular.ttf", "JetBrainsMono-Bold.ttf"
    };

    private static String stylesheetUrl;

    static {
        for (String fontResource : FONT_RESOURCES) {
            String path = "ui/fonts/" + fontResource;
            try (java.io.InputStream input = EasyTheme.class.getClassLoader().getResourceAsStream(path)) {
                if (input == null || javafx.scene.text.Font.loadFont(input, 12) == null) {
                    throw new IllegalStateException("Unable to load font: " + path);
                }
            } catch (java.io.IOException e) {
                throw new IllegalStateException("Unable to load font: " + path, e);
            }
        }
    }

    private EasyTheme() {
    }

    /**
     * 向场景挂载全局样式表（幂等，可重复调用），返回场景便于链式调用
     */
    public static Scene apply(Scene scene) {
        String url = stylesheetUrl();
        scene.getRoot().pseudoClassStateChanged(PseudoClass.getPseudoClass("zh"),
                com.easy.deploy.core.i18n.Messages.isChinese());
        if (!scene.getStylesheets().contains(url)) {
            scene.getStylesheets().add(url);
        }
        return scene;
    }

    public static String stylesheetUrl() {
        if (stylesheetUrl == null) {
            java.net.URL resource = EasyTheme.class.getClassLoader().getResource(STYLESHEET_PATH);
            if (resource == null) {
                throw new IllegalStateException("Missing stylesheet: " + STYLESHEET_PATH);
            }
            stylesheetUrl = resource.toExternalForm();
        }
        return stylesheetUrl;
    }
}
