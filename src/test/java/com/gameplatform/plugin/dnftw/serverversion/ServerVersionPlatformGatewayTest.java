package com.gameplatform.plugin.dnftw.serverversion;

import com.gameplatform.plugin.service.InstanceFileService;
import com.gameplatform.plugin.service.InstanceQueryService;
import com.gameplatform.vo.InstanceVO;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.inOrder;

class ServerVersionPlatformGatewayTest {

    @Test
    void missingParentDirectoryIsCreatedBeforeContainerStops() {
        InstanceQueryService instanceQueryService = mock(InstanceQueryService.class);
        InstanceFileService instanceFileService = mock(InstanceFileService.class);
        ServerVersionConfigService configService = mock(ServerVersionConfigService.class);
        ServerVersionPlatformGateway gateway = new ServerVersionPlatformGateway(
                instanceQueryService, instanceFileService, configService);
        ServerVersionPackage.File file = new ServerVersionPackage.File(
                ServerVersionCategory.DP2, "dp/new/marker.so", "dp/new/marker.so",
                "hash", Path.of("unused"), 0755);
        when(instanceFileService.exists(7L, "dp/new")).thenReturn(false);

        gateway.ensureDirectories(7L, List.of(file));

        var order = inOrder(instanceFileService);
        order.verify(instanceFileService).exists(7L, "dp/new");
        order.verify(instanceFileService).createDirectory(7L, "dp/new");
    }

    @Test
    void successfulStopUsesPersistedStateWhenAdapterObservationIsUnavailable() {
        InstanceQueryService instanceQueryService = mock(InstanceQueryService.class);
        InstanceFileService instanceFileService = mock(InstanceFileService.class);
        ServerVersionConfigService configService = mock(ServerVersionConfigService.class);
        ServerVersionPlatformGateway gateway = new ServerVersionPlatformGateway(
                instanceQueryService, instanceFileService, configService);

        InstanceVO running = instance(1);
        InstanceVO stopped = instance(0);
        when(instanceQueryService.getInstanceById(7L)).thenReturn(running, stopped);
        when(instanceQueryService.stopInstance(7L)).thenReturn(true);

        assertThatCode(() -> gateway.ensureStopped(7L)).doesNotThrowAnyException();

        verify(instanceQueryService, never()).getInstanceStatus(7L);
    }

    @Test
    void startupScriptFixUsesExplicitPackageScriptInsteadOfStaleInstanceCopy() throws Exception {
        InstanceQueryService instanceQueryService = mock(InstanceQueryService.class);
        InstanceFileService instanceFileService = mock(InstanceFileService.class);
        ServerVersionConfigService configService = mock(ServerVersionConfigService.class);
        ServerVersionPlatformGateway gateway = new ServerVersionPlatformGateway(
                instanceQueryService, instanceFileService, configService);
        when(configService.get(7L)).thenReturn(new ServerVersionConfigSpec());

        Path script = Files.createTempFile("explicit-script-", ".sh");
        Files.writeString(script,
                "exec env LD_PRELOAD=\"/dp2/old.so\" ./df_game_r\n");
        script.toFile().deleteOnExit();
        ServerVersionPackage.File startupScript = new ServerVersionPackage.File(
                ServerVersionCategory.STARTUP_SCRIPT, "scripts/start_game.sh",
                "run/start_game.sh", "hash", script, 0755);

        ServerVersionInstanceGateway.StartupScriptFix fix =
                gateway.prepareStartupScript(7L, List.of(startupScript));

        assertThat(fix.repairedContent()).contains("LD_PRELOAD");
        verify(instanceFileService, never()).readTextFile(7L, "run/start_game.sh");
    }

    private static InstanceVO instance(int runStatus) {
        InstanceVO instance = new InstanceVO();
        instance.setRunStatus(runStatus);
        return instance;
    }
}
