package com.gameplatform.plugin.dnftw.serverversion;

import java.util.Comparator;
import org.springframework.stereotype.Component;

@Component
public class ServerVersionCoordinator {

    private final ServerVersionInstanceGateway gateway;
    private final ServerVersionExecutionPlanner planner;

    public ServerVersionCoordinator(ServerVersionInstanceGateway gateway,
                                    ServerVersionExecutionPlanner planner) {
        this.gateway = gateway;
        this.planner = planner;
    }

    public ServerVersionExecutionPlan execute(long instanceId, ServerVersionPackage pkg)
            throws Exception {
        return execute(instanceId, pkg, new ServerVersionExecutionObserver() {
            @Override
            public void beforeFile(ServerVersionPackage.File file) {
            }

            @Override
            public void afterFile(ServerVersionPackage.File file) {
            }
        });
    }

    public ServerVersionExecutionPlan execute(long instanceId, ServerVersionPackage pkg,
                                              ServerVersionExecutionObserver observer)
            throws Exception {
        ServerVersionExecutionPlan plan = planner.plan(pkg);
        ServerVersionInstanceGateway.StartupScriptFix scriptFix = plan.checksStartupScript()
                ? gateway.prepareStartupScript(instanceId, pkg.files())
                : null;
        gateway.ensureDirectories(instanceId, pkg.files());
        gateway.ensureStopped(instanceId);
        observer.instanceStopped();
        var startupScripts = pkg.files().stream()
                .filter(file -> file.category() == ServerVersionCategory.STARTUP_SCRIPT)
                .toList();
        for (ServerVersionPackage.File file : startupScripts) {
            write(instanceId, file, observer);
        }
        if (plan.checksStartupScript()) {
            observer.startupScriptChecked(gateway.applyStartupScriptFix(scriptFix));
        }
        pkg.files().stream()
                .filter(file -> file.category() != ServerVersionCategory.STARTUP_SCRIPT)
                .sorted(Comparator.comparingInt(file -> file.category().ordinal()))
                .forEach(file -> {
                    try {
                        write(instanceId, file, observer);
                    } catch (RuntimeException e) {
                        throw e;
                    } catch (Exception e) {
                        throw new IllegalStateException(e.getMessage(), e);
                    }
                });
        if (plan.requiresRestart()) {
            gateway.start(instanceId);
            observer.instanceStarted();
        }
        return plan;
    }

    private void write(long instanceId, ServerVersionPackage.File file,
                       ServerVersionExecutionObserver observer) throws Exception {
        observer.beforeFile(file);
        gateway.write(instanceId, file, observer);
        observer.afterFile(file);
    }
}
