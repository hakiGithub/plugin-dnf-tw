<template>
  <div class="page">
    <el-card shadow="never">
      <template #header>
        <div class="header">
          <span>账号管理</span>
          <div class="actions">
            <ConnectionSwitcher />
            <el-input v-model="filter.uid" placeholder="UID 前缀" clearable style="width: 140px" @keyup.enter="load" />
            <el-checkbox v-model="filter.hasRoles">只看有角色</el-checkbox>
            <el-button type="primary" :disabled="!source" @click="load">查询</el-button>
            <el-button :disabled="!source" @click="createVisible = true">创建账号</el-button>
          </div>
        </div>
      </template>

      <el-table :data="records" v-loading="loading" size="small">
        <el-table-column prop="uid" label="UID" width="80" />
        <el-table-column prop="accountName" label="账号名" />
        <el-table-column prop="qq" label="QQ" />
        <el-table-column prop="roles" label="角色数" width="80" />
        <el-table-column prop="money" label="金币" width="100" />
        <el-table-column prop="capacity" label="金库" width="100" />
        <el-table-column prop="cera" label="D币" width="100" />
        <el-table-column prop="ceraPoint" label="D点" width="100" />
        <el-table-column label="操作" width="520" fixed="right">
          <template #default="{ row }: any">
            <el-button size="small" @click="openRoles(row.uid)">角色</el-button>
            <el-button size="small" type="primary" @click="openRecharge(row)">充值</el-button>
            <el-button size="small" @click="openEdit(row)">编辑</el-button>
            <el-button size="small" @click="openPassword(row.uid)">改密</el-button>
            <el-button size="small" @click="onResetCreate(row.uid)">重置建角色</el-button>
            <el-button size="small" type="danger" @click="onDelete(row)">删除</el-button>
            <el-dropdown trigger="click" @command="(cmd: string) => onAccCommand(cmd, row)">
              <el-button size="small">更多<el-icon class="el-icon--right"><arrow-down /></el-icon></el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="punish">封禁账号</el-dropdown-item>
                  <el-dropdown-item command="unpunish">解封账号</el-dropdown-item>
                  <el-dropdown-item command="hell">全图地狱（升级现有解锁难度）</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        class="pager"
        layout="total, prev, pager, next"
        :total="total"
        :page-size="filter.size"
        :current-page="filter.page"
        @current-change="(p: number) => { filter.page = p; load() }"
      />
    </el-card>

    <!-- 充值（增量，ADR-0006） -->
    <el-dialog v-model="rechargeVisible" :title="`增量充值（uid=${rechargeUid}）`" width="420px">
      <el-form label-width="90px">
        <el-form-item label="充值类型">
          <el-radio-group v-model="rechargeForm.ceraOption">
            <el-radio value="cera">D币（cera）</el-radio>
            <el-radio value="cera_point">D点（cera_point）</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="增量">
          <el-input-number v-model="rechargeForm.amount" :min="1" />
          <span class="tip">加值到当前余额（重新选角色后生效）</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="rechargeVisible = false">取消</el-button>
        <el-button type="primary" @click="onRecharge">确认充值</el-button>
      </template>
    </el-dialog>

    <!-- 创建账号 -->
    <el-dialog v-model="createVisible" title="创建账号" width="420px">
      <el-form label-width="90px">
        <el-form-item label="账号名"><el-input v-model="createForm.accountName" /></el-form-item>
        <el-form-item label="密码"><el-input v-model="createForm.password" type="password" show-password /></el-form-item>
        <el-form-item label="确认密码"><el-input v-model="createForm.checkPassword" type="password" show-password /></el-form-item>
        <el-form-item label="QQ"><el-input v-model="createForm.qq" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" @click="onCreate">创建</el-button>
      </template>
    </el-dialog>

    <!-- 编辑账号 -->
    <el-dialog v-model="editVisible" title="编辑账号" width="380px">
      <el-form label-width="90px">
        <el-form-item label="QQ"><el-input v-model="editForm.qq" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" @click="onEdit">保存</el-button>
      </template>
    </el-dialog>

    <!-- 修改密码 -->
    <el-dialog v-model="passwordVisible" :title="`修改密码（uid=${passwordUid}）`" width="400px">
      <el-form label-width="90px">
        <el-form-item label="新密码"><el-input v-model="passwordForm.password" type="password" show-password /></el-form-item>
        <el-form-item label="确认密码"><el-input v-model="passwordForm.checkPassword" type="password" show-password /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="passwordVisible = false">取消</el-button>
        <el-button type="primary" @click="onPassword">确认</el-button>
      </template>
    </el-dialog>

    <!-- 角色列表 -->
    <el-dialog v-model="rolesVisible" :title="`角色列表（uid=${rolesUid}）`" width="900px">
      <el-table :data="roles" size="small">
        <el-table-column prop="characNo" label="角色编号" width="90" />
        <el-table-column prop="characName" label="角色名" />
        <el-table-column prop="lev" label="等级" width="70" />
        <el-table-column prop="money" label="金币" width="100" />
        <el-table-column prop="qp" label="QP" width="80" />
        <el-table-column label="PVP(胜/段位/点)" width="140">
          <template #default="{ row }">{{ row.pvp?.win }} / {{ row.pvp?.pvpGrade }} / {{ row.pvp?.pvpPoint }}</template>
        </el-table-column>
      </el-table>
    </el-dialog>

  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  changePassword, createAccount, deleteAccount, getAccounts, getRolesByUid,
  hellDungeon, punishAccount, rechargeAccount, resetCreateCharac, unpunishAccount, updateAccount,
  type AccountVO, type RoleVO
} from '@/api'
import { ArrowDown } from '@element-plus/icons-vue'
import { useConnectionStore } from '@/stores/connection'
import ConnectionSwitcher from '@/components/ConnectionSwitcher.vue'

