package com.easy.deploy;

import javafx.stage.Stage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;
import com.easy.deploy.ui.component.common.HostKeyTrustDialog;
import com.easy.deploy.ui.main.MainFrame;
import com.easy.deploy.ui.mcp.DesktopMcpService;
import com.easy.deploy.ui.mcp.McpDialog;
import com.easy.deploy.update.UpdateManager;

/**
 * JavaFX Stage 初始化器
 * 监听 StageReadyEvent 事件，初始化主界面
 */
@Component
public class StageInitializer implements ApplicationListener<JavaFxApplication.StageReadyEvent> {

    @Autowired
    private UpdateManager updateManager;

    @Autowired
    private DesktopMcpService mcp;

    @Override
    public void onApplicationEvent(JavaFxApplication.StageReadyEvent event) {
        // 检查更新
        boolean needUpdate = updateManager.checkUpdate();
        if (needUpdate) {
            updateManager.update();
        }

        // 未知主机密钥（TOFU）由桌面弹窗确认
        HostKeyTrustDialog.register();

        // 启动主界面
        Stage stage = event.getStage();
        MainFrame mainFrame = new MainFrame();
        mainFrame.start(stage);
        mcp.setApprover(request -> McpDialog.approve(stage, request));
        mcp.autoStart();
    }
}
