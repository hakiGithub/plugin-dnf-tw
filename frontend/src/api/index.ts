/**
 * API 层（多实例连接模型，ADR-0003）。
 *
 * 业务端点按连接源路由：/instances/{instanceId}/... 或 /profiles/{profileId}/...，
 * source 由 Pinia store（stores/connection.ts）维护，页面从 store 取出传入。
 * 连接管理与日志端点不带源段（/connections、/logs）。
 */
import { API_BASE, authHeaders, get, parseResult, post, put, del } from './request'

export interface Paged<T> {
  records: T[]
  total: number
  page: number
  size: number
}

// ---------- 连接源（ADR-0003） ----------

/** 连接源引用：实例（自动解析）或连接档案 */
export interface ConnectionSource {
  kind: 'instance' | 'profile'
  instanceId?: number
  profileId?: string
}

/** 连接源列表项（GET /connections） */
export interface ConnectionItem {
  sourceKey: string
  name: string
  kind: 'instance' | 'profile'
  instanceId?: number
  profileId?: string
  linkedInstanceId?: number
  tunnelMode: 'tunnel' | 'direct'
  takeover?: boolean
  /** 档案展示用（脱敏 spec） */
  dbHost?: string
  dbUser?: string
}

/** 聚合总览单项（GET /dashboard/overview） */
export interface OverviewItem {
  sourceKey: string
  name: string
  kind: 'instance' | 'profile'
  instanceId?: number
  profileId?: string
  linkedInstanceId?: number
  connected: boolean
  error?: string
  stat: StatCount | null
}

/** 连接档案 spec（敏感字段不回传，仅"已设置"标志） */
export interface ProfileSpec {
  dbHost?: string
  dbPort?: number
  dbUser?: string
  tunnelMode?: 'tunnel' | 'direct'
  sshHost?: string
  sshPort?: number
  sshUser?: string
  linkedInstanceId?: number | null
  // 提交专用（创建/更新时传入，查询返回被脱敏）
  dbPassword?: string
  sshPassword?: string
  sshPrivateKey?: string
}

export interface ProfileVO {
  id: string
  name: string
  spec?: ProfileSpec
  dbPasswordSet?: boolean
  sshPasswordSet?: boolean
  sshPrivateKeySet?: boolean
  version?: number
}

/** 源 → URL 前缀（/instances/N 或 /profiles/N）；无源返回空串（调用方应保证有源） */
export function sourcePath(source: ConnectionSource | null | undefined): string {
  if (!source) return ''
  if (source.kind === 'instance' && source.instanceId != null) {
    return `/instances/${source.instanceId}`
  }
  if (source.kind === 'profile' && source.profileId) {
    return `/profiles/${source.profileId}`
  }
  return ''
}

/** ConnectionItem → ConnectionSource */
export function toItemSource(item: ConnectionItem): ConnectionSource {
  return item.kind === 'instance'
    ? { kind: 'instance', instanceId: item.instanceId }
    : { kind: 'profile', profileId: item.profileId }
}

// ---------- 业务 VO ----------

export interface AccountVO {
  uid: number
  accountName: string
  qq: string
  roles: number
  money: number
  capacity: number
  ceraPoint: number
  cera: number
}

export interface Pvp {
  win: number
  pvpGrade: number
  pvpPoint: number
}

export interface RoleVO {
  mId: number
  characNo: number
  characName: string
  lev: number
  createTime: string
  money: number
  qp: number
  pvp: Pvp
}

export interface GoldItem {
  code: number
  name: string
}

export interface StatCount {
  userTotal: number
  characTotal: number
  ceraTotal: number
  ceraPointTotal: number
}

export interface TopInfo {
  uid: number
  accountName: string
  total: number
}

export interface ChartSeries {
  date: string[]
  total: number[]
}

export interface Chart {
  cera: ChartSeries
  ceraPoint: ChartSeries
}

export interface RechargeLogVO {
  sourceKey?: string
  uid: number
  action: number
  number: number
  ip: string
  time: string
}

export interface OperateLogVO {
  sourceKey?: string
  username: string
  action: string
  result: string
  ip: string
  time: string
}

// ---------- 连接管理（不带源段） ----------

