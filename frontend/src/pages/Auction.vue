<template>
  <div class="page">
    <div class="source-bar">
      <ConnectionSwitcher />
      <span v-if="source" class="source-name">当前：{{ store.activeItem?.name }}</span>
      <el-tag v-if="source && !isInstance" type="warning" size="small">
        拍卖行仅支持实例连接源（启停命令需宿主机 docker exec）
      </el-tag>
    </div>

    <template v-if="isInstance && instanceId">
      <el-row :gutter="16" class="stat-row">
        <el-col :span="8">
          <el-card shadow="never">
            <div class="stat-label">在架总数</div>
            <div class="stat-value">{{ state?.listedTotal ?? '-' }}</div>
          </el-card>
        </el-col>
        <el-col :span="8">
          <el-card shadow="never">
            <div class="stat-label">系统在架</div>
            <div class="stat-value">{{ state?.systemListed ?? '-' }}</div>
          </el-card>
        </el-col>
        <el-col :span="8">
          <el-card shadow="never">
            <div class="stat-label">待发退款邮件</div>
            <div class="stat-value">{{ state?.pendingMail ?? '-' }}</div>
          </el-card>
        </el-col>
      </el-row>

      <el-card shadow="never">
        <template #header>
          <div class="header">
            <span>白名单（系统补货 + 扫货定价）</span>
            <div class="actions">
              <el-input v-model="wlKeyword" placeholder="名称/ID" clearable style="width: 140px" @keyup.enter="loadWhitelist" />
              <el-button size="small" @click="loadWhitelist">刷新</el-button>
              <el-button size="small" type="primary" @click="openEdit()">添加商品</el-button>
              <el-button size="small" @click="configVisible = true">执行配置</el-button>
              <el-button size="small" type="warning" :disabled="!isInstance" @click="onRunOnce">立即执行一次</el-button>
              <el-button size="small" @click="scheduleVisible = true">定时计划</el-button>
            </div>
          </div>
        </template>

        <el-table :data="whitelist" v-loading="loading" size="small">
          <el-table-column prop="itemId" label="ItemID" width="100" />
          <el-table-column prop="cname" label="名称" />
          <el-table-column prop="systemPrice" label="系统价" width="110" />
          <el-table-column prop="quantity" label="数量" width="80" />
          <el-table-column prop="stackSize" label="每捆" width="70" />
          <el-table-column prop="upgrade" label="强化" width="70" />
          <el-table-column prop="endurance" label="耐久" width="70" />
          <el-table-column label="操作" width="150" fixed="right">
            <template #default="{ row }: any">
              <div class="row-actions">
                <el-button size="small" @click="openEdit(row)">编辑</el-button>
                <el-button size="small" type="danger" @click="onDelete(row)">删除</el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>
        <el-pagination
          class="pager"
          layout="total, prev, pager, next"
          :total="wlTotal"
          :page-size="wlSize"
          :current-page="wlPage"
          @current-change="(p: number) => { wlPage = p; loadWhitelist() }"
        />
        <div class="tip">
          执行流程：停拍卖行 → 扫货（回收白名单内低于系统价的玩家物品，经 frida.pending_mail 退金币）
          → 系统补货/续期 → 启拍卖行。全程操作日志留痕，异常时也会尝试重新启动拍卖行。
        </div>
      </el-card>
    </template>

    <el-card v-else shadow="never">
      <el-empty description="请选择实例类型的连接源后使用拍卖行管理" />
    </el-card>

    <!-- 白名单编辑（商品选择关联 PVF 字典） -->
    <el-dialog v-model="editVisible" :title="form.itemId ? `编辑 ${form.cname || form.itemId}` : '添加商品'" width="560px">
      <el-form label-width="100px">
        <el-form-item label="商品">
          <el-select
            v-model="form.itemId"
            filterable
            remote
            clearable
            :remote-method="searchItems"
            :loading="itemSearching"
            @change="onItemPicked"
            placeholder="输入名称搜索（需先导入 PVF 字典），或直接输入 ItemID"
            style="width: 320px"
          >
            <el-option v-for="it in dictItems" :key="it.itemId" :value="it.itemId"
                       :label="`${it.name}（${it.itemId}，${it.kind === 'equipment' ? '装备' : '道具'}）`" />
          </el-select>
          <div class="tip">字典未导入时到「字典管理」页导入；也可手动填数字 ItemID</div>
        </el-form-item>
        <el-form-item label="名称"><el-input v-model="form.cname" style="width: 220px" placeholder="留空用字典名" /></el-form-item>
        <el-form-item label="系统价">
          <el-input-number v-model="form.systemPrice" :min="1" />
          <span class="tip-inline">单价；一口价 = 系统价 × 每捆数量</span>
        </el-form-item>
        <el-form-item label="在架总数量">
          <el-input-number v-model="form.quantity" :min="1" />
          <span class="tip-inline">目标在架总个数</span>
        </el-form-item>
        <el-form-item label="每捆数量">
          <el-input-number v-model="form.stackSize" :min="1" />
          <span class="tip-inline">
            即堆叠：一条拍卖记录捆多少个。上架条数 = 总数量 ÷ 每捆（向上取整），末捆不满。
            例：总量 1000、每捆 100 → 上架 10 条各 100 个
          </span>
        </el-form-item>
        <template v-if="showEquipFields">
          <el-form-item label="强化">
            <el-input-number v-model="form.upgrade" :min="0" />
            <span class="tip-inline">装备强化等级</span>
          </el-form-item>
          <el-form-item label="耐久">
            <el-input-number v-model="form.endurance" :min="0" />
            <span class="tip-inline">装备耐久</span>
          </el-form-item>
          <el-form-item label="封装"><el-switch v-model="form.sealFlagBool" /></el-form-item>
        </template>
        <el-form-item v-else label=" ">
          <span class="tip-inline">道具类无需强化/耐久/封装（入库按 0 处理，游戏端不读）</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" @click="onSave">保存</el-button>
      </template>
    </el-dialog>

    <!-- 执行配置 -->
    <el-dialog v-model="configVisible" title="执行配置（docker exec 命令）" width="640px">
      <el-form label-width="120px">
        <el-form-item label="拍卖行库"><el-input v-model="configForm.auctionDb" style="width: 260px" /></el-form-item>
        <el-form-item label="停命令">
          <el-input v-model="configForm.stopCmd" type="textarea" :rows="2" placeholder="留空 = 按实例容器名自动生成" />
        </el-form-item>
        <el-form-item label="启命令">
          <el-input v-model="configForm.startCmd" type="textarea" :rows="2" placeholder="留空 = 按实例容器名自动生成" />
        </el-form-item>
        <el-form-item label="价格浮动 ±">
          <el-input-number v-model="configForm.priceJitterPct" :min="1" :max="50" />
          <span class="tip">%（扫货阈值与补货单价的随机浮动）</span>
        </el-form-item>
      <div class="tip">
        命令留空 = 按实例容器名自动生成（docker exec -w /home/neople/auction {容器名} …）；
        显式填写则原样执行。容器名取自实例运行元数据，不同实例各自解析。
      </div>
      </el-form>
      <template #footer>
        <el-button @click="configVisible = false">取消</el-button>
        <el-button type="primary" @click="onSaveConfig">保存</el-button>
      </template>
    </el-dialog>

    <!-- 定时计划 -->
    <el-dialog v-model="scheduleVisible" title="拍卖行定时计划" width="640px">
      <div class="sched-bar">
        <el-input-number v-model="intervalMinutes" :min="10" :max="1440" />
        <span class="tip">分钟</span>
        <el-button type="primary" @click="onCreateSchedule">创建并启用</el-button>
        <el-button @click="loadSchedules">刷新</el-button>
      </div>
      <el-table :data="schedules" size="small">
        <el-table-column prop="name" label="名称" />
        <el-table-column prop="cron" label="cron" width="140" />
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag v-if="row.paused" type="warning" size="small">系统暂停</el-tag>
            <el-tag v-else-if="row.enabled" type="success" size="small">启用</el-tag>
            <el-tag v-else type="info" size="small">禁用</el-tag>
          </template>
        </el-table-column>
      </el-table>
      <div class="tip">启停/删除/触发历史请到平台「任务中心 → 定时计划」统一管理</div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useConnectionStore } from '@/stores/connection'
