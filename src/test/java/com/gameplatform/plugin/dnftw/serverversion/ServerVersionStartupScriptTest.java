package com.gameplatform.plugin.dnftw.serverversion;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ServerVersionStartupScriptTest {

    @Test
    void replacesWrongLoaderAndPreservesExpectedPreloadOrder() {
        String current = """
                #!/bin/bash
                exec env LD_PRELOAD="/usr/lib/libjemalloc32.so.2:/usr/lib/libglibc_compat.so:/dp2/libhook.so:/home/neople/game/frida.so" ./df_game_r
                """;

        String repaired = ServerVersionStartupScript.repair(current);

        assertThat(repaired).contains(
                "/usr/lib/libjemalloc32.so.2:/usr/lib/libglibc_compat.so:/dp2/libdp2pre.so:/home/neople/game/frida.so");
        assertThat(repaired).doesNotContain("/dp2/libhook.so");
    }

    @Test
    void leavesAlreadyCorrectScriptUntouched() {
        String current = """
                exec env LD_PRELOAD="/usr/lib/libjemalloc32.so.2:/usr/lib/libglibc_compat.so:/dp2/libdp2pre.so:/home/neople/game/frida.so" ./df_game_r
                """;

        assertThat(ServerVersionStartupScript.repair(current)).isEqualTo(current);
    }

    @Test
    void rejectsScriptWithoutPreloadLine() {
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> ServerVersionStartupScript.repair("#!/bin/bash\nexec ./df_game_r\n"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("LD_PRELOAD");
    }
}
