package com.gameplatform.plugin.dnftw.serverversion;

public record ServerVersionPaths(
        String pvf,
        String gameBinary,
        String dp2Directory,
        String startupScript,
        String privateKey,
        String publicKey) {

    public static ServerVersionPaths defaults() {
        return new ServerVersionPaths(
                "Script.pvf",
                "df_game_r",
                "dp/",
                "run/start_game.sh",
                "privatekey.pem",
                "publickey.pem");
    }
}
