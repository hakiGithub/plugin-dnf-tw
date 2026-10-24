package com.gameplatform.plugin.dnftw.serverversion;

import com.gameplatform.api.extension.AbstractExtension;
import com.gameplatform.plugin.extension.ExtensionClient;
import com.gameplatform.plugin.extension.ListOptions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ServerVersionHistoryServiceTest {

    @Test
    void finishPrunesOnlyStaleHistoryForSameInstance() {
        RecordingExtensionClient client = new RecordingExtensionClient();
        List<ServerVersionHistoryResource> resources = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            resources.add(resource(nextId(), 1L, (long) i));
        }
        resources.add(resource(nextId(), 2L, 1L));
        client.resources.addAll(resources);
        ServerVersionHistoryService service = new ServerVersionHistoryService(client);
        ServerVersionHistoryResource current = resource(nextId(), 1L, 200L);
        client.resources.add(current);

        service.finish(current.getSpec(), "SUCCEEDED", null);

        assertThat(client.deletedIds).containsExactly("1");
        assertThat(client.resources)
                .filteredOn(resource -> resource.getSpec().getInstanceId() == 1L)
                .hasSize(200);
    }

    private static String nextId() {
        return String.valueOf(id++);
    }

    private static long id = 1;

    private static ServerVersionHistoryResource resource(
            String resourceId, long instanceId, long startedAt) {
        ServerVersionHistorySpec spec = new ServerVersionHistorySpec();
        spec.setResourceId(resourceId);
        spec.setInstanceId(instanceId);
        spec.setStartedAt(startedAt);
        ServerVersionHistoryResource resource = new ServerVersionHistoryResource();
        resource.setId(resourceId);
        resource.setSpec(spec);
        return resource;
    }

    private static class RecordingExtensionClient implements ExtensionClient {
        private final List<ServerVersionHistoryResource> resources = new ArrayList<>();
        private final List<String> deletedIds = new ArrayList<>();

        @Override
        public <T extends AbstractExtension<?>> void create(T extension) {
            resources.add((ServerVersionHistoryResource) extension);
        }

        @Override
        public <T extends AbstractExtension<?>> void update(T extension) {
        }

        @Override
        public <T extends AbstractExtension<?>> void delete(Class<T> modelClass, String name) {
        }

        @Override
        public <T extends AbstractExtension<?>> T updateStatus(
                Class<T> modelClass, String name, String status) {
            return null;
        }

        @Override
        public <T extends AbstractExtension<?>> Optional<T> get(Class<T> modelClass, String name) {
            return Optional.empty();
        }

        @Override
        public <T extends AbstractExtension<?>> void deleteById(Class<T> modelClass, String id) {
            deletedIds.add(id);
            resources.removeIf(resource -> resource.getId().equals(id));
        }

        @Override
        public <T extends AbstractExtension<?>> T updateStatusById(
                Class<T> modelClass, String id, String status) {
            return null;
        }

        @Override
        public <T extends AbstractExtension<?>> Optional<T> getById(
                Class<T> modelClass, String id) {
            return resources.stream()
                    .filter(resource -> resource.getId().equals(id))
                    .map(modelClass::cast)
                    .findFirst();
        }

        @Override
        public <T extends AbstractExtension<?>> List<T> list(
                Class<T> modelClass, ListOptions opts) {
            return listAll(modelClass);
        }

        @Override
        public <T extends AbstractExtension<?>> List<T> listAll(Class<T> modelClass) {
            return resources.stream().map(modelClass::cast).toList();
        }

        @Override
        public long count(Class<? extends AbstractExtension<?>> modelClass,
                          ListOptions opts) {
            return resources.size();
        }

        @Override
        public Set<String> getManagedTables() {
            return Set.of();
        }
    }
}
