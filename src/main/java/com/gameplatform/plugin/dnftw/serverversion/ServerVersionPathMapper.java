package com.gameplatform.plugin.dnftw.serverversion;

import java.util.List;

public final class ServerVersionPathMapper {

    private ServerVersionPathMapper() {
    }

    public static ServerVersionPackage map(ServerVersionPackage pkg, ServerVersionPaths paths) {
        List<ServerVersionPackage.File> files = pkg.files().stream()
                .map(file -> new ServerVersionPackage.File(
                        file.category(),
                        file.sourcePath(),
                        target(file, paths),
                        file.sha256(),
                        file.content(),
                        file.mode()))
                .toList();
        return pkg.withFiles(files);
    }

    private static String target(ServerVersionPackage.File file, ServerVersionPaths paths) {
        return switch (file.category()) {
            case PVF -> paths.pvf();
            case GAME_BINARY -> paths.gameBinary();
            case DP2 -> trimTrailingSlash(paths.dp2Directory())
                    + file.sourcePath().substring(file.sourcePath().indexOf('/'));
            case STARTUP_SCRIPT -> paths.startupScript();
            case PRIVATE_KEY -> paths.privateKey();
            case PUBLIC_KEY -> paths.publicKey();
        };
    }

    private static String trimTrailingSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
