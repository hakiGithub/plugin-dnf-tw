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
        <el-table-column label="操作" width="220" fixed="right">
          <template #default="{ row }: any">
            <el-button size="small" @click="openQp(row)">修改QP</el-button>
            <el-button size="small" @click="openPvp(row)">修改PVP</el-button>
            <el-button size="small" @click="openTasks(row)">任务</el-button>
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
      <template #footer>
        <el-button @click="tasksVisible = false">关闭</el-button>
        <el-button type="primary" @click="onResetTasks">重置所选</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { getRolesByUid, getRoleTasks, resetRoleTasks, searchRoles, updatePvp, updateQp, type RoleVO } from '@/api'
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
</script>

<style scoped lang="scss">
.page { padding: 16px; }
.header { display: flex; justify-content: space-between; align-items: center; }
.actions { display: flex; gap: 12px; align-items: center; flex-wrap: wrap; }
.uid-input { width: 130px; }
.name-input { width: 160px; }
.pager { margin-top: 12px; display: flex; justify-content: flex-end; }
.tip { margin-top: 8px; color: var(--el-text-color-secondary); font-size: 12px; }
</style>