export const getConnections = () => get<ConnectionItem[]>('/connections')
export const getProfile = (profileId: string) => get<ProfileVO>(`/connections/profiles/${profileId}`)
export const createProfile = (data: { name: string; spec: ProfileSpec }) =>
  post<ProfileVO>('/connections/profiles', data)
export const updateProfile = (profileId: string, data: { name: string; spec: ProfileSpec }) =>
  put<ProfileVO>(`/connections/profiles/${profileId}`, data)
export const deleteProfile = (profileId: string) => del<void>(`/connections/profiles/${profileId}`)
export const testConnection = (source: ConnectionSource) =>
  post<{ connected: boolean; sourceKey: string }>(
    `/connections/test${source.kind === 'instance' ? `?instanceId=${source.instanceId}` : `?profileId=${source.profileId}`}`
  )

// ---------- 仪表盘 ----------

/** 聚合总览（全部实例 + 未关联档案） */
export const getOverview = () => get<OverviewItem[]>('/dashboard/overview')

/** 单源统计（statCount/top5/chart/health 按源路由） */
export const getStatCount = (source: ConnectionSource) =>
  get<StatCount>(`${sourcePath(source)}/dashboard/stat/count`)
export const getTop5 = (source: ConnectionSource) =>
  get<Record<string, TopInfo[]>>(`${sourcePath(source)}/dashboard/stat/top5`)
export const getChart = (source: ConnectionSource) =>
  get<Chart>(`${sourcePath(source)}/dashboard/stat/chart`)
export const getHealth = (source: ConnectionSource) =>
  get<{ gameDbConnected: boolean }>(`${sourcePath(source)}/dashboard/health`)

// ---------- 账号 ----------

export const getAccounts = (source: ConnectionSource, params: Record<string, any>) =>
  get<Paged<AccountVO>>(`${sourcePath(source)}/accounts`, params)
export const createAccount = (source: ConnectionSource, data: any) =>
  post<void>(`${sourcePath(source)}/accounts`, data)
export const updateAccount = (source: ConnectionSource, uid: number, data: any) =>
  put<void>(`${sourcePath(source)}/accounts/${uid}`, data)
export const deleteAccount = (source: ConnectionSource, uid: number) =>
  del<void>(`${sourcePath(source)}/accounts/${uid}`)
export const changePassword = (source: ConnectionSource, uid: number, data: any) =>
  post<void>(`${sourcePath(source)}/accounts/${uid}/change_password`, data)
export const rechargeAccount = (source: ConnectionSource, uid: number, data: any) =>
  post<void>(`${sourcePath(source)}/accounts/${uid}/recharge`, data)
export const resetCreateCharac = (source: ConnectionSource, uid: number) =>
  post<void>(`${sourcePath(source)}/accounts/${uid}/reset_create_charac`)
export const getRolesByUid = (source: ConnectionSource, uid: number) =>
  get<RoleVO[]>(`${sourcePath(source)}/accounts/${uid}/roles`)
export const searchRoles = (source: ConnectionSource, name: string, page: number, size: number) =>
  get<Paged<RoleVO>>(`${sourcePath(source)}/roles`, { name, page, size })

// ---------- 角色 ----------

export const updateQp = (source: ConnectionSource, characNo: number, qp: number) =>
  put<void>(`${sourcePath(source)}/roles/${characNo}/qp`, { qp })
export const updatePvp = (source: ConnectionSource, characNo: number, data: any) =>
  put<void>(`${sourcePath(source)}/roles/${characNo}/pvp`, data)
export const sendEmail = (source: ConnectionSource, characNo: number, data: any) =>
  post<void>(`${sourcePath(source)}/roles/${characNo}/email`, data)
export const getRoleTasks = (source: ConnectionSource, characNo: number) =>
  get<{ charac_no: number; play_1: number; play_1_trigger: number }[]>(
    `${sourcePath(source)}/roles/${characNo}/tasks`
  )
export const resetRoleTasks = (source: ConnectionSource, characNo: number, ids: number[]) =>
  put<void>(`${sourcePath(source)}/roles/${characNo}/tasks`, { ids })

// ---------- 物品代码 ----------

