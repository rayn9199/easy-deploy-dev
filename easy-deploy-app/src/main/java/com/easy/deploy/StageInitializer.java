package com.easy.deploy;

import javafx.stage.Stage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;
import com.easy.deploy.ui.main.MainFrame;
import com.easy.deploy.update.UpdateManager;

/**
 * JavaFX Stage 初始化器
 * 监听 StageReadyEvent 事件，初始化主界面
 */
@Component
public class StageInitializer implements ApplicationListener<JavaFxApplication.StageReadyEvent> {

    @Autowired
    private UpdateManager updateManager;

    @Override
    public void onApplicationEvent(JavaFxApplication.StageReadyEvent event) {
        // 检查更新
        boolean needUpdate = updateManager.checkUpdate();
        if (needUpdate) {
            updateManager.update();
        }

        // 启动主界面
        Stage stage = event.getStage();
        MainFrame mainFrame = new MainFrame();
        mainFrame.start(stage);
    }
}