import ConnectionSwitcher from '@/components/ConnectionSwitcher.vue'
import {
  createAuctionSchedule, deleteWhitelist, getAuctionConfig, getAuctionSchedules, getAuctionState,
  getPvfItemsPage, getWhitelistPage, runAuctionOnce, saveAuctionConfig, saveWhitelist,
  searchPvfItems,
  type AuctionScheduleVO, type AuctionState, type DictItem, type WhitelistItem
} from '@/api'

const store = useConnectionStore()
const source = computed(() => store.activeSource)
const isInstance = computed(() => source.value?.kind === 'instance')
const instanceId = computed(() => source.value?.instanceId)

const state = ref<AuctionState | null>(null)
const whitelist = ref<WhitelistItem[]>([])
const loading = ref(false)
const wlKeyword = ref('')
const wlPage = ref(1)
const wlSize = 20
const wlTotal = ref(0)

const editVisible = ref(false)
const form = reactive({
  itemId: undefined as number | undefined, cname: '', kind: undefined as 'stackable' | 'equipment' | undefined,
  systemPrice: 1000, quantity: 10, stackSize: 1, upgrade: 0, endurance: 35, sealFlagBool: true
})
/** 装备才显示强化/耐久/封装；kind 未知（字典未命中）时默认显示，行为同旧版 */
const showEquipFields = computed(() => form.kind !== 'stackable')

