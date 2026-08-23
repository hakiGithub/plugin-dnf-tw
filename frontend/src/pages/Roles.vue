<template>
  <div class="page">
    <el-card shadow="never">
      <template #header>
        <div class="header">
          <span>角色管理</span>
          <div class="actions">
            <ConnectionSwitcher />
            <el-input
              v-model="uid"
              placeholder="UID"
              class="uid-input"
              clearable
              @keyup.enter="load"
            />
            <el-button type="primary" :disabled="!source" @click="load">按UID查询</el-button>
            <el-input
              v-model="name"
              placeholder="角色名称"
              class="name-input"
              clearable
              @keyup.enter="search(true)"
            />
            <el-button type="primary" :disabled="!source" @click="search(true)">按名称搜索</el-button>
          </div>
        </div>
      </template>

      <el-table :data="roles" v-loading="loading" size="small">
        <el-table-column prop="mId" label="所属账号" width="90" />
        <el-table-column prop="characNo" label="角色编号" width="90" />
        <el-table-column prop="characName" label="角色名" />
        <el-table-column prop="lev" label="等级" width="70" />
        <el-table-column prop="money" label="金币" width="100" />
        <el-table-column prop="qp" label="QP" width="90" />
        <el-table-column label="PVP 胜场" width="100">
          <template #default="{ row }">{{ row.pvp?.win }}</template>
        </el-table-column>
        <el-table-column label="PVP 段位" width="100">
          <template #default="{ row }">{{ row.pvp?.pvpGrade }}</template>
        </el-table-column>
        <el-table-column label="PVP 点数" width="100">
          <template #default="{ row }">{{ row.pvp?.pvpPoint }}</template>
        </el-table-column>
        <el-table-column prop="createTime" label="创建时间" width="180" />
        <el-table-column label="操作" width="300" fixed="right">
          <template #default="{ row }: any">
            <el-button size="small" @click="openQp(row)">修改QP</el-button>
            <el-button size="small" @click="openPvp(row)">修改PVP</el-button>
            <el-button size="small" @click="openTasks(row)">任务</el-button>
            <el-dropdown trigger="click" @command="(cmd: string) => onGmCommand(cmd, row)">
              <el-button size="small" type="primary">GM 工具<el-icon class="el-icon--right"><arrow-down /></el-icon></el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="grant">资源充值（金币/SP/TP/QP/PVP）</el-dropdown-item>
                  <el-dropdown-item command="boost">属性工具箱（开槽/负重/副职/装备上限）</el-dropdown-item>
                  <el-dropdown-item command="job">转职 / 觉醒</el-dropdown-item>
                  <el-dropdown-item command="delete_flag" divided>删除 / 恢复角色</el-dropdown-item>
                  <el-dropdown-item command="clear_inventory">清背包（高危，不可逆）</el-dropdown-item>
                  <el-dropdown-item command="clear_avatar">清时装（保留穿戴中）</el-dropdown-item>
                  <el-dropdown-item command="clear_creature">清宠物（保留出战中）</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </template>
        </el-table-column>
      </el-table>

      <div v-if="searchMode" class="pager">
        <el-pagination
          v-model:current-page="page"
          :page-size="size"
          :total="total"
          layout="total, prev, pager, next, jumper"
          @current-change="() => search(false)"
        />
      </div>
    </el-card>

    <el-dialog v-model="qpVisible" title="修改 QP" width="360px">
      <el-form label-width="80px">
        <el-form-item label="QP"><el-input-number v-model="qpForm.qp" :min="0" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="qpVisible = false">取消</el-button>
        <el-button type="primary" @click="onQp">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="pvpVisible" title="修改 PVP" width="380px">
      <el-form label-width="80px">
        <el-form-item label="胜场"><el-input-number v-model="pvpForm.win" :min="0" /></el-form-item>
        <el-form-item label="段位"><el-input-number v-model="pvpForm.pvpGrade" :min="0" /></el-form-item>
        <el-form-item label="点数"><el-input-number v-model="pvpForm.pvpPoint" :min="0" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="pvpVisible = false">取消</el-button>
        <el-button type="primary" @click="onPvp">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="tasksVisible" :title="`任务重置（${tasksCharacNo}）`" width="560px">
      <el-table
        ref="tasksTable"
        :data="tasks"
        size="small"
        @selection-change="(rows: any[]) => (selectedTasks = rows)"
      >
        <el-table-column type="selection" width="50" />
        <el-table-column prop="play_1" label="任务线 play_1" />
        <el-table-column prop="play_1_trigger" label="当前 trigger" />
      </el-table>
      <div class="tip">勾选后重置：所选任务线的全部 play_N_trigger 置 0，角色可重新接取任务</div>
      <div class="quest-grant">
        <el-input v-model="questIndex" placeholder="任务 Index" class="quest-input" />
        <el-button size="small" type="primary" @click="onGrantQuestItems">道具补偿发邮件</el-button>
        <span class="tip-inline">按 quests 字典把该任务所需道具自动发给角色（需先导入 PVF 字典）</span>
      </div>
      <template #footer>
        <el-button @click="tasksVisible = false">关闭</el-button>
        <el-button type="primary" @click="onResetTasks">重置所选</el-button>
      </template>
    </el-dialog>
    <el-dialog v-model="grantVisible" :title="`资源充值（增量，${grantForm.characNo}）`" width="420px">
      <el-form label-width="80px">
        <el-form-item label="资源类型">
          <el-select v-model="grantForm.type" style="width: 200px">
            <el-option value="gold" label="金币（重新选角色生效）" />
            <el-option value="sp" label="SP（重启服务生效）" />
            <el-option value="tp" label="TP（重启服务生效）" />
            <el-option value="qp" label="QP" />
            <el-option value="win" label="PVP 胜场" />
            <el-option value="pvp_point" label="PVP 胜点" />
          </el-select>
        </el-form-item>
        <el-form-item label="增量"><el-input-number v-model="grantForm.amount" :min="-100000000" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="grantVisible = false">取消</el-button>
        <el-button type="primary" @click="onGrant">确认充值</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="boostVisible" :title="`属性工具箱（${boostCharacNo}）`" width="440px">
      <div class="tip">应用后需重新登录角色生效；重复应用幂等</div>
      <div class="boost-list">
        <el-button @click="onBoost('slot')">左右槽双开</el-button>
        <el-button @click="onBoost('weight')">无限负重</el-button>
        <el-button @click="onBoost('expert')">副职满级</el-button>
        <el-button @click="onBoost('equip_level')">解除装备等级上限</el-button>
      </div>
    </el-dialog>

    <el-dialog v-model="jobVisible" :title="`转职 / 觉醒（${jobForm.characNo}）`" width="420px">
      <el-form label-width="90px">
        <el-form-item label="职业ID"><el-input v-model="jobForm.job" placeholder="数字 ID" /></el-form-item>
        <el-form-item label="觉醒ID"><el-input v-model="jobForm.growType" placeholder="数字 ID，0=未觉醒" /></el-form-item>
      </el-form>
      <div class="tip">等级 &lt; 50 的角色觉醒ID将被强制置 0（未觉醒）；职业ID请对照职业字典</div>
      <template #footer>
        <el-button @click="jobVisible = false">取消</el-button>
        <el-button type="primary" @click="onJob">应用</el-button>
      </template>
    </el-dialog>

  </div>
