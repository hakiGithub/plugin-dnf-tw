package com.gameplatform.plugin.dnftw.serverversion;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServerVersionPackageReaderTest {

    @Test
    void acceptsPvfOnlyPackageWithManifest() throws Exception {
        byte[] pvf = "pvf-content".getBytes(StandardCharsets.UTF_8);
        byte[] zip = zipWithManifest("""
                        {
                          "schemaVersion": 1,
                          "name": "PVF-only",
                          "version": "2026.10.25",
                          "files": [
                            {
                              "category": "pvf",
                              "path": "pvf/Script.pvf",
                              "sha256": "%s"
                            }
                          ]
                        }
                        """.formatted(Sha256.hex(pvf)), "pvf/Script.pvf", pvf);

        try (ServerVersionPackage pkg = new ServerVersionPackageReader(
                ServerVersionPackageReader.Limits.defaults()).read(zip, "PVF-only.zip")) {
            assertThat(pkg.manifest().name()).isEqualTo("PVF-only");
            assertThat(pkg.files()).hasSize(1);
            assertThat(pkg.files().get(0).category()).isEqualTo(ServerVersionCategory.PVF);
            assertThat(pkg.files().get(0).targetPath()).isEqualTo("Script.pvf");
            assertThat(pkg.files().get(0).content()).exists();
        }
    }

    @Test
    void acceptsGameBinaryWithoutPvf() throws Exception {
        byte[] binary = "binary".getBytes(StandardCharsets.UTF_8);
        try (ServerVersionPackage pkg = read(zip("game/df_game_r", binary))) {
            assertThat(pkg.files()).singleElement().satisfies(file -> {
                assertThat(file.category()).isEqualTo(ServerVersionCategory.GAME_BINARY);
                assertThat(file.targetPath()).isEqualTo("df_game_r");
                assertThat(file.mode()).isEqualTo(0755);
            });
        }
    }

    @Test
    void mapsDp2TreeIntoDpDirectory() throws Exception {
        byte[] loader = "loader".getBytes(StandardCharsets.UTF_8);
        byte[] lua = "lua".getBytes(StandardCharsets.UTF_8);
        try (ServerVersionPackage pkg = read(zip(
                "dp2/libdp2pre.so", loader,
                "dp2/df_game_r.lua", lua))) {
            assertThat(pkg.files())
                    .extracting(ServerVersionPackage.File::targetPath)
                    .containsExactly("dp/df_game_r.lua", "dp/libdp2pre.so");
            assertThat(pkg.files())
                    .allSatisfy(file -> assertThat(file.mode()).isEqualTo(0755));
        }
    }

    @Test
    void rejectsArchiveWithoutManifest() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("pvf/Script.pvf"));
            zip.write("pvf".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        assertThatThrownBy(() -> new ServerVersionPackageReader(
                ServerVersionPackageReader.Limits.defaults())
                .read(out.toByteArray(), "bad.zip"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("manifest.json");
    }

    @Test
    void rejectsUnknownCategory() throws Exception {
        byte[] content = "x".getBytes(StandardCharsets.UTF_8);
        byte[] archive = zipWithManifest(
                manifest("custom", "custom/anything.bin", Sha256.hex(content)),
                "custom/anything.bin", content);
        assertThatThrownBy(() -> new ServerVersionPackageReader(
                ServerVersionPackageReader.Limits.defaults()).read(archive, "bad.zip"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("未知文件类别");
    }

    @Test
    void rejectsHashMismatch() throws Exception {
        byte[] content = "x".getBytes(StandardCharsets.UTF_8);
        byte[] archive = zipWithManifest(
                manifest("pvf", "pvf/Script.pvf", "0".repeat(64)),
                "pvf/Script.pvf", content);

        assertThatThrownBy(() -> new ServerVersionPackageReader(
                ServerVersionPackageReader.Limits.defaults()).read(archive, "bad.zip"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("SHA-256");
    }

    @Test
    void rejectsPathTraversal() throws Exception {
        byte[] content = "x".getBytes(StandardCharsets.UTF_8);
        byte[] archive = zipWithManifest(
                manifest("pvf", "pvf/../outside", Sha256.hex(content)),
                "pvf/Script.pvf", content);

        assertThatThrownBy(() -> new ServerVersionPackageReader(
                ServerVersionPackageReader.Limits.defaults()).read(archive, "bad.zip"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("路径");
    }

    @Test
    void rejectsUndeclaredArchiveEntry() throws Exception {
        byte[] content = "x".getBytes(StandardCharsets.UTF_8);
        byte[] archive = zipWithManifest(
                manifest("pvf", "pvf/Script.pvf", Sha256.hex(content)),
                "pvf/Script.pvf", content,
                "pvf/extra.pvf", content);

        assertThatThrownBy(() -> new ServerVersionPackageReader(
                ServerVersionPackageReader.Limits.defaults()).read(archive, "bad.zip"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("未声明文件");
    }

    @Test
    void closesTemporaryContentDirectory() throws Exception {
        byte[] content = "x".getBytes(StandardCharsets.UTF_8);
        ServerVersionPackage pkg = read(zip("pvf/Script.pvf", content));
        var file = pkg.files().get(0).content();
        var directory = file.getParent().getParent();

        pkg.close();

        assertThat(Files.exists(file)).isFalse();
        assertThat(Files.exists(directory)).isFalse();
    }

    private static ServerVersionPackage read(byte[] zip) throws Exception {
        return new ServerVersionPackageReader(
                ServerVersionPackageReader.Limits.defaults()).read(zip, "package.zip");
    }

    private static String manifest(String category, String path, String hash) {
        return """
                {
                  "schemaVersion": 1,
                  "name": "test",
                  "files": [
                    {"category": "%s", "path": "%s", "sha256": "%s"}
                  ]
                }
                """.formatted(category, path, hash);
    }

    private static byte[] zip(Object... entries) throws Exception {
        java.util.List<Object> archiveEntries = new java.util.ArrayList<>();
        StringBuilder files = new StringBuilder();
        for (int i = 0; i < entries.length; i += 2) {
            String path = (String) entries[i];
            byte[] content = (byte[]) entries[i + 1];
            if (files.length() > 0) {
                files.append(',');
            }
            String category = path.substring(0, path.indexOf('/'));
            files.append("{\"category\":\"%s\",\"path\":\"%s\",\"sha256\":\"%s\"}"
                    .formatted(category, path, Sha256.hex(content)));
            archiveEntries.add(path);
            archiveEntries.add(content);
        }
        String manifest = """
                {
                  "schemaVersion": 1,
                  "name": "test",
                  "files": [%s]
                }
                """.formatted(files);
        return zipWithManifest(manifest, archiveEntries.toArray());
    }

    private static byte[] zipWithManifest(String manifest, Object... entries) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("manifest.json"));
            zip.write(text(manifest));
            zip.closeEntry();
            for (int i = 0; i < entries.length; i += 2) {
                zip.putNextEntry(new ZipEntry((String) entries[i]));
                zip.write((byte[]) entries[i + 1]);
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }

    private static byte[] text(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
