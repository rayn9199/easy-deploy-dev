package com.easy.deploy.ui.component.common;

import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

public final class EasyIcons {

    private EasyIcons() {
    }

    public static SVGPath diff() {
        return create("M9 4H5a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h4 M15 4h4a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-4 M12 2v20");
    }

    public static SVGPath terminal() {
        return create("M4 5l7 7-7 7 M13 19h8");
    }

    public static SVGPath layers() {
        return create("M2 7l10-5 10 5-10 5z M2 12l10 5 10-5 M2 17l10 5 10-5");
    }

    public static SVGPath search() {
        return create("M21 21l-4.34-4.34 M11 3a8 8 0 1 0 0 16 8 8 0 0 0 0-16z");
    }

    public static SVGPath refresh() {
        return create("M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8 M21 3v5h-5 M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16 M8 16H3v5");
    }

    public static SVGPath server() {
        return create("M4 2h16a2 2 0 0 1 2 2v4a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2z M4 14h16a2 2 0 0 1 2 2v4a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2v-4a2 2 0 0 1 2-2z M6 6h.01 M6 18h.01");
    }

    public static SVGPath branch() {
        return create("M15 6a9 9 0 0 0-9 9V3 M18 3a3 3 0 1 0 0 6 3 3 0 0 0 0-6z M6 15a3 3 0 1 0 0 6 3 3 0 0 0 0-6z");
    }

    public static SVGPath key() {
        return create("M14 13a6 6 0 1 0-3-3L3 18v3h4v-3h3v-2z M17 7h.01");
    }

    public static SVGPath globe() {
        return create("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z M2 12h20 M12 2C6 7 6 17 12 22C18 17 18 7 12 2z");
    }

    public static SVGPath file() {
        return create("M6 22a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h8a2.4 2.4 0 0 1 1.704.706l3.588 3.588A2.4 2.4 0 0 1 20 8v12a2 2 0 0 1-2 2z M14 2v5a1 1 0 0 0 1 1h5");
    }

    public static SVGPath upload() {
        return create("M12 3v12 M17 8l-5-5-5 5 M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4");
    }

    public static SVGPath packageBox() {
        return create("M11 21.73a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16V8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73z M12 22V12 M3.29 7L12 12l8.71-5 M7.5 4.27l9 5.15");
    }

    public static SVGPath check() {
        return create("M20 6L9 17l-5-5");
    }

    public static SVGPath warning() {
        return create("M21.73 18l-8-14a2 2 0 0 0-3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73-3 M12 9v4 M12 17h.01");
    }

    public static SVGPath error() {
        return create("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z M15 9l-6 6 M9 9l6 6");
    }

    public static SVGPath info() {
        return create("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z M12 16v-4 M12 8h.01");
    }

    public static SVGPath chevronDown() {
        return create("M6 9l6 6 6-6");
    }

    public static SVGPath close() {
        return create("M18 6L6 18 M6 6l12 12");
    }

    public static SVGPath plus() {
        return create("M5 12h14 M12 5v14");
    }

    public static SVGPath edit() {
        return create("M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z M15 5l4 4");
    }

    public static SVGPath trash() {
        return create("M10 11v6 M14 11v6 M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6 M3 6h18 M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2");
    }

    public static SVGPath copy() {
        return create("M10 8h10a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H10a2 2 0 0 1-2-2V10a2 2 0 0 1 2-2z M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2");
    }

    public static SVGPath filter() {
        return create("M10 20a1 1 0 0 0 .553.895l2 1A1 1 0 0 0 14 21v-7a2 2 0 0 1 .517-1.341L21.74 4.67A1 1 0 0 0 21 3H3a1 1 0 0 0-.742 1.67l7.225 7.989A2 2 0 0 1 10 14z");
    }

    public static SVGPath arrowRight() {
        return create("M5 12h14 M12 5l7 7-7 7");
    }

    public static SVGPath history() {
        return create("M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8 M3 3v5h5 M12 7v5l4 2");
    }

    public static SVGPath more() {
        return create("M12 11a1 1 0 1 0 0 2 1 1 0 0 0 0-2z M19 11a1 1 0 1 0 0 2 1 1 0 0 0 0-2z M5 11a1 1 0 1 0 0 2 1 1 0 0 0 0-2z");
    }

    public static SVGPath sliders() {
        return create("M10 5H3 M12 19H3 M14 3v4 M16 17v4 M21 12h-9 M21 19h-5 M21 5h-7 M8 10v4 M8 12H3");
    }

    public static SVGPath minimize() {
        return create("M5 12h14");
    }

    public static SVGPath maximize() {
        return create("M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z");
    }

    public static SVGPath dot(Color color) {
        SVGPath path = new SVGPath();
        path.setContent("M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16z");
        path.setFill(color);
        path.setScaleX(2.0 / 3.0);
        path.setScaleY(2.0 / 3.0);
        return path;
    }

    private static SVGPath create(String content) {
        SVGPath path = new SVGPath();
        path.setContent(content);
        path.setFill(null);
        path.setStroke(Color.web("#536575"));
        path.setStrokeWidth(2.1);
        path.setStrokeLineCap(StrokeLineCap.ROUND);
        path.setStrokeLineJoin(StrokeLineJoin.ROUND);
        path.setScaleX(2.0 / 3.0);
        path.setScaleY(2.0 / 3.0);
        return path;
    }
}