</template>

<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  boostRole, changeJob, clearRole, getRolesByUid, getRoleTasks, grantQuestItems, grantRoleResource,
  resetRoleTasks, searchRoles, setRoleDeleteFlag, updatePvp, updateQp, type RoleVO
} from '@/api'
import { useConnectionStore } from '@/stores/connection'
import ConnectionSwitcher from '@/components/ConnectionSwitcher.vue'

const store = useConnectionStore()
/** 当前连接源（无源时仅展示切换器空态） */
const source = computed(() => store.activeSource)

const uid = ref('')
const name = ref('')
const loading = ref(false)
const roles = ref<RoleVO[]>([])

/** 名称搜索模式（显示分页条）；UID 查询结果不分页 */
const searchMode = ref(false)
const page = ref(1)
const size = 20
const total = ref(0)

const qpVisible = ref(false)
const qpForm = reactive({ characNo: 0, qp: 0 })

const pvpVisible = ref(false)
const pvpForm = reactive({ characNo: 0, win: 0, pvpGrade: 0, pvpPoint: 0 })

const tasksVisible = ref(false)
const tasksCharacNo = ref(0)
const tasks = ref<{ play_1: number; play_1_trigger: number }[]>([])
const selectedTasks = ref<any[]>([])
const questIndex = ref<number | undefined>(undefined)

