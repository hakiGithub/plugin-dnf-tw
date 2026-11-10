package com.gameplatform.plugin.dnftw.gamedb;

import com.gameplatform.plugin.service.InstanceQueryService;
import com.gameplatform.vo.InstanceVO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * 实例数据库端点解析：**密码缺失即失败**。
 *
 * <p>历史上这里把生产凭据字面量 `88888888` 当作兜底默认密码。配置缺键时会静默连到
 * `127.0.0.1:3000` 的 `root/88888888`——连错库比连不上更难排查，且等于把凭据写进源码。
 * 本测试锁住「绝不内置密码」这条不变量。
 */
@ExtendWith(MockitoExtension.class)
class InstanceDbResolverTest {

    @Mock
    private InstanceQueryService instanceQueryService;

    @InjectMocks
    private InstanceDbResolver resolver;

    private InstanceVO dnfInstance(Map<String, Object> configInfo) {
        InstanceVO vo = new InstanceVO();
        vo.setId(42L);
        vo.setHostId(7L);
        vo.setGameCode("dnf_tw");
        vo.setConfigInfo(configInfo);
        return vo;
    }

    @Test
    void databaseSection_usedDirectly() {
        Map<String, Object> database = new HashMap<>();
        database.put("host", "10.0.0.5");
        database.put("port", 3306);
        database.put("user", "gameuser");
        database.put("password", "s3cret-from-db-section");
        Map<String, Object> configInfo = new HashMap<>();
        configInfo.put("database", database);
        when(instanceQueryService.getInstanceById(42L)).thenReturn(dnfInstance(configInfo));

        DbConnection conn = resolver.resolve(42L);

        assertThat(conn.host()).isEqualTo("10.0.0.5");
        assertThat(conn.port()).isEqualTo(3306);
        assertThat(conn.user()).isEqualTo("gameuser");
        assertThat(conn.password()).isEqualTo("s3cret-from-db-section");
    }

    @Test
    void bareComposeVariable_isStillAccepted() {
        Map<String, Object> configInfo = new HashMap<>();
        configInfo.put("MYSQL_PORT", 3010);
        configInfo.put("DNF_DB_ROOT_PASSWORD", "explicit-password");
        when(instanceQueryService.getInstanceById(42L)).thenReturn(dnfInstance(configInfo));

        DbConnection conn = resolver.resolve(42L);

        assertThat(conn.port()).isEqualTo(3010);
        assertThat(conn.password()).isEqualTo("explicit-password");
        // 拓扑常量：镜像内 MySQL 固定监听 3000，用户覆盖了宿主端口
        assertThat(conn.host()).isEqualTo("127.0.0.1");
    }

    @Test
    void missingPassword_failsInsteadOfUsingBuiltinDefault() {
        Map<String, Object> configInfo = new HashMap<>();
        configInfo.put("MYSQL_PORT", 3000);
        when(instanceQueryService.getInstanceById(42L)).thenReturn(dnfInstance(configInfo));

        assertThatThrownBy(() -> resolver.resolve(42L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("缺少数据库密码")
                .hasMessageContaining("DNF_DB_ROOT_PASSWORD")
                .hasMessageContaining("42");
    }

    @Test
    void blankPassword_alsoFails() {
        Map<String, Object> configInfo = new HashMap<>();
        configInfo.put("DNF_DB_ROOT_PASSWORD", "   ");
        when(instanceQueryService.getInstanceById(42L)).thenReturn(dnfInstance(configInfo));

        assertThatThrownBy(() -> resolver.resolve(42L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("缺少数据库密码");
    }

    @Test
    void nullConfigInfo_failsRatherThanConnectingToDefaults() {
        when(instanceQueryService.getInstanceById(42L)).thenReturn(dnfInstance(null));

        assertThatThrownBy(() -> resolver.resolve(42L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("缺少数据库密码");
    }

    @Test
    void nonDnfInstance_isRejected() {
        InstanceVO other = dnfInstance(new HashMap<>());
        other.setGameCode("l4d2");
        when(instanceQueryService.getInstanceById(42L)).thenReturn(other);

        assertThatThrownBy(() -> resolver.resolve(42L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("非 dnf_tw 实例");
    }
}
