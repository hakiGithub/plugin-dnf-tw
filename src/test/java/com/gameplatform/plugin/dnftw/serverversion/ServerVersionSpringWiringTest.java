package com.gameplatform.plugin.dnftw.serverversion;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class ServerVersionSpringWiringTest {

    @Test
    void versionModuleBeansWireTogether() {
        try (var context = new AnnotationConfigApplicationContext(TestConfig.class)) {
            assertThat(context.getBean(ServerVersionService.class)).isNotNull();
            assertThat(context.getBean(ServerVersionCoordinator.class)).isNotNull();
            assertThat(context.getBean(ServerVersionExecutionPlanner.class)).isNotNull();
            assertThat(context.getBean(ServerVersionHistoryService.class)).isNotNull();
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class TestConfig {
        @Bean
        ServerVersionConfigService configService() {
            return org.mockito.Mockito.mock(ServerVersionConfigService.class);
        }

        @Bean
        ServerVersionHistoryService historyService() {
            return org.mockito.Mockito.mock(ServerVersionHistoryService.class);
        }

        @Bean
        ServerVersionInstanceGateway gateway() {
            return org.mockito.Mockito.mock(ServerVersionInstanceGateway.class);
        }

        @Bean
        ServerVersionExecutionPlanner planner() {
            return new ServerVersionExecutionPlanner();
        }

        @Bean
        ServerVersionCoordinator coordinator(ServerVersionInstanceGateway gateway,
                                             ServerVersionExecutionPlanner planner) {
            return new ServerVersionCoordinator(gateway, planner);
        }

        @Bean
        ServerVersionService service(ServerVersionConfigService configService,
                                     ServerVersionExecutionPlanner planner,
                                     ServerVersionCoordinator coordinator,
                                     ServerVersionHistoryService historyService) {
            return new ServerVersionService(configService, planner, coordinator, historyService);
        }
    }
}