async function onGrantQuestItems() {
  if (!source.value || !tasksCharacNo.value) return
  if (!questIndex.value || questIndex.value <= 0) {
    ElMessage.warning('请输入任务 Index（见字典管理 → 任务搜索）')
    return
  }
  try {
    const items = await grantQuestItems(source.value, tasksCharacNo.value, questIndex.value)
    ElMessage.success(`已发送 ${items.length} 封补偿邮件（${items.map((i: any) => i.itemId + 'x' + i.count).join(', ')}）`)
  } catch (e: any) {
    ElMessage.error(e.message || '发送失败')
  }
}

async function load() {
  if (!source.value) {
    ElMessage.warning('请先选择连接源')
    return
  }
  const uidVal = Number(uid.value)
  if (!uid.value || !Number.isInteger(uidVal) || uidVal <= 0) {
    ElMessage.warning('请输入有效的 UID（正整数）')
    return
  }
  loading.value = true
  try {
    searchMode.value = false
    roles.value = await getRolesByUid(source.value, uidVal)
  } catch (e: any) {
    ElMessage.error(e.message || '加载失败')
  } finally {
    loading.value = false
  }
}

async function search(resetPage = false) {
  if (!source.value) {
    ElMessage.warning('请先选择连接源')
    return
  }
  if (!name.value.trim()) {
    ElMessage.warning('请输入角色名称')
    return
  }
  if (resetPage) page.value = 1
  loading.value = true
  try {
    const res = await searchRoles(source.value, name.value.trim(), page.value, size)
    roles.value = res.records
    total.value = res.total
    searchMode.value = true
  } catch (e: any) {
    ElMessage.error(e.message || '搜索失败')
  } finally {
    loading.value = false
  }
}

function openQp(row: RoleVO) {
  qpForm.characNo = row.characNo
  qpForm.qp = row.qp
  qpVisible.value = true
}

async function onQp() {
  if (!source.value) return
  try {
    await updateQp(source.value, qpForm.characNo, qpForm.qp)
    ElMessage.success('已保存')
    qpVisible.value = false
    load()
  } catch (e: any) {
    ElMessage.error(e.message || '保存失败')
  }
}

function openPvp(row: RoleVO) {
  pvpForm.characNo = row.characNo
  pvpForm.win = row.pvp?.win ?? 0
  pvpForm.pvpGrade = row.pvp?.pvpGrade ?? 0
  pvpForm.pvpPoint = row.pvp?.pvpPoint ?? 0
  pvpVisible.value = true
}

async function onPvp() {
  if (!source.value) return
  try {
    await updatePvp(source.value, pvpForm.characNo, pvpForm)
    ElMessage.success('已保存')
    pvpVisible.value = false
    load()
  } catch (e: any) {
    ElMessage.error(e.message || '保存失败')
  }
}

async function openTasks(row: RoleVO) {
  if (!source.value) return
  tasksCharacNo.value = row.characNo
  tasksVisible.value = true
  try {
    tasks.value = await getRoleTasks(source.value, row.characNo)
  } catch (e: any) {
    ElMessage.error(e.message || '加载任务失败')
  }
}

async function onResetTasks() {
  if (!source.value || !selectedTasks.value.length) {
    ElMessage.warning('请选择任务')
    return
  }
  try {
    await resetRoleTasks(source.value, tasksCharacNo.value, selectedTasks.value.map((t) => t.play_1))
    ElMessage.success('已重置')
    tasks.value = await getRoleTasks(source.value, tasksCharacNo.value)
  } catch (e: any) {
    ElMessage.error(e.message || '重置失败')
  }
}

// ==================== GM 工具（ADR-0006/0007） ====================

const grantVisible = ref(false)
const grantForm = reactive({ characNo: 0, type: 'gold', amount: 100 })

const boostVisible = ref(false)
const boostCharacNo = ref(0)

const jobVisible = ref(false)
const jobForm = reactive({ characNo: 0, job: '', growType: '' })

let gmRow: RoleVO | null = null

