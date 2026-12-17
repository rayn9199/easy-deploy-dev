package com.easy.deploy.ui.deploy;

import com.easy.deploy.core.deploy.bean.EasyDeployFile;
import com.easy.deploy.core.deploy.bean.EasyHostDeployProgress;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DeploymentUiModelTest {

    private static HostServerConfig host(int id, String displayName) {
        HostServerConfig host = new HostServerConfig();
        host.setId(id);
        host.setEnv("dev");
        host.setIp("10.0.0." + id);
        host.setPort("22");
        host.setUsername("deploy");
        host.setDisplayName(displayName);
        host.setBaseDir("/opt/app");
        host.setBackupDir("/opt/app/backup");
        return host;
    }

    private static DeploymentPlan planOf(HostServerConfig... hosts) {
        EasyDeployFile file = new EasyDeployFile();
        file.setLocalBinaryFileAbsPath("/tmp/a.class");
        file.setRemoteFilePath("app/a.class");
        List<DeploymentPlan.PlannedHost> targets = java.util.Arrays.stream(hosts)
                .map(host -> new DeploymentPlan.PlannedHost(DeploymentPlan.stableHostId(host), host, true, false))
                .toList();
        return new DeploymentPlan("repo-a", "/home/work/repo-a", null, List.of(file), targets, "dev", 1);
    }

    @Test
    void stableIdPrefersDatabaseId() {
        HostServerConfig withId = host(42, "api-01");
        assertEquals("id:42", DeploymentPlan.stableHostId(withId));
        HostServerConfig withoutId = host(0, "api-02");
        assertEquals("dev/10.0.0.0:22/deploy", DeploymentPlan.stableHostId(withoutId));
    }

    @Test
    void retryPlanOnlyContainsFailedHosts() {
        DeploymentPlan plan = planOf(host(1, "a"), host(2, "b"), host(3, "c"));
        DeploymentUiModel model = new DeploymentUiModel(plan);

        model.onProgress(progress(host(1, "a"), EasyHostDeployProgress.Step.SUCCESS));
        model.onProgress(progress(host(2, "b"), EasyHostDeployProgress.Step.FAILED));
        model.onProgress(progress(host(3, "c"), EasyHostDeployProgress.Step.SUCCESS));

        assertEquals(DeploymentUiModel.UiState.PARTIAL_FAILURE, model.aggregate());
        assertTrue(model.isFinished());
        assertEquals(2, model.successCount());
        assertEquals(1, model.failedCount());

        DeploymentPlan retry = model.retryPlan(2);
        assertNotNull(retry);
        assertEquals(1, retry.getTargets().size());
        assertEquals("id:2", retry.getTargets().get(0).stableId());
        assertNotEquals(plan.getPlanId(), retry.getPlanId());
        assertEquals(plan.getFiles(), retry.getFiles());
    }

    @Test
    void aggregatesAllSuccessAndAllFailure() {
        DeploymentPlan plan = planOf(host(1, "a"), host(2, "b"));
        DeploymentUiModel model = new DeploymentUiModel(plan);
        model.onProgress(progress(host(1, "a"), EasyHostDeployProgress.Step.SUCCESS));
        model.onProgress(progress(host(2, "b"), EasyHostDeployProgress.Step.WARNING));
        assertEquals(DeploymentUiModel.UiState.SUCCESS, model.aggregate());

        DeploymentUiModel failedModel = new DeploymentUiModel(planOf(host(1, "a"), host(2, "b")));
        failedModel.onProgress(progress(host(1, "a"), EasyHostDeployProgress.Step.FAILED));
        failedModel.onProgress(progress(host(2, "b"), EasyHostDeployProgress.Step.FAILED));
        assertEquals(DeploymentUiModel.UiState.FAILURE, failedModel.aggregate());
    }

    @Test
    void stepProgressMapsToHostStates() {
        DeploymentPlan plan = planOf(host(1, "a"));
        DeploymentUiModel model = new DeploymentUiModel(plan);
        assertEquals(DeploymentUiModel.HostState.QUEUED, model.getHostDeployments().get(0).getState());

        model.onProgress(progress(host(1, "a"), EasyHostDeployProgress.Step.PRE_HOOK));
        assertEquals(DeploymentUiModel.HostState.PRE_HOOK, model.getHostDeployments().get(0).getState());
        model.onProgress(progress(host(1, "a"), EasyHostDeployProgress.Step.UPLOADING));
        assertEquals(DeploymentUiModel.HostState.UPLOADING, model.getHostDeployments().get(0).getState());
        assertFalse(model.isFinished());
    }

    @Test
    void noRetryWhenNothingFailed() {
        DeploymentPlan plan = planOf(host(1, "a"));
        DeploymentUiModel model = new DeploymentUiModel(plan);
        model.onProgress(progress(host(1, "a"), EasyHostDeployProgress.Step.SUCCESS));
        assertNull(model.retryPlan(2));
    }

    @Test
    void snapshotIsDefensiveCopy() {
        HostServerConfig original = host(7, "api");
        original.setPassword("encrypted");
        original.setAllowLegacyRsaHostKey(true);
        original.setJumpAllowLegacyRsaHostKey(true);
        HostServerConfig copy = DeploymentPlan.snapshot(original);
        assertEquals(original.getIp(), copy.getIp());
        assertEquals("encrypted", copy.getPassword());
        assertTrue(copy.isAllowLegacyRsaHostKey());
        assertTrue(copy.isJumpAllowLegacyRsaHostKey());
        original.setIp("1.1.1.1");
        assertNotEquals(original.getIp(), copy.getIp());
    }

    private static EasyHostDeployProgress progress(HostServerConfig host, EasyHostDeployProgress.Step step) {
        return new EasyHostDeployProgress(host, step, null);
    }
}