export const getGoldList = (source: ConnectionSource, params: Record<string, any>) =>
  get<Paged<GoldItem>>(`${sourcePath(source)}/gold`, params)

// ---------- 日志（插件自有，按 sourceKey 过滤） ----------

export const getRechargeLogs = (params: Record<string, any>) =>
  get<Paged<RechargeLogVO>>('/logs/recharge', params)
export const getOperateLogs = (params: Record<string, any>) =>
  get<Paged<OperateLogVO>>('/logs/operate', params)

// ---------- GM 工具（AY.DNF.GMTool 移植，ADR-0006/0007） ----------

/** 角色资源充值（增量）。type: gold|sp|tp|qp|win|pvp_point */
export const grantRoleResource = (source: ConnectionSource, characNo: number, type: string, amount: number) =>
  post<void>(`${sourcePath(source)}/gm/roles/${characNo}/grant`, { type, amount })

/** 属性工具箱。item: slot|weight|expert|equip_level */
export const boostRole = (source: ConnectionSource, characNo: number, item: string) =>
  post<void>(`${sourcePath(source)}/gm/roles/${characNo}/boost`, { item })

/** 转职/觉醒 */
export const changeJob = (source: ConnectionSource, characNo: number, job: number, growType: number) =>
  post<void>(`${sourcePath(source)}/gm/roles/${characNo}/job`, { job, growType })

/** 全图地狱 */
export const hellDungeon = (source: ConnectionSource, uid: number) =>
  post<{ upgraded: number }>(`${sourcePath(source)}/gm/accounts/${uid}/hell`)

/** 清理三件套。target: inventory|avatar|creature */
export const clearRole = (source: ConnectionSource, characNo: number, target: string) =>
  post<void>(`${sourcePath(source)}/gm/roles/${characNo}/clear`, { target })

/** 删除/恢复角色（仅 delete_flag） */
export const setRoleDeleteFlag = (source: ConnectionSource, characNo: number, del: boolean) =>
  post<void>(`${sourcePath(source)}/gm/roles/${characNo}/delete_flag?delete=${del}`)

export const releaseDeletedNames = (source: ConnectionSource) =>
  post<{ affected: number }>(`${sourcePath(source)}/gm/release_names`)

export const resetCreateLimitGlobal = (source: ConnectionSource) =>
  post<{ affected: number }>(`${sourcePath(source)}/gm/reset_create_limit`)

/** 邮件软删（characNo 省略 = 全服） */
export const softDeleteEmails = (source: ConnectionSource, characNo?: number) =>
  post<{ affected: number }>(
    `${sourcePath(source)}/gm/emails/soft_delete${characNo != null ? `?characNo=${characNo}` : ''}`)

// ---------- 在线监控 + 封禁 ----------

export interface OnlineVO {
  uid: number
  accountName: string
  characNo: number
  characName: string
  lev: number
  lastPlayTime?: string
  online: boolean
}

export interface PunishVO {
  mId: number
  punishType: number
  punishValue: number
  applyFlag: number
  startTime: string
  endTime: string
}

export const getOnlineList = (source: ConnectionSource, params: Record<string, any>) =>
  get<Paged<OnlineVO>>(`${sourcePath(source)}/online`, params)
export const getPunishList = (source: ConnectionSource, uid: number) =>
  get<PunishVO[]>(`${sourcePath(source)}/accounts/${uid}/punish`)
export const punishAccount = (source: ConnectionSource, uid: number, days: number) =>
  post<void>(`${sourcePath(source)}/accounts/${uid}/punish?days=${days}`)
export const unpunishAccount = (source: ConnectionSource, uid: number) =>
  del<void>(`${sourcePath(source)}/accounts/${uid}/punish`)

// ---------- 活动管理 ----------

export interface EventInfoVO {
  eventId: number
  explain: string
}

export interface EventLogVO {
  logId: number
  eventType: number
  parameter1?: string
  parameter2?: string
  explain: string
}

export const getAddableActivities = (source: ConnectionSource) =>
  get<EventInfoVO[]>(`${sourcePath(source)}/activities`)
export const getActivityLogs = (source: ConnectionSource, params: Record<string, any>) =>
  get<Paged<EventLogVO>>(`${sourcePath(source)}/activities/logs`, params)
