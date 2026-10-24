package com.gameplatform.plugin.dnftw.serverversion;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ServerVersionPathMappingTest {

    @Test
    void mapsDefaultPvfForInstanceRoot() {
        ServerVersionPackage pkg = new ServerVersionPackage(
                "x.zip",
                new ServerVersionManifest(1, "x", "1", List.of()),
                List.of(new ServerVersionPackage.File(
                        ServerVersionCategory.PVF, "pvf/Script.pvf", "Script.pvf",
                        "hash", tempFile(), 0644)));

        ServerVersionPackage mapped = ServerVersionPathMapper.map(pkg, ServerVersionPaths.defaults());

        assertThat(mapped.files()).singleElement()
                .extracting(ServerVersionPackage.File::targetPath)
                .isEqualTo("Script.pvf");
    }

    @Test
    void dp2FilesMapUnderConfiguredDpDirectory() {
        ServerVersionPackage pkg = new ServerVersionPackage(
                "x.zip",
                new ServerVersionManifest(1, "x", "1", List.of()),
                List.of(new ServerVersionPackage.File(
                        ServerVersionCategory.DP2, "dp2/libdp2.so", "dp/libdp2.so",
                        "hash", tempFile(), 0755)));
        ServerVersionPaths paths = new ServerVersionPaths(
                "Script.pvf", "df_game_r", "custom-dp/", "run/start_game.sh",
                "privatekey.pem", "publickey.pem", null);

        ServerVersionPackage mapped = ServerVersionPathMapper.map(pkg, paths);

        assertThat(mapped.files()).singleElement()
                .extracting(ServerVersionPackage.File::targetPath)
                .isEqualTo("custom-dp/libdp2.so");
    }

    private static Path tempFile() {
        try {
            Path file = Files.createTempFile("server-version-test-", ".bin");
            Files.writeString(file, "x");
            file.toFile().deleteOnExit();
            return file;
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
