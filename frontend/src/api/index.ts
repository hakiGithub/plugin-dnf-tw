/**
 * API 层（多实例连接模型，ADR-0003）。
 *
 * 业务端点按连接源路由：/instances/{instanceId}/... 或 /profiles/{profileId}/...，
 * source 由 Pinia store（stores/connection.ts）维护，页面从 store 取出传入。
 * 连接管理与日志端点不带源段（/connections、/logs）。
 */
import { get, post, put, del } from './request'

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
