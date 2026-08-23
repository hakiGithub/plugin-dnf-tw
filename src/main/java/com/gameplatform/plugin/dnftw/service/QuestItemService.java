package com.gameplatform.plugin.dnftw.service;

import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.pvf.PvfDictionaryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 道具型任务完成（ADR-0009 后续项落地）：按 quests 字典把任务所需道具
 * 逐个以 GM 邮件发给玩家（seal_flag=1，玩家登录收取后任务可完成）——
 * 与 C# QuestTool「完成需要道具任务」行为一致，不改 new_charac_quest。
 */
@Service
@RequiredArgsConstructor
public class QuestItemService {

    private final PvfDictionaryService dictionaryService;
    private final RoleService roleService;

    public record QuestItem(int itemId, int count) { }

    /** 返回发放的道具清单（空 = 字典无此任务或任务不需要道具） */
    public List<QuestItem> grantItems(DbConnection conn, int characNo, int questIndex, String operator,
                                      jakarta.servlet.http.HttpServletRequest request) {
        List<int[]> items = dictionaryService.questItems(conn, questIndex);
        if (items.isEmpty()) {
            throw new IllegalArgumentException(
                    "任务 " + questIndex + " 在字典中无所需道具（未导入 PVF 或非道具型任务）");
        }
        List<QuestItem> granted = new ArrayList<>();
        for (int[] pair : items) {
            RoleService.EmailReq email = new RoleService.EmailReq();
            email.setCode(pair[0]);
            email.setNumber(pair[1]);
            email.setSealFlag(true);
            roleService.sendEmail(conn, characNo, email, operator, request);
            granted.add(new QuestItem(pair[0], pair[1]));
        }
        return granted;
    }
}
