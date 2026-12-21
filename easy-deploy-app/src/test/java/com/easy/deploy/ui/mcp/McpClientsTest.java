package com.easy.deploy.ui.mcp;

import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.easy.deploy.mcp.service.EasyMcpHostService;
import com.easy.deploy.ui.component.common.FxTestSupport;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.TextArea;
import javafx.scene.control.TableView;
import javafx.stage.WindowEvent;
import javafx.scene.control.TextField;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class McpClientsTest {
    private Stage owner;
    private Stage dialog;
    private McpClients clients;

    @Test void issueKeepsOneResponsiveWindowAndAllowsAnotherAuthorization(@TempDir Path home) throws Exception {
        var hosts = new EasyMcpHostService(null) {
            @Override public List<HostServerConfig> findAll() {
                var host = new HostServerConfig();
                host.setId(1);
                host.setDisplayName("demo");
                return List.of(host);
            }
        };
        var service = new DesktopMcpService(hosts, null, null, null, null, home);
        var displayed = new CountDownLatch(1);
        FxTestSupport.run(() -> {
            Platform.setImplicitExit(false);
            owner = new Stage();
            clients = new McpClients(owner, service);
            owner.setScene(new Scene(new StackPane(clients.content()), 900, 600));
            owner.show();
        });
        try {
            FxTestSupport.run(() -> {
                clients.authorize(List.of());
                dialog = child();
                var root = dialog.getScene().getRoot();
                ((TextField) root.lookup(".text-field")).setText("example");
                root.lookupAll(".check-box").stream().map(CheckBox.class::cast)
                        .filter(box -> box.getText().startsWith("#1 ")).findFirst().orElseThrow().fire();
                dialog.titleProperty().addListener((o, before, title) -> {
                    if (McpDialog.text("credentials").equals(title)) displayed.countDown();
                });
                Button issue = (Button) root.lookup(".button.primary");
                issue.fire();
                assertTrue(issue.isDisabled());
                issue.fire();
            });
            assertTrue(displayed.await(10, TimeUnit.SECONDS));
            FxTestSupport.run(() -> {
                assertSame(dialog, child());
                var json = (TextArea) dialog.getScene().lookup(".text-area");
                assertTrue(json.getText().contains("Bearer "));
                assertFalse(json.isEditable());
                ((Button) dialog.getScene().lookup(".button.primary")).fire();
                assertFalse(dialog.isShowing());
                assertTrue(json.getText().isEmpty());
                clients.authorize(List.of());
                assertEquals(McpDialog.text("authorize"), child().getTitle());
                child().close();
            });
            assertEquals(1, service.store().clients().size());
            var initial = service.store().clients().getFirst();
            String token = service.store().reveal(initial).orElseThrow().token();
            var saved = new CountDownLatch(1);
            FxTestSupport.run(() -> {
                clients.authorize(List.of(), initial);
                dialog = child();
                button(dialog, "selectAll").fire();
                assertTrue(toolBoxes(dialog).stream().allMatch(CheckBox::isSelected));
                button(dialog, "selectNone").fire();
                assertTrue(toolBoxes(dialog).stream().noneMatch(CheckBox::isSelected));
                dialog.addEventHandler(WindowEvent.WINDOW_HIDDEN, e -> saved.countDown());
                button(dialog, "saveGrant").fire();
            });
            assertTrue(saved.await(10, TimeUnit.SECONDS));
            assertTrue(service.store().authenticate(token).permissions().isEmpty());
            var shown = new CountDownLatch(1);
            FxTestSupport.run(() -> {
                var table = (TableView<?>) owner.getScene().lookup(".table-view");
                table.getSelectionModel().selectFirst();
                button(owner, "viewToken").fire();
                dialog = child();
                dialog.getScene().addPostLayoutPulseListener(() -> {
                    if (dialog.getScene().lookup(".text-area") != null) shown.countDown();
                });
            });
            assertTrue(shown.await(10, TimeUnit.SECONDS));
            FxTestSupport.run(() -> {
                var json = (TextArea) dialog.getScene().lookup(".text-area");
                assertTrue(json.getText().contains(token));
                dialog.close();
                assertTrue(json.getText().isEmpty());
            });
        } finally {
            FxTestSupport.run(owner::close);
            service.shutdown();
        }
    }

    private static Button button(Stage stage, String key) {
        return stage.getScene().getRoot().lookupAll(".button").stream().filter(Button.class::isInstance)
                .map(Button.class::cast).filter(b -> McpDialog.text(key).equals(b.getText())).findFirst().orElseThrow();
    }

    private static List<CheckBox> toolBoxes(Stage stage) {
        var list = stage.getScene().getRoot().lookupAll(".check-box").stream().map(CheckBox.class::cast)
                .filter(box -> box.getText().contains("_")).toList();
        assertFalse(list.isEmpty());
        return list;
    }

    private Stage child() {
        var children = Window.getWindows().stream().filter(Stage.class::isInstance).map(Stage.class::cast)
                .filter(stage -> stage.getOwner() == owner).toList();
        assertEquals(1, children.size());
        return children.getFirst();
    }
}
