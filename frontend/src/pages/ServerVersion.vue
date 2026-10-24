<template>
  <div class="page">
    <div class="source-bar">
      <ConnectionSwitcher />
      <span v-if="source" class="source-name">当前：{{ store.activeItem?.name }}</span>
      <el-tag v-if="source && !isInstance" type="warning" size="small">
        版本替换仅支持实例连接源
      </el-tag>
    </div>

    <template v-if="isInstance && instanceId">
      <el-card shadow="never">
        <template #header>
          <div class="header">
            <span>版本包上传与预检</span>
            <div class="actions">
              <el-button size="small" :icon="Refresh" @click="loadHistory">刷新历史</el-button>
              <el-button size="small" :icon="Setting" @click="openConfig">路径配置</el-button>
            </div>
          </div>
        </template>
        <el-upload
          drag
          :show-file-list="false"
          accept=".zip"
          :before-upload="onInspect"
          class="upload"
        >
          <el-icon class="upload-icon"><UploadFilled /></el-icon>
          <div>拖入 ZIP 版本包，或点击选择</div>
          <div class="tip">包内必须有 manifest.json；仅实例源支持执行</div>
        </el-upload>

        <template v-if="inspection">
          <div class="inspect-head">
            <strong>{{ inspection.name }}</strong>
            <span class="mono">{{ inspection.version || '未声明版本' }}</span>
            <el-tag v-if="inspection.checksStartupScript" type="warning" size="small">
              将检查启动脚本
            </el-tag>
            <el-tag v-else size="small">不修改启动脚本</el-tag>
            <el-tag v-if="!inspection.modeCommandConfigured" type="warning" size="small">
              未配置权限命令
            </el-tag>
          </div>
          <el-table :data="inspection.files" size="small" table-layout="fixed">
            <el-table-column prop="category" label="类别" width="130" />
            <el-table-column prop="sourcePath" label="包内路径" min-width="220" show-overflow-tooltip />
            <el-table-column prop="targetPath" label="实例目标路径" min-width="180" show-overflow-tooltip />
            <el-table-column prop="sha256" label="SHA-256" min-width="260" show-overflow-tooltip />
          </el-table>
          <div class="confirm-bar">
            <el-alert
              type="warning"
              :closable="false"
              title="执行会停止实例、覆盖文件并重新启动。失败不会自动回滚。"
            />
            <el-button type="danger" :loading="applying" :disabled="!pendingFile" @click="onApply">
              停止实例并应用版本
            </el-button>
          </div>
        </template>
      </el-card>

      <el-card shadow="never" class="history-card">
        <template #header>
          <div class="header">
            <span>版本替换历史</span>
            <span class="tip-inline">最近 200 条</span>
          </div>
        </template>
        <el-table :data="history" size="small" table-layout="fixed" v-loading="loadingHistory">
          <el-table-column prop="packageName" label="版本包" min-width="150" show-overflow-tooltip />
          <el-table-column prop="packageVersion" label="版本" width="120" show-overflow-tooltip />
          <el-table-column label="状态" width="100">
            <template #default="{ row }: any">
              <el-tag :type="statusType(row.status)" size="small">{{ row.status }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="文件数" width="80">
            <template #default="{ row }: any">{{ row.files?.length || 0 }}</template>
          </el-table-column>
          <el-table-column label="任务" min-width="160" show-overflow-tooltip>
            <template #default="{ row }: any"><span class="mono">{{ row.taskId }}</span></template>
          </el-table-column>
          <el-table-column label="时间" width="180">
            <template #default="{ row }: any">{{ formatTime(row.startedAt) }}</template>
          </el-table-column>
          <el-table-column prop="error" label="失败原因" min-width="180" show-overflow-tooltip />
        </el-table>
      </el-card>
    </template>

    <el-card v-else shadow="never">
      <el-empty description="请选择实例类型的连接源后使用版本管理" />
    </el-card>

    <el-dialog v-model="configVisible" title="实例路径与限制" width="720px">
      <el-form label-width="160px">
        <el-form-item label="Script.pvf"><el-input v-model="configForm.pvfPath" /></el-form-item>
        <el-form-item label="df_game_r"><el-input v-model="configForm.gameBinaryPath" /></el-form-item>
        <el-form-item label="DP2 目录"><el-input v-model="configForm.dp2Directory" /></el-form-item>
        <el-form-item label="启动脚本"><el-input v-model="configForm.startupScriptPath" /></el-form-item>
        <el-form-item label="私钥"><el-input v-model="configForm.privateKeyPath" /></el-form-item>
        <el-form-item label="公钥"><el-input v-model="configForm.publicKeyPath" /></el-form-item>
        <el-form-item label="权限命令模板">
          <el-input
            v-model="configForm.modeCommandTemplate"
            placeholder="例如 chmod {mode} {path}"
          />
          <div class="tip">可用占位符：{mode}、{path}。留空则不尝试修改权限。</div>
        </el-form-item>
        <el-form-item label="ZIP 条目上限">
          <el-input-number v-model="configForm.maxEntries" :min="1" :max="100000" />
        </el-form-item>
        <el-form-item label="单文件解压上限">
          <el-input-number v-model="configForm.maxEntryBytes" :min="1" :max="4294967296" />
          <span class="tip-inline">字节</span>
        </el-form-item>
        <el-form-item label="总解压上限">
          <el-input-number v-model="configForm.maxTotalBytes" :min="1" :max="17179869184" />
          <span class="tip-inline">字节</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="configVisible = false">取消</el-button>
        <el-button type="primary" :loading="savingConfig" @click="onSaveConfig">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh, Setting, UploadFilled } from '@element-plus/icons-vue'