/** 按 ID 精确查字典判断道具/装备 */
async function resolveKind(itemId: number): Promise<'stackable' | 'equipment' | undefined> {
  if (!source.value) return undefined
  try {
    const kw = String(itemId)
    const [eq, stk] = await Promise.all([
      getPvfItemsPage(source.value, { keyword: kw, kind: 'equipment', page: 1, size: 50 }),
      getPvfItemsPage(source.value, { keyword: kw, kind: 'stackable', page: 1, size: 50 })
    ])
    if (eq.records.some((r) => r.itemId === itemId)) return 'equipment'
    if (stk.records.some((r) => r.itemId === itemId)) return 'stackable'
  } catch { /* 字典未导入 */ }
  return undefined
}
const dictItems = ref<DictItem[]>([])
const itemSearching = ref(false)

const configVisible = ref(false)
const configForm = reactive({ auctionDb: '', stopCmd: '', startCmd: '', priceJitterPct: 20 })
/** 后端解析出的自动命令基线：保存时未改动则提交空串（保持自动生成语义） */
const autoCmds = reactive({ stop: '', start: '' })

const scheduleVisible = ref(false)
const schedules = ref<AuctionScheduleVO[]>([])
const intervalMinutes = ref(60)

async function loadWhitelist() {
  if (!instanceId.value) return
  try {
    const data = await getWhitelistPage(instanceId.value, {
      keyword: wlKeyword.value, page: wlPage.value, size: wlSize
    })
    whitelist.value = data.records
    wlTotal.value = data.total
  } catch (e: any) {
    ElMessage.error(e.message || '加载白名单失败')
  }
}

async function loadAll() {
  if (!instanceId.value) return
  loading.value = true
  try {
    state.value = await getAuctionState(instanceId.value).catch(() => null)
    await loadWhitelist()
  } finally {
    loading.value = false
  }
}

async function searchItems(keyword: string) {
  if (!source.value || !keyword) return
  itemSearching.value = true
  try {
    dictItems.value = await searchPvfItems(source.value, keyword, 30)
  } catch { /* 字典未导入 */ } finally {
    itemSearching.value = false
  }
}

/** 接收字典管理页「加入拍卖行」带入的条目：打开编辑框并预填 */
function consumeDraft() {
  try {
    const raw = sessionStorage.getItem('dnf_tw.auction_draft')
    if (!raw) return
    sessionStorage.removeItem('dnf_tw.auction_draft')
    const draft = JSON.parse(raw)
    if (draft?.itemId && isInstance.value && instanceId.value) {
      Object.assign(form, {
        itemId: draft.itemId, cname: draft.cname || '', kind: draft.kind || undefined, systemPrice: 1000, quantity: 10,
        stackSize: 1, upgrade: 0, endurance: 35, sealFlagBool: true
      })
      editVisible.value = true
    }
  } catch { /* 忽略脏数据 */ }
}

/** 选中字典项后始终以字典名回填（换选即更新；用户可在回填后自由修改） */
function onItemPicked(itemId: number | undefined) {
  if (itemId == null) return
  const hit = dictItems.value.find((d) => d.itemId === itemId)
  if (hit) {
    form.cname = hit.name
    form.kind = hit.kind
  }
}

function openEdit(row?: WhitelistItem) {
  if (row) {
    Object.assign(form, {
      itemId: row.itemId, cname: row.cname || '', kind: undefined, systemPrice: row.systemPrice,
      quantity: row.quantity, stackSize: row.stackSize, upgrade: row.upgrade || 0,
      endurance: row.endurance || 35, sealFlagBool: (row.sealFlag ?? 1) === 1
    })
    resolveKind(row.itemId).then((k) => { form.kind = k })
  } else {
    Object.assign(form, {
      itemId: undefined, cname: '', kind: undefined, systemPrice: 1000, quantity: 10,
      stackSize: 1, upgrade: 0, endurance: 35, sealFlagBool: true
    })
  }
  editVisible.value = true
}

