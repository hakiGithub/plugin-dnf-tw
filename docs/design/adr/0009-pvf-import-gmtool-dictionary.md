# ADR-0009: PVF 解析导入（游戏侧 dnf_gm_tool 库）

- 状态：已接受
- 日期：2026-08-23
- 源：`dnf__-gm_-tools/AY.DNF.GMTool.Common/PvfDotnet/*`（C#，精确移植）

## 决策

### 解析器（纯 Java，`pvf/PvfParser`）

1:1 复刻 C# `PvfFile`，不改行为：

- **头**：56 字节（sizeGUID=0x24 + GUID[0x24] + fileVersion + dirTreeLength + dirTreeChecksum + numFilesInDirTree）
- **目录树解密**：每 4 字节 `ROR4(v ^ 0x81A79011 ^ crc32, 6)`，crc32 用头的 dirTreeChecksum
- **节点**：`fileNumber u32 + pathLength i32 + path(CP949/MS949) + fileLength i32 + fileCrc32 u32 + relativeOffset i32`（步长 pathLength+20）；内容位于 `56 + dirTreeLength + relativeOffset`，长度上取整到 4 字节倍数，用**每文件自己的 fileCrc32** 解密，超 fileLength 部分清零
- **stringtable.bin**：首 int 为条数，偏移表 `table[i]/table[i+1]` 定位字符串，**BIG5** 解码（保留繁体，不简转）
- **文本导出**（`export(path)`）：从第 2 字节起步长 5 扫描指示位 {2=int,4=float,5/6/7/8=string,10=n_string 引用}，重建可读脚本文本

### 字典范围（写入各连接源 MySQL 的 `dnf_gm_tool` 库）

| 表 | 来源 lst | 字段 |
|---|---|---|
| dungeons | dungeon/dungeon.lst | ItemId, ItemName |
| stackables | stackable/stackable.lst → 各文件 | ItemId, ItemName, NpkPath, FrameNo（[name]/[icon]/[icon mark]） |
| equipments | equipment/equipment.lst → 各文件 | 同 stackables |
| job_tree | character/character.lst | JobId, JobName, ParentId='root'（基础职业；觉醒树子级暂不导，记后续项） |
| quests | n_quest/quest.lst → 各文件 | QuestIndex, Grade（类型映射同 C#）, QuestName, QuestType, QuestItems("id-count@..."), QuestItemsDescription |

每表导入前清空重导（源工具行为）；批量 batchUpdate。

### 文件获取

- **实例源**：`InstanceFileService.downloadFile(instanceId, "Script.pvf", tmp)`（docker exec 路由，实例数据根即容器 /data）；失败自动回退 `data/Script.pvf`
- **档案源**：前端手动上传 Script.pvf（MultipartFile → 平台临时目录）

### 执行形态

任务中心 `TaskHandler`（type=pvfImport，异步、进度按 lst 条目上报、可取消）。导入来源文件路径经 payload 传递（临时文件用后删除）。

## 取舍

- 不做 NPK 图标解码（邮件/拍卖行用文字名称即可，图标是后续项）
- 职业名保留 BIG5 原文（繁体），不做繁简转换（用户决策）
- 字典在游戏侧 MySQL 而非 ExtensionClient：条目几十万级 + 供 SQL JOIN，JSON spec 存储不适合
