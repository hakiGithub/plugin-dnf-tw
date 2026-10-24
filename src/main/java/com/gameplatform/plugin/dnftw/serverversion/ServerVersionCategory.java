package com.gameplatform.plugin.dnftw.serverversion;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

public enum ServerVersionCategory {
    PVF("pvf", "Script.pvf", 0644),
    GAME_BINARY("game", "df_game_r", 0755),
    DP2("dp2", "dp", 0755),
    STARTUP_SCRIPT("scripts", "run/start_game.sh", 0755),
    PRIVATE_KEY("keys", "privatekey.pem", 0600),
    PUBLIC_KEY("keys", "publickey.pem", 0644);

    private final String manifestName;
    private final String defaultTarget;
    private final int defaultMode;

    ServerVersionCategory(String manifestName, String defaultTarget, int defaultMode) {
        this.manifestName = manifestName;
        this.defaultTarget = defaultTarget;
        this.defaultMode = defaultMode;
    }

    public String manifestName() {
        return manifestName;
    }

    public String defaultTarget() {
        return defaultTarget;
    }

    public int defaultMode() {
        return defaultMode;
    }

    public static Optional<ServerVersionCategory> fromManifestName(String value) {
        String normalized = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(category -> category.manifestName.equals(normalized))
                .findFirst();
    }
}
