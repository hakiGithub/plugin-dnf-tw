package com.gameplatform.plugin.dnftw.serverversion;

public record ServerVersionPaths(
        String pvf,
        String gameBinary,
        String dp2Directory,
        String startupScript,
        String privateKey,
        String publicKey,
        String modeCommandTemplate) {

    public static ServerVersionPaths defaults() {
        return new ServerVersionPaths(
                "Script.pvf",
                "df_game_r",
                "dp/",
                "run/start_game.sh",
                "privatekey.pem",
                "publickey.pem",
                "chmod {mode} {path}");
    }

    public String modeCommand(String targetPath, String octalMode) {
        if (modeCommandTemplate == null || modeCommandTemplate.isBlank()) {
            return null;
        }
        String command = modeCommandTemplate
                .replace("{mode}", octalMode)
                .replace("{path}", targetPath);
        if (command.contains("..") || command.contains("\n") || command.contains("\r")) {
            throw new IllegalArgumentException("权限命令不允许路径逃逸或多行内容");
        }
        return command;
    }
}
