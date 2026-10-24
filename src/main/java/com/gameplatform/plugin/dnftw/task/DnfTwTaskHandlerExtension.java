package com.gameplatform.plugin.dnftw.task;

import com.gameplatform.plugin.task.TaskHandler;
import com.gameplatform.plugin.task.TaskHandlerExtension;
import org.springframework.stereotype.Component;

import java.util.Map;

/** 任务中心 Handler 注册（ADR-0009/0010） */
@Component
public class DnfTwTaskHandlerExtension implements TaskHandlerExtension {

    private final Map<String, TaskHandler> handlers;

    public DnfTwTaskHandlerExtension(PvfImportTaskHandler pvfImport,
                                     AuctionRunTaskHandler auctionRun,
                                     ServerVersionApplyTaskHandler serverVersionApply) {
        this.handlers = Map.of(
                pvfImport.getType(), pvfImport,
                auctionRun.getType(), auctionRun,
                serverVersionApply.getType(), serverVersionApply);
    }

    @Override
    public Map<String, TaskHandler> getTaskHandlers() {
        return handlers;
    }
}
