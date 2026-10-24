package com.gameplatform.plugin.dnftw.serverversion;

import com.gameplatform.plugin.extension.ExtensionClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class ServerVersionConfigService {

    private final ExtensionClient extensionClient;

    public ServerVersionConfigSpec get(Long instanceId) {
        return extensionClient.get(ServerVersionConfigResource.class, name(instanceId))
                .map(ServerVersionConfigResource::getSpec)
                .orElseGet(() -> {
                    ServerVersionConfigSpec defaults = new ServerVersionConfigSpec();
                    defaults.setInstanceId(instanceId);
                    return defaults;
                });
    }

    public ServerVersionConfigSpec save(ServerVersionConfigSpec spec) {
        if (spec.getInstanceId() == null) {
            throw new IllegalArgumentException("instanceId 不能为空");
        }
        String name = name(spec.getInstanceId());
        Optional<ServerVersionConfigResource> existing =
                extensionClient.get(ServerVersionConfigResource.class, name);
        ServerVersionConfigResource resource = existing.orElseGet(ServerVersionConfigResource::new);
        resource.setName(name);
        resource.setSpec(spec);
        if (existing.isPresent()) {
            extensionClient.update(resource);
        } else {
            extensionClient.create(resource);
        }
        return spec;
    }

    private String name(Long instanceId) {
        return "server-version-config-" + instanceId;
    }
}
