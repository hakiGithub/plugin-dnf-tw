<template>
  <div class="page">
    <div class="source-bar">
      <ConnectionSwitcher />
      <span v-if="source" class="source-name">当前：{{ store.activeItem?.name }}</span>
    </div>
    <el-tabs v-model="tab">
      <el-tab-pane label="活动管理" name="activity">
        <el-row :gutter="16">
          <el-col :span="10">
            <el-card shadow="never">
              <template #header>可添加的活动</template>
              <el-table :data="addable" v-loading="loadingInfo" size="small" height="480"
                        @current-change="(row: any) => (selectedEvent = row as EventInfoVO | null)" highlight-current-row>
                <el-table-column prop="eventId" label="ID" width="70" />
                <el-table-column prop="explain" label="活动说明" />
              </el-table>
              <el-form label-width="70px" class="add-form">
                <el-form-item label="参数1"><el-input v-model="addForm.parameter1" style="width: 140px" placeholder="倍数/开关" /></el-form-item>
                <el-form-item label="参数2"><el-input v-model="addForm.parameter2" style="width: 140px" /></el-form-item>
                <el-form-item>
                  <el-button type="primary" :disabled="!selectedEvent" @click="onAdd">添加所选活动</el-button>
                </el-form-item>
              </el-form>
            </el-card>
          </el-col>
          <el-col :span="14">
            <el-card shadow="never">
              <template #header>已添加的活动</template>
              <el-table :data="logs" v-loading="loadingLogs" size="small" height="520">
                <el-table-column prop="logId" label="log_id" width="80" />
                <el-table-column prop="eventType" label="活动ID" width="80" />
                <el-table-column prop="explain" label="说明" />
                <el-table-column prop="parameter1" label="参数1" width="80" />
                <el-table-column prop="parameter2" label="参数2" width="80" />
                <el-table-column label="操作" width="90">
                  <template #default="{ row }">
                    <el-button size="small" type="danger" @click="onDelete(row as EventLogVO)">删除</el-button>
                  </template>
                </el-table-column>
              </el-table>
              <el-pagination
                class="pager"
                layout="total, prev, pager, next"
                :total="logTotal"
                :page-size="20"
                :current-page="logPage"
                @current-change="(p: number) => { logPage = p; loadLogs() }"
              />
            </el-card>
          </el-col>
        </el-row>
      </el-tab-pane>

      <el-tab-pane label="泡点发放（定时计划）" name="bubble">
        <el-alert type="warning" :closable="false" style="margin-bottom: 12px"
                  title="泡点 = 按计划给全体账号增量发放 D币/D点（全表 UPDATE）。请谨慎设置额度。可在平台「任务中心 → 定时计划」查看触发历史。" />
        <el-row :gutter="16">
          <el-col :span="8">
            <el-card shadow="never">
              <template #header>创建泡点计划</template>
              <el-form label-width="90px">
                <el-form-item label="发放类型">
                  <el-radio-group v-model="bubbleForm.type">
                    <el-radio value="cera">D币</el-radio>
                    <el-radio value="cera_point">D点</el-radio>
                  </el-radio-group>
                </el-form-item>
                <el-form-item label="每次额度">
                  <el-input-number v-model="bubbleForm.amount" :min="1" :max="1000000" />
                </el-form-item>
                <el-form-item label="间隔(分钟)">
                  <el-input-number v-model="bubbleForm.intervalMinutes" :min="1" :max="1440" />
                </el-form-item>
                <el-form-item>
                  <el-button type="primary" :disabled="!source" @click="onCreateBubble">创建并启用</el-button>
                </el-form-item>
              </el-form>
            </el-card>
          </el-col>
          <el-col :span="16">
            <el-card shadow="never">
              <template #header>
                <div class="header">
                  <span>已有泡点计划（全部连接源）</span>
                  <el-button size="small" @click="loadPlans">刷新</el-button>
                </div>
              </template>
              <el-table :data="plans" v-loading="loadingPlans" size="small">
                <el-table-column prop="name" label="名称" />
                <el-table-column prop="cron" label="cron" width="140" />
                <el-table-column label="状态" width="120">
                  <template #default="{ row }">
                    <el-tag v-if="row.paused" type="warning" size="small">系统暂停</el-tag>
                    <el-tag v-else-if="row.enabled" type="success" size="small">启用</el-tag>
                    <el-tag v-else type="info" size="small">禁用</el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="操作" width="240">
                  <template #default="{ row }">
                    <el-button size="small" @click="onTriggerPlan(row as ScheduleVO)">立即发放</el-button>
                    <el-button v-if="row.enabled" size="small" @click="onTogglePlan(row as ScheduleVO, false)">停用</el-button>
                    <el-button v-else size="small" type="primary" @click="onTogglePlan(row as ScheduleVO, true)">启用</el-button>
                    <el-button size="small" type="danger" @click="onDeletePlan(row as ScheduleVO)">删除</el-button>
                  </template>
                </el-table-column>
              </el-table>
            </el-card>
          </el-col>
        </el-row>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useConnectionStore } from '@/stores/connection'
import ConnectionSwitcher from '@/components/ConnectionSwitcher.vue'
import {
  addActivity, createBubblePlan, deleteActivity, deleteBubblePlan, disableBubblePlan,
  enableBubblePlan, getAddableActivities, getActivityLogs, getBubblePlans, triggerBubblePlan,
  type EventInfoVO, type EventLogVO, type ScheduleVO
} from '@/api'

