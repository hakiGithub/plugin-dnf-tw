package com.gameplatform.plugin.dnftw.serverversion;

import java.util.Comparator;
import java.util.List;
import java.io.IOException;

public record ServerVersionPackage(
        String archiveName,
        ServerVersionManifest manifest,
        List<File> files,
        Cleanup cleanup) implements AutoCloseable {

    @FunctionalInterface
    public interface Cleanup {
        void close() throws IOException;
    }

    public ServerVersionPackage {
        files = files == null ? List.of() : files.stream()
                .sorted(Comparator.comparing((File file) -> file.category().ordinal())
                        .thenComparing(File::sourcePath))
                .toList();
        cleanup = cleanup == null ? () -> { } : cleanup;
    }

    public ServerVersionPackage(String archiveName,
                                ServerVersionManifest manifest,
                                List<File> files) {
        this(archiveName, manifest, files, null);
    }

    @Override
    public void close() throws IOException {
        cleanup.close();
    }

    public record File(
            ServerVersionCategory category,
            String sourcePath,
            String targetPath,
            String sha256,
            java.nio.file.Path content,
            int mode) {
    }

    public ServerVersionPackage withFiles(List<File> mappedFiles) {
        return new ServerVersionPackage(archiveName, manifest, mappedFiles, cleanup);
    }
}
