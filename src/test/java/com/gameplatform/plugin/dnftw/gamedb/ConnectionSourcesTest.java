package com.gameplatform.plugin.dnftw.gamedb;

import com.gameplatform.plugin.dnftw.service.DbConnectionResolver;
import com.gameplatform.plugin.dnftw.service.DbProfileService;
import com.gameplatform.plugin.service.InstanceQueryService;
import com.gameplatform.vo.InstanceVO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConnectionSourcesTest {

    @Mock
    private DbConnectionResolver connectionResolver;

    @Mock
    private GameDbManager gameDbManager;

    @Mock
    private InstanceQueryService instanceQueryService;

    @Mock
    private DbProfileService profileService;

    @InjectMocks
    private ConnectionSources connectionSources;

    @Test
    void opensInstanceSessionWithResolvedIdentityAndDisplayName() {
        DbConnection connection = DbConnection.forInstance(
                7L, 9L, "127.0.0.1", 3000, "root", "secret");
        InstanceVO instance = new InstanceVO();
        instance.setInstanceName("DNF A");
        when(connectionResolver.resolve(7L, null)).thenReturn(connection);
        when(instanceQueryService.getInstanceById(7L)).thenReturn(instance);

        GameDatabases db = connectionSources.open(7L, null);

        assertThat(db.sourceKey()).isEqualTo("instance:7");
        assertThat(db.isProfile()).isFalse();
        assertThat(db.displayName()).isEqualTo("DNF A");
    }

    @Test
    void opensProfileSessionWithProfileIdentityAndDisplayName() {
        DbConnection connection = DbConnection.forProfileDirect(
                "profile-1", "192.0.2.10", 3307, "root", "secret");
        DbProfileService.ProfileVO profile = new DbProfileService.ProfileVO();
        profile.setName("Remote DB");
        when(connectionResolver.resolve(null, "profile-1")).thenReturn(connection);
        when(profileService.get("profile-1")).thenReturn(profile);

        GameDatabases db = connectionSources.open(null, "profile-1");

        assertThat(db.sourceKey()).isEqualTo("profile:profile-1");
        assertThat(db.isProfile()).isTrue();
        assertThat(db.displayName()).isEqualTo("Remote DB");
    }
}