async function onSave() {
  if (!form.itemId || !instanceId.value) {
    ElMessage.warning('请选择或填写 ItemID')
    return
  }
  try {
    await saveWhitelist(instanceId.value, {
      itemId: form.itemId, cname: form.cname, systemPrice: form.systemPrice,
      quantity: form.quantity, stackSize: form.stackSize, upgrade: form.upgrade,
      endurance: form.endurance, sealFlag: form.sealFlagBool ? 1 : 0
    })
    ElMessage.success('已保存')
    editVisible.value = false
    loadWhitelist()
  } catch (e: any) {
    ElMessage.error(e.message || '保存失败')
  }
}

async function onDelete(row: WhitelistItem) {
  try {
    await ElMessageBox.confirm(`确认删除白名单「${row.cname || row.itemId}」？`, '删除', { type: 'warning' })
    await deleteWhitelist(instanceId.value!, row.itemId)
    ElMessage.success('已删除')
    loadWhitelist()
  } catch (e: any) {
    if (e !== 'cancel') ElMessage.error(e.message || '删除失败')
  }
}

async function openConfig() {
  if (!instanceId.value) return
  const cfg = await getAuctionConfig(instanceId.value)
  // 后端返回的是"生效配置"（空命令已按容器名自动补全）；保存时清空 = 恢复自动
  Object.assign(configForm, {
    auctionDb: cfg.auctionDb || 'taiwan_cain_auction_gold',
    stopCmd: cfg.stopCmd || '',
    startCmd: cfg.startCmd || '',
    priceJitterPct: Math.round((cfg.priceJitter || 0.2) * 100)
  })
  autoCmds.stop = cfg.stopCmd || ''
  autoCmds.start = cfg.startCmd || ''
  configVisible.value = true
}

async function onSaveConfig() {
  try {
    await saveAuctionConfig(instanceId.value!, {
      auctionDb: configForm.auctionDb,
      stopCmd: configForm.stopCmd === autoCmds.stop ? '' : configForm.stopCmd,
      startCmd: configForm.startCmd === autoCmds.start ? '' : configForm.startCmd,
      priceJitter: configForm.priceJitterPct / 100
    })
    ElMessage.success('配置已保存')
    configVisible.value = false
    loadAll()
  } catch (e: any) {
    ElMessage.error(e.message || '保存失败：' + (e.message || ''))
  }
}

async function onRunOnce() {
  try {
    await ElMessageBox.confirm(
      '将执行：停拍卖行 → 扫货 → 补货/续期 → 启拍卖行。确认运行？', '立即执行', { type: 'warning' })
    const { taskId } = await runAuctionOnce(instanceId.value!)
    ElMessage.success(`已提交任务 ${taskId}，见任务中心`)
  } catch (e: any) {
    if (e !== 'cancel') ElMessage.error(e.message || '提交失败')
  }
}

async function loadSchedules() {
  if (!instanceId.value) return
  try {
    const data = await getAuctionSchedules(instanceId.value)
    schedules.value = data.records
  } catch (e: any) {
    ElMessage.error(e.message || '加载计划失败')
  }
}

async function onCreateSchedule() {
  try {
    await createAuctionSchedule(instanceId.value!, intervalMinutes.value)
    ElMessage.success('计划已创建并启用')
    loadSchedules()
  } catch (e: any) {
    ElMessage.error(e.message || '创建失败')
  }
}

onMounted(async () => {
  await store.ensureLoaded().catch(() => { })
  if (isInstance.value && instanceId.value) {
    loadAll()
    consumeDraft()
  }
})

watch(() => store.activeSourceKey, () => {
  whitelist.value = []
  wlPage.value = 1
  state.value = null
  if (isInstance.value && instanceId.value) {
    loadAll()
    consumeDraft()
  }
})
</script>

<style scoped lang="scss">
.page { padding: 16px; }
.source-bar { display: flex; align-items: center; gap: 12px; margin-bottom: 12px; }
.source-name { color: var(--el-text-color-secondary); font-size: 13px; }
.stat-row { margin-bottom: 16px; }
.stat-label { color: var(--el-text-color-secondary); font-size: 13px; margin-bottom: 6px; }
.stat-value { font-size: 22px; font-weight: 600; }
.header { display: flex; justify-content: space-between; align-items: center; }
.actions { display: flex; gap: 8px; }
.tip-inline { color: var(--el-text-color-secondary); font-size: 12px; }
.row-actions { display: flex; gap: 6px; }
.tip { margin-top: 8px; color: var(--el-text-color-secondary); font-size: 12px; }
.sched-bar { display: flex; align-items: center; gap: 8px; margin-bottom: 12px; }
</style>
