package com.gameplatform.plugin.dnftw.serverversion;

import java.util.List;

public record ServerVersionManifest(
        int schemaVersion,
        String name,
        String version,
        List<Entry> files) {

    public record Entry(String category, String path, String sha256) {
    }

    public ServerVersionManifest {
        files = files == null ? List.of() : List.copyOf(files);
    }
}
