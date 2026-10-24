package com.gameplatform.plugin.dnftw.serverversion;

import com.gameplatform.plugin.extension.ExtensionClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ServerVersionHistoryService {

    private static final int MAX_HISTORY_PER_INSTANCE = 200;

    private final ExtensionClient extensionClient;

    public ServerVersionHistorySpec start(Long instanceId, String taskId, String archiveName,
                                           String packageSha256, String operator, String clientIp) {
        ServerVersionHistorySpec spec = new ServerVersionHistorySpec();
        spec.setInstanceId(instanceId);
        spec.setTaskId(taskId);
        spec.setArchiveName(archiveName);
        spec.setPackageSha256(packageSha256);
        spec.setOperator(operator);
        spec.setClientIp(clientIp);
        spec.setStartedAt(System.currentTimeMillis());
        spec.setStatus("RUNNING");
        ServerVersionHistoryResource resource = new ServerVersionHistoryResource();
        resource.setName("server-version-" + instanceId + "-" + UUID.randomUUID());
        resource.setSpec(spec);
        extensionClient.create(resource);
        spec.setResourceId(resource.getId());
        return spec;
    }

    public ServerVersionHistorySpec finish(ServerVersionHistorySpec spec, String status, String error) {
        spec.setStatus(status);
        spec.setError(error);
        spec.setFinishedAt(System.currentTimeMillis());
        if (spec.getResourceId() == null) {
            throw new IllegalStateException("版本历史资源缺少 ID");
        }
        ServerVersionHistoryResource resource = extensionClient
                .getById(ServerVersionHistoryResource.class, spec.getResourceId())
                .orElseThrow(() -> new IllegalStateException("版本历史不存在: " + spec.getResourceId()));
        resource.setSpec(spec);
        extensionClient.update(resource);
        prune(spec.getInstanceId());
        return spec;
    }

    public List<ServerVersionHistorySpec> list(Long instanceId) {
        return extensionClient.listAll(ServerVersionHistoryResource.class).stream()
                .map(ServerVersionHistoryResource::getSpec)
                .filter(spec -> spec != null && instanceId.equals(spec.getInstanceId()))
                .sorted(Comparator.comparing(ServerVersionHistorySpec::getStartedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(MAX_HISTORY_PER_INSTANCE)
                .toList();
    }

    private void prune(Long instanceId) {
        List<ServerVersionHistoryResource> stale = extensionClient
                .listAll(ServerVersionHistoryResource.class).stream()
                .filter(resource -> resource.getSpec() != null
                        && instanceId.equals(resource.getSpec().getInstanceId()))
                .sorted(Comparator.comparing(
                        resource -> resource.getSpec().getStartedAt(),
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .skip(MAX_HISTORY_PER_INSTANCE)
                .toList();
        stale.forEach(resource -> extensionClient.deleteById(
                ServerVersionHistoryResource.class, resource.getId()));
    }

}
