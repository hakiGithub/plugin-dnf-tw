package com.gameplatform.plugin.dnftw.serverversion;

import lombok.Data;

@Data
public class ServerVersionConfigSpec {
    private Long instanceId;
    private String pvfPath = ServerVersionPaths.defaults().pvf();
    private String gameBinaryPath = ServerVersionPaths.defaults().gameBinary();
    private String dp2Directory = ServerVersionPaths.defaults().dp2Directory();
    private String startupScriptPath = ServerVersionPaths.defaults().startupScript();
    private String privateKeyPath = ServerVersionPaths.defaults().privateKey();
    private String publicKeyPath = ServerVersionPaths.defaults().publicKey();
    private String modeCommandTemplate = "chmod {mode} {path}";
    private Integer maxEntries = 5000;
    private Long maxEntryBytes = 512L * 1024 * 1024;
    private Long maxTotalBytes = 2L * 1024 * 1024 * 1024;

    public ServerVersionPaths toPaths() {
        return new ServerVersionPaths(
                pvfPath, gameBinaryPath, dp2Directory, startupScriptPath,
                privateKeyPath, publicKeyPath, modeCommandTemplate);
    }
}