const store = useConnectionStore()
/** 当前连接源（无源时页面只展示切换器空态） */
const source = computed(() => store.activeSource)

const loading = ref(false)
const records = ref<AccountVO[]>([])
const total = ref(0)
const filter = reactive({ uid: '', hasRoles: false, page: 1, size: 20 })

const rechargeVisible = ref(false)
const rechargeUid = ref(0)
const rechargeForm = reactive({ ceraOption: 'cera', amount: 100 })

const createVisible = ref(false)
const createForm = reactive({ accountName: '', password: '', checkPassword: '', qq: '' })

const editVisible = ref(false)
const editUid = ref(0)
const editForm = reactive({ qq: '' })

const passwordVisible = ref(false)
const passwordUid = ref(0)
const passwordForm = reactive({ password: '', checkPassword: '' })

const rolesVisible = ref(false)
const rolesUid = ref(0)
const roles = ref<RoleVO[]>([])

async function load() {
  if (!source.value) return
  loading.value = true
  try {
    const data = await getAccounts(source.value, { ...filter })
    records.value = data.records
    total.value = data.total
  } catch (e: any) {
    ElMessage.error(e.message || '加载失败')
  } finally {
    loading.value = false
  }
}

async function openRoles(uid: number) {
  if (!source.value) return
  rolesUid.value = uid
  rolesVisible.value = true
  try {
    roles.value = await getRolesByUid(source.value, uid)
  } catch (e: any) {
    ElMessage.error(e.message || '加载角色失败')
  }
}

function openRecharge(row: AccountVO) {
  rechargeUid.value = row.uid
  rechargeForm.ceraOption = 'cera'
  rechargeForm.amount = 100
  rechargeVisible.value = true
}

async function onRecharge() {
  if (!source.value) return
  try {
    await rechargeAccount(source.value, rechargeUid.value, rechargeForm)
    ElMessage.success('充值成功')
    rechargeVisible.value = false
    load()
  } catch (e: any) {
    ElMessage.error(e.message || '充值失败')
  }
}

