package com.easy.deploy.ui.component.common;

import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;

/**
 * 16px 网格线性图标，使用 SVGPath 以便 CSS 着色，不依赖 ImageView 渲染 SVG。
 */
public final class EasyIcons {

    private EasyIcons() {
    }

    /** 分支图标（Git branch） */
    public static SVGPath branch() {
        SVGPath path = new SVGPath();
        path.setContent("M6 3v12 M6 9a3 3 0 1 0 0-6 M14 3a3 3 0 1 0 0 6 M14 9v6a3 3 0 0 1-3 3H9");
        outline(path);
        return path;
    }

    /** 刷新（圆形箭头） */
    public static SVGPath refresh() {
        SVGPath path = new SVGPath();
        path.setContent("M21 12a9 9 0 1 1-2.64-6.36 M21 3v6h-6");
        outline(path);
        return path;
    }

    /** 上传/发布 */
    public static SVGPath upload() {
        SVGPath path = new SVGPath();
        path.setContent("M12 16V4 M6 10l6-6 6 6 M5 20h14");
        outline(path);
        return path;
    }

    /** 对勾 */
    public static SVGPath check() {
        SVGPath path = new SVGPath();
        path.setContent("M20 6L9 17l-5-5");
        outline(path);
        return path;
    }

    /** 关闭 × */
    public static SVGPath close() {
        SVGPath path = new SVGPath();
        path.setContent("M18 6L6 18 M6 6l12 12");
        outline(path);
        return path;
    }

    /** 最小化 — */
    public static SVGPath minimize() {
        SVGPath path = new SVGPath();
        path.setContent("M5 12h14");
        outline(path);
        return path;
    }

    /** 最大化 □ */
    public static SVGPath maximize() {
        SVGPath path = new SVGPath();
        path.setContent("M4 4h16v16H4V4z");
        outline(path);
        return path;
    }

    /** 复制 */
    public static SVGPath copy() {
        SVGPath path = new SVGPath();
        path.setContent("M9 9h10v10H9V9z M5 5h10v2H5v10h2v-2");
        outline(path);
        return path;
    }

    /** 筛选 */
    public static SVGPath filter() {
        SVGPath path = new SVGPath();
        path.setContent("M4 4h16l-6 7v5l-4 2v-7L4 4z");
        outline(path);
        return path;
    }

    public static SVGPath search() {
        SVGPath path = new SVGPath();
        path.setContent("M10.5 4a6.5 6.5 0 1 0 0 13 6.5 6.5 0 0 0 0-13z M15.5 15.5L21 21");
        outline(path);
        return path;
    }

    /** 删除（垃圾桶） */
    public static SVGPath trash() {
        SVGPath path = new SVGPath();
        path.setContent("M4 7h16 M9 7V5h6v2 M6 7l1 13h10l1-13 M10 11v6 M14 11v6");
        outline(path);
        return path;
    }

    /** 信息/状态圆点 */
    public static SVGPath dot(Color color) {
        SVGPath path = new SVGPath();
        path.setContent("M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16z");
        path.setFill(color);
        return path;
    }

    private static void outline(SVGPath path) {
        path.setFill(null);
        path.setStroke(Color.web("#536575"));
        path.setStrokeWidth(1.4);
    }
}
