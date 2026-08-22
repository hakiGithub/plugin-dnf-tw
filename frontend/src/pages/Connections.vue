<template>
  <div class="page">
    <el-card shadow="never" class="card">
      <template #header>
        <div class="header">
          <span>连接源总览</span>
          <el-button :loading="overviewLoading" @click="loadOverview">刷新</el-button>
        </div>
      </template>
      <el-table :data="overview" v-loading="overviewLoading" size="small">
        <el-table-column prop="name" label="名称" min-width="180" />
        <el-table-column label="类型" width="110">
          <template #default="{ row }">
            <el-tag size="small" :type="row.kind === 'instance' ? 'success' : 'info'">
              {{ row.kind === 'instance' ? '平台实例' : '连接档案' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="连接" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="row.connected ? 'success' : 'danger'">
              {{ row.connected ? '正常' : '失败' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="stat.userTotal" label="账号" width="80" />
        <el-table-column prop="stat.characTotal" label="角色" width="80" />
        <el-table-column prop="stat.ceraTotal" label="D币充值" width="100" />
        <el-table-column prop="stat.ceraPointTotal" label="D点充值" width="100" />
        <el-table-column prop="error" label="错误" min-width="200" show-overflow-tooltip />
      </el-table>
      <div v-if="!overviewLoading && !overview.length" class="empty-tip">
        暂无连接源：平台部署 dnf_tw 实例后自动出现；或在下方添加连接档案。
      </div>
    </el-card>

    <el-card shadow="never" class="card">
      <template #header>
        <div class="header">
          <span>连接档案（手动配置）</span>
          <el-button type="primary" @click="openCreate">新增档案</el-button>
        </div>
      </template>
      <el-table :data="profiles" v-loading="store.loading" size="small">
        <el-table-column prop="name" label="名称" min-width="140" />
        <el-table-column label="连接方式" width="90">
          <template #default="{ row }">
            {{ row.tunnelMode === 'direct' ? '直连' : 'SSH 隧道' }}
          </template>
        </el-table-column>
        <el-table-column prop="dbHost" label="数据库" min-width="140">
          <template #default="{ row }">{{ `${row.dbUser || '-'}@${row.dbHost || '-'}` }}</template>
        </el-table-column>
        <el-table-column label="关联实例" width="110">
          <template #default="{ row }">
            <span v-if="row.linkedInstanceId">{{ instanceName(row.linkedInstanceId) }}</span>
            <span v-else class="muted">未关联</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="240">
          <template #default="{ row }: any">
            <el-button size="small" :loading="testingKey === row.sourceKey" @click="onTest(row)">
              测试
            </el-button>
            <el-button size="small" @click="openEdit(row)">编辑</el-button>
            <el-button size="small" type="danger" @click="onDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="!store.loading && !profiles.length" class="empty-tip">
        还没有连接档案。数据库未直接暴露时，推荐 SSH 隧道模式。
      </div>
    </el-card>

    <el-dialog
      v-model="dialogVisible"
      :title="editingId ? '编辑档案' : '新增档案'"
      width="620px"
      destroy-on-close
    >
      <el-form :model="form" label-width="130px">
        <el-form-item label="名称" required>
          <el-input v-model="form.name" placeholder="如：台服一区" style="width: 300px" />
        </el-form-item>
        <el-form-item label="连接方式">
          <el-radio-group v-model="form.tunnelMode">
            <el-radio-button value="tunnel">SSH 隧道（推荐）</el-radio-button>
            <el-radio-button value="direct">直连</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="关联实例">
          <el-select
            v-model="form.linkedInstanceId"
            clearable
            placeholder="不关联（可选）"
            style="width: 300px"
          >
            <el-option
              v-for="inst in instanceItems"
              :key="inst.instanceId"
              :value="inst.instanceId!"
              :label="inst.name"
            />
          </el-select>
          <div class="form-tip">关联后该实例请求一律走本档案（接管自动解析）</div>
        </el-form-item>

        <el-divider content-position="left">数据库</el-divider>
        <el-form-item label="主机" required>
          <el-input v-model="form.dbHost" placeholder="127.0.0.1" style="width: 300px" />
        </el-form-item>
        <el-form-item label="端口" required>
          <el-input-number v-model="form.dbPort" :min="1" :max="65535" />
        </el-form-item>
        <el-form-item label="用户" required>
          <el-input v-model="form.dbUser" placeholder="root" style="width: 300px" />
        </el-form-item>
        <el-form-item :label="editingId ? '密码（留空不改）' : '密码'">
          <el-input
            v-model="form.dbPassword"
            type="password"
            show-password
            :placeholder="editingId && form.dbPasswordSet ? '已设置，留空保留' : ''"
            style="width: 300px"
          />
        </el-form-item>

        <template v-if="form.tunnelMode === 'tunnel'">
          <el-divider content-position="left">SSH（隧道跳板）</el-divider>
          <el-form-item label="SSH 主机" required>
            <el-input v-model="form.sshHost" placeholder="SSH 地址" style="width: 300px" />
          </el-form-item>
          <el-form-item label="SSH 端口">
            <el-input-number v-model="form.sshPort" :min="1" :max="65535" />
          </el-form-item>
          <el-form-item label="SSH 用户" required>
            <el-input v-model="form.sshUser" style="width: 300px" />
          </el-form-item>
          <el-form-item :label="editingId ? 'SSH 密码（留空不改）' : 'SSH 密码'">
            <el-input
              v-model="form.sshPassword"
              type="password"
              show-password
              :placeholder="editingId && form.sshPasswordSet ? '已设置，留空保留' : '与私钥至少一项'"
              style="width: 300px"
            />
          </el-form-item>
          <el-form-item :label="editingId ? '私钥（留空不改）' : '私钥'">
            <el-input
              v-model="form.sshPrivateKey"
              type="textarea"
              :rows="3"
              :placeholder="editingId && form.sshPrivateKeySet ? '已设置，留空保留' : '与密码至少一项'"
            />
          </el-form-item>
        </template>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createProfile,
  deleteProfile,
  getOverview,
  getProfile,
  testConnection,
  updateProfile,
  type OverviewItem,
  type ProfileSpec
} from '@/api'
import { useConnectionStore } from '@/stores/connection'

const store = useConnectionStore()

/** 档案行视图：由连接清单的 profile 项展开 */
interface ProfileRow {
  sourceKey: string
  profileId: string
  name: string
  tunnelMode: 'tunnel' | 'direct'
  linkedInstanceId?: number
  dbHost?: string
  dbUser?: string
}

// ---------- 总览 ----------

const overview = ref<OverviewItem[]>([])
const overviewLoading = ref(false)

async function loadOverview() {
  overviewLoading.value = true
  try {
    overview.value = await getOverview()
  } catch (e: any) {
    ElMessage.error(e.message || '总览加载失败')
  } finally {
    overviewLoading.value = false
  }
}

// ---------- 档案表 ----------

const instanceItems = computed(() => store.sources.filter(s => s.kind === 'instance'))
const profiles = computed<ProfileRow[]>(() =>
  store.sources
    .filter(s => s.kind === 'profile')
    .map(s => ({
      sourceKey: s.sourceKey,
      profileId: s.profileId!,
      name: s.name,
      tunnelMode: s.tunnelMode,
      linkedInstanceId: s.linkedInstanceId,
      dbHost: s.dbHost,
      dbUser: s.dbUser
    }))
)

function instanceName(instanceId?: number): string {
  return instanceItems.value.find(i => i.instanceId === instanceId)?.name || String(instanceId)
}

// ---------- 测试 / 删除 ----------

const testingKey = ref('')

async function onTest(row: ProfileRow) {
  testingKey.value = row.sourceKey
  try {
    const r = await testConnection({ kind: 'profile', profileId: row.profileId })
    r.connected ? ElMessage.success('连接正常') : ElMessage.error('连接失败，请检查配置')
    loadOverview()
  } catch (e: any) {
    ElMessage.error(e.message || '测试失败')
  } finally {
    testingKey.value = ''
  }
}

async function onDelete(row: ProfileRow) {
  try {
    await ElMessageBox.confirm(`确定删除档案「${row.name}」？`, '删除确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deleteProfile(row.profileId)
    ElMessage.success('已删除')
    await store.ensureLoaded(true)
    loadOverview()
  } catch (e: any) {
    ElMessage.error(e.message || '删除失败')
  }
}

// ---------- 新增 / 编辑 ----------

const dialogVisible = ref(false)
const saving = ref(false)
const editingId = ref<string | null>(null)

const form = reactive({
  name: '',
  tunnelMode: 'tunnel' as 'tunnel' | 'direct',
  linkedInstanceId: null as number | null,
  dbHost: '127.0.0.1',
  dbPort: 3306,
  dbUser: 'root',
  dbPassword: '',
  dbPasswordSet: false,
  sshHost: '',
  sshPort: 22,
  sshUser: '',
  sshPassword: '',
  sshPasswordSet: false,
  sshPrivateKey: '',
  sshPrivateKeySet: false
})

function openCreate() {
  editingId.value = null
  Object.assign(form, {
    name: '',
    tunnelMode: 'tunnel',
    linkedInstanceId: null,
    dbHost: '127.0.0.1',
    dbPort: 3306,
    dbUser: 'root',
    dbPassword: '',
    dbPasswordSet: false,
    sshHost: '',
    sshPort: 22,
    sshUser: '',
    sshPassword: '',
    sshPasswordSet: false,
    sshPrivateKey: '',
    sshPrivateKeySet: false
  })
  dialogVisible.value = true
}

async function openEdit(row: ProfileRow) {
  editingId.value = row.profileId
  try {
    // 档案明细（含脱敏 spec）从后端取
    const vo = await getProfile(row.profileId)
    const spec: ProfileSpec = vo.spec || {}
    Object.assign(form, {
      name: vo.name,
      tunnelMode: (spec.tunnelMode as 'tunnel' | 'direct') || 'tunnel',
      linkedInstanceId: spec.linkedInstanceId ?? null,
      dbHost: spec.dbHost || '127.0.0.1',
      dbPort: spec.dbPort ?? 3306,
      dbUser: spec.dbUser || '',
      dbPassword: '',
      dbPasswordSet: !!vo.dbPasswordSet,
      sshHost: spec.sshHost || '',
      sshPort: spec.sshPort ?? 22,
      sshUser: spec.sshUser || '',
      sshPassword: '',
      sshPasswordSet: !!vo.sshPasswordSet,
      sshPrivateKey: '',
      sshPrivateKeySet: !!vo.sshPrivateKeySet
    })
    dialogVisible.value = true
  } catch (e: any) {
    ElMessage.error(e.message || '档案加载失败')
  }
}

function validate(): string | null {
  if (!form.name.trim()) return '请填写名称'
  if (!form.dbPort || form.dbPort < 1 || form.dbPort > 65535) return '数据库端口不合法'
  if (!form.dbUser.trim()) return '请填写数据库用户'
  if (form.tunnelMode === 'tunnel') {
    if (!form.sshHost.trim()) return '隧道模式必须填写 SSH 主机'
    if (!form.sshUser.trim()) return '隧道模式必须填写 SSH 用户'
    if (!form.sshPassword && !form.sshPrivateKey
        && !(editingId.value && (form.sshPasswordSet || form.sshPrivateKeySet))) {
      return 'SSH 密码与私钥至少填写一项'
    }
  }
  return null
}

async function onSave() {
  const err = validate()
  if (err) {
    ElMessage.warning(err)
    return
  }
  const spec: ProfileSpec = {
    dbHost: form.dbHost.trim(),
    dbPort: form.dbPort,
    dbUser: form.dbUser.trim(),
    tunnelMode: form.tunnelMode,
    linkedInstanceId: form.linkedInstanceId ?? null,
    dbPassword: form.dbPassword || undefined,
    sshHost: form.tunnelMode === 'tunnel' ? form.sshHost.trim() : undefined,
    sshPort: form.tunnelMode === 'tunnel' ? form.sshPort : undefined,
    sshUser: form.tunnelMode === 'tunnel' ? form.sshUser.trim() : undefined,
    sshPassword: form.sshPassword || undefined,
    sshPrivateKey: form.sshPrivateKey || undefined
  }
  saving.value = true
  try {
    if (editingId.value) {
      await updateProfile(editingId.value, { name: form.name.trim(), spec })
    } else {
      await createProfile({ name: form.name.trim(), spec })
    }
    ElMessage.success('已保存')
    dialogVisible.value = false
    await store.ensureLoaded(true)
    loadOverview()
  } catch (e: any) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

onMounted(() => {
  store.ensureLoaded(true).catch(() => ElMessage.error('连接源清单加载失败'))
  loadOverview()
})
</script>

<style scoped lang="scss">
.page {
  padding: 16px;
}
.card {
  margin-bottom: 16px;
}
.header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.muted {
  color: var(--el-text-color-secondary);
}
.empty-tip {
  color: var(--el-text-color-secondary);
  font-size: 13px;
  padding: 12px 0 4px;
}
.form-tip {
  width: 100%;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.6;
}
</style>
