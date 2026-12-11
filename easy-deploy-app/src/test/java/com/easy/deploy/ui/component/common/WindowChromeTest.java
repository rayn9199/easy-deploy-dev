package com.easy.deploy.ui.component.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WindowChromeTest {
    @Test
    void detectsAllResizeZones() {
        assertEquals(WindowChrome.ResizeMode.TOP_LEFT, WindowChrome.detectMode(2, 2, 1000, 700));
        assertEquals(WindowChrome.ResizeMode.TOP, WindowChrome.detectMode(500, 2, 1000, 700));
        assertEquals(WindowChrome.ResizeMode.TOP_RIGHT, WindowChrome.detectMode(998, 2, 1000, 700));
        assertEquals(WindowChrome.ResizeMode.LEFT, WindowChrome.detectMode(2, 350, 1000, 700));
        assertEquals(WindowChrome.ResizeMode.RIGHT, WindowChrome.detectMode(998, 350, 1000, 700));
        assertEquals(WindowChrome.ResizeMode.BOTTOM_LEFT, WindowChrome.detectMode(2, 698, 1000, 700));
        assertEquals(WindowChrome.ResizeMode.BOTTOM, WindowChrome.detectMode(500, 698, 1000, 700));
        assertEquals(WindowChrome.ResizeMode.BOTTOM_RIGHT, WindowChrome.detectMode(998, 698, 1000, 700));
        assertEquals(WindowChrome.ResizeMode.NONE, WindowChrome.detectMode(500, 350, 1000, 700));
    }

    @Test
    void resizesFromRightAndBottom() {
        WindowChrome.WindowBounds result = WindowChrome.resize(
                new WindowChrome.WindowBounds(100, 80, 1200, 800),
                WindowChrome.ResizeMode.BOTTOM_RIGHT, 150, 90, 1000, 650);
        assertEquals(new WindowChrome.WindowBounds(100, 80, 1350, 890), result);
    }

    @Test
    void leftAndTopResizingKeepsOppositeEdgesFixed() {
        WindowChrome.WindowBounds result = WindowChrome.resize(
                new WindowChrome.WindowBounds(100, 80, 1200, 800),
                WindowChrome.ResizeMode.TOP_LEFT, 100, 50, 1000, 650);
        assertEquals(new WindowChrome.WindowBounds(200, 130, 1100, 750), result);
    }

    @Test
    void resizingNeverShrinksBelowMinimumSize() {
        WindowChrome.WindowBounds result = WindowChrome.resize(
                new WindowChrome.WindowBounds(100, 80, 1200, 800),
                WindowChrome.ResizeMode.TOP_LEFT, 500, 400, 1000, 650);
        assertEquals(new WindowChrome.WindowBounds(300, 230, 1000, 650), result);
    }
}