const store = useConnectionStore()
const source = computed(() => store.activeSource)
const tab = ref('activity')

const addable = ref<EventInfoVO[]>([])
const selectedEvent = ref<EventInfoVO | null>(null)
const loadingInfo = ref(false)
const addForm = reactive({ parameter1: '', parameter2: '' })

const logs = ref<EventLogVO[]>([])
const logTotal = ref(0)
const logPage = ref(1)
const loadingLogs = ref(false)

const plans = ref<ScheduleVO[]>([])
const loadingPlans = ref(false)
const bubbleForm = reactive({ type: 'cera', amount: 100, intervalMinutes: 30 })

async function loadInfo() {
  if (!source.value) {
    ElMessage.warning('请先选择连接源')
    return
  }
  loadingInfo.value = true
  try {
    addable.value = await getAddableActivities(source.value)
  } catch (e: any) {
    ElMessage.error(e.message || '加载活动列表失败')
  } finally {
    loadingInfo.value = false
  }
}

async function loadLogs() {
  if (!source.value) {
    ElMessage.warning('请先选择连接源')
    return
  }
  loadingLogs.value = true
  try {
    const data = await getActivityLogs(source.value, { page: logPage.value, size: 20 })
    logs.value = data.records
    logTotal.value = data.total
  } catch (e: any) {
    ElMessage.error(e.message || '加载已添加活动失败')
  } finally {
    loadingLogs.value = false
  }
}

async function onAdd() {
  if (!selectedEvent.value || !source.value) return
  try {
    await addActivity(source.value, {
      eventType: selectedEvent.value.eventId,
      parameter1: addForm.parameter1,
      parameter2: addForm.parameter2
    })
    ElMessage.success('已添加')
    loadLogs()
  } catch (e: any) {
    ElMessage.error(e.message || '添加失败')
  }
}

async function onDelete(row: EventLogVO) {
  try {
    await ElMessageBox.confirm(`确认删除活动「${row.explain}」(log_id=${row.logId})？`, '删除活动', { type: 'warning' })
    await deleteActivity(source.value!, row.logId)
    ElMessage.success('已删除')
    loadLogs()
  } catch (e: any) {
    if (e !== 'cancel') ElMessage.error(e.message || '删除失败')
  }
}

async function loadPlans() {
  loadingPlans.value = true
  try {
    const data = await getBubblePlans()
    plans.value = data.records
  } catch (e: any) {
    ElMessage.error(e.message || '加载计划失败')
  } finally {
    loadingPlans.value = false
  }
}

async function onCreateBubble() {
  if (!source.value) {
    ElMessage.warning('请先在连接管理中选择连接源')
    return
  }
  try {
    await ElMessageBox.confirm(
      `将创建泡点计划：每 ${bubbleForm.intervalMinutes} 分钟给该连接源全体账号 ${bubbleForm.type === 'cera' ? 'D币' : 'D点'} +${bubbleForm.amount}。确认？`,
      '创建泡点计划', { type: 'warning' })
    await createBubblePlan(source.value, bubbleForm)
    ElMessage.success('计划已创建并启用')
    loadPlans()
  } catch (e: any) {
    if (e !== 'cancel') ElMessage.error(e.message || '创建失败')
  }
}

async function onTriggerPlan(row: ScheduleVO) {
  try {
    const { runId } = await triggerBubblePlan(row.id)
    ElMessage.success(`已触发（runId=${runId}），结果见任务中心`)
  } catch (e: any) {
    ElMessage.error(e.message || '触发失败')
  }
}

async function onTogglePlan(row: ScheduleVO, enable: boolean) {
  try {
    enable ? await enableBubblePlan(row.id) : await disableBubblePlan(row.id)
    ElMessage.success(enable ? '已启用' : '已停用')
    loadPlans()
  } catch (e: any) {
    ElMessage.error(e.message || '操作失败')
  }
}

async function onDeletePlan(row: ScheduleVO) {
  try {
    await ElMessageBox.confirm(`确认删除计划「${row.name}」？`, '删除计划', { type: 'warning' })
    await deleteBubblePlan(row.id)
    ElMessage.success('已删除')
    loadPlans()
  } catch (e: any) {
    if (e !== 'cancel') ElMessage.error(e.message || '删除失败')
  }
}

onMounted(async () => {
  await store.ensureLoaded().catch(() => { /* 切换器展示空态 */ })
  loadActivities()
  loadPlans()
})

// 切换连接源：活动数据按源重载；泡点计划为全局清单仅刷新展示
watch(() => store.activeSourceKey, () => {
  logPage.value = 1
  loadActivities()
  loadPlans()
})

function loadActivities() {
  loadInfo()
  loadLogs()
}
</script>

<style scoped lang="scss">
.page { padding: 16px; }
.source-bar { display: flex; align-items: center; gap: 12px; margin-bottom: 12px; }
.source-name { color: var(--el-text-color-secondary); font-size: 13px; }
.header { display: flex; justify-content: space-between; align-items: center; }
.add-form { margin-top: 12px; }
.pager { margin-top: 12px; justify-content: flex-end; }
</style>
