package com.gameplatform.plugin.dnftw.serverversion;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class ServerVersionHistorySpec {
    private String resourceId;
    private Long instanceId;
    private String taskId;
    private String archiveName;
    private String packageName;
    private String packageVersion;
    private String packageSha256;
    private String operator;
    private String clientIp;
    private Long startedAt;
    private Long finishedAt;
    private String status;
    private String error;
    private Boolean stopped;
    private Boolean restarted;
    private Boolean startupScriptRepaired;
    private List<FileResult> files = new ArrayList<>();

    @Data
    public static class FileResult {
        private String category;
        private String targetPath;
        private String sha256;
        private String status;
        private String message;
    }
}