async function onGmCommand(cmd: string, row: RoleVO) {
  gmRow = row
  switch (cmd) {
    case 'grant':
      Object.assign(grantForm, { characNo: row.characNo, type: 'gold', amount: 100 })
      grantVisible.value = true
      break
    case 'boost':
      boostCharacNo.value = row.characNo
      boostVisible.value = true
      break
    case 'job':
      Object.assign(jobForm, { characNo: row.characNo, job: '', growType: '' })
      jobVisible.value = true
      break
    case 'delete_flag':
      await onDeleteFlag(row)
      break
    case 'clear_inventory':
    case 'clear_avatar':
    case 'clear_creature':
      await onClear(row, cmd.replace('clear_', ''))
      break
  }
}

async function onGrant() {
  if (!source.value) return
  try {
    await grantRoleResource(source.value, grantForm.characNo, grantForm.type, grantForm.amount)
    ElMessage.success('充值成功')
    grantVisible.value = false
    load()
  } catch (e: any) {
    ElMessage.error(e.message || '充值失败')
  }
}

async function onBoost(item: string) {
  if (!source.value || !gmRow) return
  try {
    await boostRole(source.value, gmRow.characNo, item)
    ElMessage.success('已应用')
    boostVisible.value = false
  } catch (e: any) {
    ElMessage.error(e.message || '应用失败')
  }
}

async function onJob() {
  if (!source.value) return
  const jobVal = Number(jobForm.job)
  const growVal = Number(jobForm.growType)
  if (!Number.isInteger(jobVal) || jobVal < 0 || !Number.isInteger(growVal) || growVal < 0) {
    ElMessage.warning('职业/觉醒 ID 需为非负整数')
    return
  }
  try {
    await changeJob(source.value, jobForm.characNo, jobVal, growVal)
    ElMessage.success('已应用')
    jobVisible.value = false
  } catch (e: any) {
    ElMessage.error(e.message || '应用失败')
  }
}

async function onDeleteFlag(row: RoleVO) {
  if (!source.value) return
  try {
    const { value } = await ElMessageBox.prompt(
      `输入 delete 删除角色（${row.characNo} ${row.characName}），输入 resume 恢复：`,
      '删除 / 恢复角色', { inputPlaceholder: 'delete | resume' })
    const del = value.trim() === 'delete'
    if (value.trim() !== 'delete' && value.trim() !== 'resume') {
      ElMessage.warning('请输入 delete 或 resume')
      return
    }
    await setRoleDeleteFlag(source.value, row.characNo, del)
    ElMessage.success(del ? '已删除（角色列表显示可能滞后，以服务端为准）' : '已恢复')
  } catch (e: any) {
    if (e !== 'cancel') ElMessage.error(e.message || '操作失败')
  }
}

const CLEAR_DESC: Record<string, string> = {
  inventory: '清空背包内容（inventory blob 置空）',
  avatar: '删除背包中的时装（保留穿戴中 slot<10）',
  creature: '删除宠物（保留出战中 slot=238）'
}

async function onClear(row: RoleVO, target: string) {
  if (!source.value) return
  try {
    await ElMessageBox.prompt(
      `高危操作（ADR-0007）：${CLEAR_DESC[target]}。输入角色名「${row.characName}」确认：`,
      '清理确认', { type: 'warning', inputPlaceholder: row.characName })
      .then(async ({ value }) => {
        if (value.trim() !== row.characName) {
          ElMessage.warning('角色名不匹配，已取消')
          return
        }
        await clearRole(source.value!, row.characNo, target)
        ElMessage.success('已清理')
      })
  } catch (e: any) {
    if (e !== 'cancel') ElMessage.error(e.message || '清理失败')
  }
}
</script>

<style scoped lang="scss">
.page { padding: 16px; }
.header { display: flex; justify-content: space-between; align-items: center; }
.actions { display: flex; gap: 12px; align-items: center; flex-wrap: wrap; }
.uid-input { width: 130px; }
.name-input { width: 160px; }
.pager { margin-top: 12px; display: flex; justify-content: flex-end; }
.gm-grid { display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 8px; }
.tip { margin-top: 8px; color: var(--el-text-color-secondary); font-size: 12px; }
.quest-grant { display: flex; align-items: center; gap: 8px; margin-top: 10px; }
.quest-input { width: 120px; }
.tip-inline { color: var(--el-text-color-secondary); font-size: 12px; }
.boost-list { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 12px; }
</style>