import ConnectionSwitcher from '@/components/ConnectionSwitcher.vue'
import { useConnectionStore } from '@/stores/connection'
import {
  applyServerVersionPackage,
  getServerVersionConfig,
  getServerVersionHistory,
  inspectServerVersionPackage,
  saveServerVersionConfig,
  type ServerVersionConfig,
  type ServerVersionHistory,
  type ServerVersionInspection
} from '@/api'

const store = useConnectionStore()
const source = computed(() => store.activeSource)
const isInstance = computed(() => source.value?.kind === 'instance')
const instanceId = computed(() => source.value?.instanceId)

const inspection = ref<ServerVersionInspection | null>(null)
const pendingFile = ref<File | null>(null)
const history = ref<ServerVersionHistory[]>([])
const loadingHistory = ref(false)
const applying = ref(false)
const inspecting = ref(false)
const configVisible = ref(false)
const savingConfig = ref(false)

const configForm = reactive<ServerVersionConfig>({
  pvfPath: 'Script.pvf',
  gameBinaryPath: 'df_game_r',
  dp2Directory: 'dp/',
  startupScriptPath: 'run/start_game.sh',
  privateKeyPath: 'privatekey.pem',
  publicKeyPath: 'publickey.pem',
  modeCommandTemplate: 'chmod {mode} {path}',
  maxEntries: 5000,
  maxEntryBytes: 512 * 1024 * 1024,
  maxTotalBytes: 2 * 1024 * 1024 * 1024
})

async function onInspect(file: File) {
  if (!instanceId.value) return false
  inspecting.value = true
  try {
    inspection.value = await inspectServerVersionPackage(instanceId.value, file)
    pendingFile.value = file
    ElMessage.success('版本包预检通过')
  } catch (e) {
    inspection.value = null
    pendingFile.value = null
    ElMessage.error(errorMessage(e, '版本包预检失败'))
  } finally {
    inspecting.value = false
  }
  return false
}

async function onApply() {
  if (!instanceId.value || !pendingFile.value) return
  try {
    await ElMessageBox.confirm(
      '将停止实例、覆盖版本文件并重新启动。失败不会自动回滚，确认继续？',
      '应用服务端版本',
      { type: 'warning', confirmButtonText: '确认执行' }
    )
    applying.value = true
    const { taskId } = await applyServerVersionPackage(instanceId.value, pendingFile.value)
    ElMessage.success(`已提交任务 ${taskId}，可在任务中心查看进度`)
    await loadHistory()
  } catch (e) {
    if (e !== 'cancel') ElMessage.error(errorMessage(e, '提交失败'))
  } finally {
    applying.value = false
  }
}

async function loadHistory() {
  if (!instanceId.value) return
  loadingHistory.value = true
  try {
    history.value = await getServerVersionHistory(instanceId.value)
  } catch (e) {
    ElMessage.error(errorMessage(e, '加载历史失败'))
  } finally {
    loadingHistory.value = false
  }
}

async function openConfig() {
  if (!instanceId.value) return
  try {
    const saved = await getServerVersionConfig(instanceId.value)
    Object.assign(configForm, saved)
    configVisible.value = true
  } catch (e) {
    ElMessage.error(errorMessage(e, '加载配置失败'))
  }
}

async function onSaveConfig() {
  if (!instanceId.value) return
  savingConfig.value = true
  try {
    await saveServerVersionConfig(instanceId.value, configForm)
    ElMessage.success('配置已保存')
    configVisible.value = false
  } catch (e) {
    ElMessage.error(errorMessage(e, '保存失败'))
  } finally {
    savingConfig.value = false
  }
}

function statusType(status: string) {
  if (status === 'SUCCEEDED') return 'success'
  if (status === 'FAILED') return 'danger'
  if (status === 'RUNNING') return 'warning'
  return 'info'
}

function formatTime(value?: number) {
  return value ? new Date(value).toLocaleString() : '-'
}

function errorMessage(error: unknown, fallback: string) {
  if (error instanceof Error && error.message) return error.message
  if (typeof error === 'string' && error) return error
  return fallback
}

function reset() {
  inspection.value = null
  pendingFile.value = null
  history.value = []
}

onMounted(async () => {
  await store.ensureLoaded().catch(() => {})
  if (isInstance.value && instanceId.value) {
    loadHistory()
  }
})

watch(() => store.activeSourceKey, () => {
  reset()
  if (isInstance.value && instanceId.value) loadHistory()
})
</script>

<style scoped lang="scss">
.page { padding: 16px; }
.source-bar { display: flex; align-items: center; gap: 12px; margin-bottom: 12px; }
.source-name { color: var(--el-text-color-secondary); font-size: 13px; }
.header { display: flex; justify-content: space-between; align-items: center; }
.actions { display: flex; gap: 8px; }
.upload { width: 100%; }
.upload-icon { font-size: 32px; color: var(--el-color-primary); }
.inspect-head { display: flex; align-items: center; gap: 10px; margin: 16px 0 10px; }
.mono { font-family: ui-monospace, SFMono-Regular, Consolas, monospace; font-size: 12px; }
.tip { margin-top: 8px; color: var(--el-text-color-secondary); font-size: 12px; }
.tip-inline { color: var(--el-text-color-secondary); font-size: 12px; }
.confirm-bar { display: flex; justify-content: space-between; align-items: center; gap: 16px; margin-top: 16px; }
.confirm-bar .el-alert { flex: 1; }
.history-card { margin-top: 16px; }
</style>