export const addActivity = (source: ConnectionSource, data: any) =>
  post<void>(`${sourcePath(source)}/activities`, data)
export const deleteActivity = (source: ConnectionSource, logId: number) =>
  del<void>(`${sourcePath(source)}/activities/${logId}`)

// ---------- 泡点发放（平台定时计划，ADR-0008） ----------

export interface ScheduleVO {
  id: string
  name?: string
  handlerKey?: string
  cron?: string
  enabled?: boolean
  paused?: boolean
}

export const createBubblePlan = (source: ConnectionSource, data: { type: string; amount: number; intervalMinutes: number }) =>
  post<{ id: string; sourceKey: string }>(`${sourcePath(source)}/schedule/bubble`, data)
export const getBubblePlans = (params?: Record<string, any>) =>
  get<{ records: ScheduleVO[]; total: number }>(`/schedule/bubble`, params)
export const enableBubblePlan = (id: string) => post<void>(`/schedule/bubble/${id}/enable`)
export const disableBubblePlan = (id: string) => post<void>(`/schedule/bubble/${id}/disable`)
export const deleteBubblePlan = (id: string) => del<void>(`/schedule/bubble/${id}`)
export const triggerBubblePlan = (id: string) =>
  post<{ runId: string }>(`/schedule/bubble/${id}/trigger`)

// ---------- PVF 字典（ADR-0009） ----------

export interface DictStatus {
  dungeons: number
  stackables: number
  equipments: number
  job_tree: number
  quests: number
}

export interface DictItem {
  itemId: number
  name: string
  kind: 'equipment' | 'stackable'
}

export interface QuestDict {
  questIndex: number
  questName: string
  questType: string
  questItems?: string
}

/** 物品字典分页（kind: equipment | stackable） */
export const getPvfItemsPage = (source: ConnectionSource, params: Record<string, any>) =>
  get<Paged<DictItem>>(`${sourcePath(source)}/pvf/items/page`, params)
export const getPvfStatus = (source: ConnectionSource) =>
  get<DictStatus>(`${sourcePath(source)}/pvf/status`)
export const searchPvfItems = (source: ConnectionSource, keyword: string, limit = 20) =>
  get<DictItem[]>(`${sourcePath(source)}/pvf/items`, { keyword, limit })
export const searchPvfQuests = (source: ConnectionSource, keyword: string, limit = 20) =>
  get<{ records: QuestDict[]; total: number }>(`${sourcePath(source)}/pvf/quests`, { keyword, limit })
export const importPvfFromInstance = (instanceId: number) =>
  post<{ taskId: string }>(`/instances/${instanceId}/pvf/import`)
export const uploadPvf = (source: ConnectionSource, file: File) => {
  const form = new FormData()
  form.append('file', file)
  return fetch(`${API_BASE}${sourcePath(source)}/pvf/upload`, {
    method: 'POST',
    body: form,
    headers: authHeaders()
  }).then(parseResult<{ taskId: string }>)
}

// ---------- 拍卖行（ADR-0010，仅实例源） ----------

export interface AuctionConfig {
  instanceId?: number
  auctionDb?: string
  stopCmd?: string
  startCmd?: string
  priceJitter?: number
}

export interface WhitelistItem {
  itemId: number
  cname?: string
  systemPrice: number
  quantity: number
  stackSize: number
  upgrade?: number
  endurance?: number
  sealFlag?: number
}

export interface AuctionState {
  listedTotal?: number
  systemListed?: number
  pendingMail?: number
  error?: string
}

export interface AuctionScheduleVO {
  id: string
  name?: string
  cron?: string
  enabled?: boolean
  paused?: boolean
}

const AUCTION_BASE = (instanceId: number) => `/instances/${instanceId}/auction`

export const getAuctionState = (instanceId: number) =>
  get<AuctionState>(`${AUCTION_BASE(instanceId)}/state`)
export const getAuctionConfig = (instanceId: number) =>
  get<AuctionConfig>(`${AUCTION_BASE(instanceId)}/config`)
export const saveAuctionConfig = (instanceId: number, data: AuctionConfig) =>
  put<void>(`${AUCTION_BASE(instanceId)}/config`, data)
