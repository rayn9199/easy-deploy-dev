package com.easy.deploy.ui.component.common;

import javafx.application.Platform;

import java.awt.GraphicsEnvironment;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

public final class FxTestSupport {
    private FxTestSupport() {}

    public static void run(Runnable assertions) throws Exception {
        assumeTrue(System.getenv("DISPLAY") != null || !GraphicsEnvironment.isHeadless(), "JavaFX needs a display or Xvfb");
        FutureTask<Void> check = new FutureTask<>(assertions, null);
        try {
            Platform.runLater(check);
        } catch (IllegalStateException toolkitNotStarted) {
            Platform.startup(check);
        }
        check.get(15, TimeUnit.SECONDS);
    }
}
