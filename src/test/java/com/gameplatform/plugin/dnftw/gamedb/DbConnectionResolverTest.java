package com.gameplatform.plugin.dnftw.gamedb;

import com.gameplatform.plugin.dnftw.extension.DbProfileResource;
import com.gameplatform.plugin.dnftw.extension.DbProfileSpec;
import com.gameplatform.plugin.dnftw.service.DbConnectionResolver;
import com.gameplatform.plugin.dnftw.service.DbProfileService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DbConnectionResolverTest {

    @Mock
    private DbProfileService profileService;

    @Mock
    private InstanceDbResolver instanceDbResolver;

    @InjectMocks
    private DbConnectionResolver resolver;

    @Test
    void profileIdTakesPrecedenceOverInstanceId() {
        DbConnection profile = DbConnection.forProfileDirect(
                "profile-1", "192.0.2.10", 3307, "root", "secret");
        when(profileService.toConnection(profileService.requireProfile("profile-1")))
                .thenReturn(profile);

        DbConnection resolved = resolver.resolve(7L, "profile-1");

        assertThat(resolved).isSameAs(profile);
        verifyNoInteractions(instanceDbResolver);
    }

    @Test
    void linkedProfileOverridesInstanceAutoResolution() {
        DbProfileResource profile = new DbProfileResource();
        profile.setId("profile-1");
        DbProfileSpec spec = new DbProfileSpec();
        spec.setLinkedInstanceId(7L);
        profile.setSpec(spec);
        DbConnection takeover = DbConnection.forProfileDirect(
                "profile-1", "192.0.2.10", 3307, "root", "secret");
        when(profileService.findLinkedByInstanceId(7L)).thenReturn(Optional.of(profile));
        when(profileService.toConnection(profile)).thenReturn(takeover);

        DbConnection resolved = resolver.resolve(7L, null);

        assertThat(resolved).isSameAs(takeover);
        assertThat(resolved.sourceKey()).isEqualTo("profile:profile-1");
        verifyNoInteractions(instanceDbResolver);
    }

    @Test
    void unlinkedInstanceFallsBackToAutoResolution() {
        DbConnection automatic = DbConnection.forInstance(
                7L, 9L, "127.0.0.1", 3000, "root", "secret");
        when(profileService.findLinkedByInstanceId(7L)).thenReturn(Optional.empty());
        when(instanceDbResolver.resolve(7L)).thenReturn(automatic);

        DbConnection resolved = resolver.resolve(7L, null);

        assertThat(resolved).isSameAs(automatic);
        assertThat(resolved.sourceKey()).isEqualTo("instance:7");
    }

    @Test
    void rejectsMissingSource() {
        assertThatThrownBy(() -> resolver.resolve(null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