async function onCreate() {
  if (!source.value) return
  if (createForm.password !== createForm.checkPassword) {
    ElMessage.warning('两次输入的密码不一致')
    return
  }
  try {
    await createAccount(source.value, createForm)
    ElMessage.success('创建成功（初始 D币 1000 / D点 50）')
    createVisible.value = false
    Object.assign(createForm, { accountName: '', password: '', checkPassword: '', qq: '' })
    load()
  } catch (e: any) {
    ElMessage.error(e.message || '创建失败')
  }
}

function openEdit(row: AccountVO) {
  editUid.value = row.uid
  editForm.qq = row.qq || ''
  editVisible.value = true
}

async function onEdit() {
  if (!source.value) return
  try {
    await updateAccount(source.value, editUid.value, { qq: editForm.qq })
    ElMessage.success('保存成功')
    editVisible.value = false
    load()
  } catch (e: any) {
    ElMessage.error(e.message || '保存失败')
  }
}

function openPassword(uid: number) {
  passwordUid.value = uid
  Object.assign(passwordForm, { password: '', checkPassword: '' })
  passwordVisible.value = true
}

async function onPassword() {
  if (!source.value) return
  try {
    await changePassword(source.value, passwordUid.value, passwordForm)
    ElMessage.success('修改成功')
    passwordVisible.value = false
  } catch (e: any) {
    ElMessage.error(e.message || '修改失败')
  }
}

async function onResetCreate(uid: number) {
  if (!source.value) return
  try {
    await ElMessageBox.confirm(`确认重置 uid=${uid} 的创建角色次数限制？`, '重置建角色')
    await resetCreateCharac(source.value, uid)
    ElMessage.success('已重置')
  } catch (e: any) {
    if (e !== 'cancel') ElMessage.error(e.message || '重置失败')
  }
}

async function onDelete(row: AccountVO) {
  if (!source.value) return
  try {
    await ElMessageBox.confirm(
      `确认删除账号 ${row.accountName}（uid=${row.uid}）？将同时清理 member/billing/login 相关记录，不可恢复`,
      '删除账号', { type: 'warning' })
    await deleteAccount(source.value, row.uid)
    ElMessage.success('已删除')
    load()
  } catch (e: any) {
    if (e !== 'cancel') ElMessage.error(e.message || '删除失败')
  }
}

onMounted(async () => {
  await store.ensureLoaded().catch(() => { /* 切换器展示空态 */ })
  load()
})

watch(() => store.activeSourceKey, () => {
  filter.page = 1
  load()
})

// ==================== 更多操作（封禁/全图地狱） ====================

async function onAccCommand(cmd: string, row: AccountVO) {
  if (!source.value) return
  const r = row
  try {
    if (cmd === 'punish') {
      const { value } = await ElMessageBox.prompt(
        `封禁账号 ${r.accountName}（uid=${r.uid}），输入封禁天数：`, '封禁账号', {
          inputPattern: /^[1-9]\d*$/, inputErrorMessage: '请输入正整数天数'
        })
      await punishAccount(source.value, r.uid, Number(value))
      ElMessage.success(`已封禁 ${value} 天`)
    } else if (cmd === 'unpunish') {
      await ElMessageBox.confirm(
        `确认解封账号 ${r.accountName}（uid=${r.uid}）？将删除其全部封禁记录。`, '解封账号')
      await unpunishAccount(source.value, r.uid)
      ElMessage.success('已解封')
    } else if (cmd === 'hell') {
      await ElMessageBox.confirm(
        `将 uid=${r.uid} 已解锁的全部地下城难度升级为地狱级（难度 3）。确认？`, '全图地狱', { type: 'warning' })
      const { upgraded } = await hellDungeon(source.value, r.uid)
      ElMessage.success(`已升级 ${upgraded} 个地下城`)
    }
  } catch (e: any) {
    if (e !== 'cancel') ElMessage.error(e.message || '操作失败')
  }
}
</script>

<style scoped lang="scss">
.page { padding: 16px; }
.header { display: flex; justify-content: space-between; align-items: center; }
.actions { display: flex; gap: 12px; align-items: center; }
.pager { margin-top: 12px; justify-content: flex-end; }
.more-list { display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 8px; }
.tip { margin-left: 8px; color: var(--el-text-color-secondary); font-size: 12px; }
</style>