export const getWhitelistPage = (instanceId: number, params: Record<string, any>) =>
  get<Paged<WhitelistItem>>(`${AUCTION_BASE(instanceId)}/whitelist/page`, params)
export const getWhitelist = (instanceId: number) =>
  get<WhitelistItem[]>(`${AUCTION_BASE(instanceId)}/whitelist`)
export const saveWhitelist = (instanceId: number, data: WhitelistItem) =>
  post<void>(`${AUCTION_BASE(instanceId)}/whitelist`, data)
export const deleteWhitelist = (instanceId: number, itemId: number) =>
  del<void>(`${AUCTION_BASE(instanceId)}/whitelist/${itemId}`)
export const runAuctionOnce = (instanceId: number) =>
  post<{ taskId: string }>(`${AUCTION_BASE(instanceId)}/run`)
export const createAuctionSchedule = (instanceId: number, intervalMinutes: number) =>
  post<{ id: string }>(`${AUCTION_BASE(instanceId)}/schedule?intervalMinutes=${intervalMinutes}`)
export const getAuctionSchedules = (instanceId: number) =>
  get<{ records: AuctionScheduleVO[]; total: number }>(`${AUCTION_BASE(instanceId)}/schedule`)

// ---------- 道具型任务补偿（ADR-0009） ----------

export const grantQuestItems = (source: ConnectionSource, characNo: number, questIndex: number) =>
  post<{ itemId: number; count: number }[]>(
    `${sourcePath(source)}/roles/${characNo}/quests/${questIndex}/grant_items`)

// ---------- 服务端版本替换 ----------

export interface ServerVersionConfig {
  instanceId?: number
  pvfPath: string
  gameBinaryPath: string
  dp2Directory: string
  startupScriptPath: string
  privateKeyPath: string
  publicKeyPath: string
  modeCommandTemplate?: string
  maxEntries: number
  maxEntryBytes: number
  maxTotalBytes: number
}

export interface ServerVersionFile {
  category: string
  sourcePath: string
  targetPath: string
  sha256: string
}

export interface ServerVersionInspection {
  name: string
  version?: string
  files: ServerVersionFile[]
  checksStartupScript: boolean
  modeCommandConfigured: boolean
}

export interface ServerVersionHistoryFile {
  category: string
  targetPath: string
  sha256: string
  status: string
  message?: string
}

export interface ServerVersionHistory {
  resourceId?: string
  taskId: string
  archiveName: string
  packageName?: string
  packageVersion?: string
  packageSha256: string
  operator: string
  clientIp: string
  startedAt: number
  finishedAt?: number
  status: string
  error?: string
  stopped?: boolean
  restarted?: boolean
  startupScriptRepaired?: boolean
  files: ServerVersionHistoryFile[]
}

const serverVersionBase = (instanceId: number) =>
  `/instances/${instanceId}/server-version`

export const getServerVersionConfig = (instanceId: number) =>
  get<ServerVersionConfig>(`${serverVersionBase(instanceId)}/config`)
export const saveServerVersionConfig = (instanceId: number, spec: ServerVersionConfig) =>
  put<ServerVersionConfig>(`${serverVersionBase(instanceId)}/config`, { ...spec, instanceId })
export const getServerVersionHistory = (instanceId: number) =>
  get<ServerVersionHistory[]>(`${serverVersionBase(instanceId)}/history`)

export const inspectServerVersionPackage = (instanceId: number, file: File) => {
  const form = new FormData()
  form.append('file', file)
  return fetch(`${API_BASE}${serverVersionBase(instanceId)}/inspect`, {
    method: 'POST',
    body: form,
    headers: multipartHeaders()
  }).then(parseResult<ServerVersionInspection>)
}

export const applyServerVersionPackage = (instanceId: number, file: File) => {
  const form = new FormData()
  form.append('file', file)
  return fetch(`${API_BASE}${serverVersionBase(instanceId)}/apply`, {
    method: 'POST',
    body: form,
    headers: multipartHeaders()
  }).then(parseResult<{ taskId: string }>)
}

function multipartHeaders(): Record<string, string> {
  const headers = authHeaders()
  delete headers['Content-Type']
  return headers
}
