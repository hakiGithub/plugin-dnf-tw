<template>
  <div class="page">
    <div class="source-bar">
      <ConnectionSwitcher />
      <span v-if="source" class="source-name">当前：{{ store.activeItem?.name }}</span>
    </div>

    <el-row :gutter="16">
      <el-col :span="14">
        <el-card shadow="never">
          <template #header>
            <div class="header">
              <span>字典状态（dnf_gm_tool 库）</span>
              <el-button size="small" @click="loadStatus">刷新</el-button>
            </div>
          </template>
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item label="地下城">{{ fmt(status?.dungeons) }}</el-descriptions-item>
            <el-descriptions-item label="道具（stackables）">{{ fmt(status?.stackables) }}</el-descriptions-item>
            <el-descriptions-item label="装备（equipments）">{{ fmt(status?.equipments) }}</el-descriptions-item>
            <el-descriptions-item label="职业（job_tree）">{{ fmt(status?.job_tree) }}</el-descriptions-item>
            <el-descriptions-item label="任务（quests）">{{ fmt(status?.quests) }}</el-descriptions-item>
          </el-descriptions>
          <div class="tip">
            导入来源：实例源自动拉取容器 ./data/Script.pvf；档案源手动上传。导入为异步任务，历史见平台「任务中心」。
            字典服务于：邮件物品搜索、拍卖行白名单选择、道具型任务补偿、职业显示。
          </div>
        </el-card>
      </el-col>
      <el-col :span="10">
        <el-card shadow="never">
          <template #header>导入</template>
          <el-button type="primary" :disabled="!isInstance" @click="onImportFromInstance">
            从实例拉取并导入
          </el-button>
          <el-upload
            :show-file-list="false"
            :before-upload="onUpload"
            accept=".pvf"
            style="margin-top: 12px; display: inline-block"
          >
            <el-button>手动上传 Script.pvf</el-button>
          </el-upload>
          <div v-if="taskId" class="tip">
            已提交任务 {{ taskId }}，进度与日志见平台「任务中心 → 任务详情」
          </div>
        </el-card>
      </el-col>
    </el-row>

    <el-card shadow="never" class="search-card">
      <template #header>
        <div class="header">
          <span>物品搜索（装备 + 道具，测试字典用）</span>
          <el-input v-model="keyword" placeholder="名称关键字" clearable style="width: 220px" @keyup.enter="search" />
          <el-button type="primary" :disabled="!source" @click="search">搜索</el-button>
        </div>
      </template>
      <div class="search-bar">
        <el-radio-group v-model="searchKind" size="small">
          <el-radio-button value="stackable">道具（{{ fmt(status?.stackables) }}）</el-radio-button>
          <el-radio-button value="equipment">装备（{{ fmt(status?.equipments) }}）</el-radio-button>
        </el-radio-group>
        <el-pagination
          class="pager"
          layout="total, prev, pager, next, jumper"
          :total="total"
          :page-size="size"
          :current-page="page"
          @current-change="(p: number) => { page = p; search() }"
        />
      </div>
      <el-table :data="items" v-loading="searching" size="small">
        <el-table-column prop="itemId" label="ItemID" width="110" />
        <el-table-column prop="name" label="名称" />
        <el-table-column prop="kind" label="类别" width="100">
          <template #default="{ row }">{{ row.kind === 'equipment' ? '装备' : '道具' }}</template>
        </el-table-column>
        <el-table-column v-if="isInstance" label="操作" width="130">
          <template #default="{ row }: any">
            <el-button size="small" type="primary" @click="addToAuction(row)">加入拍卖行</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { useRouter } from 'vue-router'
import { useConnectionStore } from '@/stores/connection'
import ConnectionSwitcher from '@/components/ConnectionSwitcher.vue'
import { getPvfItemsPage, getPvfStatus, importPvfFromInstance, uploadPvf, type DictItem, type DictStatus } from '@/api'

const store = useConnectionStore()
const router = useRouter()
const source = computed(() => store.activeSource)
const isInstance = computed(() => source.value?.kind === 'instance')

/** 字典条目 → 拍卖行白名单编辑（经 sessionStorage 传递，Auction 页打开编辑框并回填） */
function addToAuction(row: DictItem) {
  sessionStorage.setItem('dnf_tw.auction_draft',
    JSON.stringify({ itemId: row.itemId, cname: row.name, kind: row.kind }))
  router.push('/auction')
}

const status = ref<DictStatus | null>(null)
const taskId = ref('')
const keyword = ref('')
const searchKind = ref<'stackable' | 'equipment'>('stackable')
const page = ref(1)
const size = 20
const total = ref(0)
const items = ref<DictItem[]>([])
const searching = ref(false)

function fmt(v?: number) {
  if (v == null) return '-'
  return v < 0 ? '未建表' : String(v)
}

async function loadStatus() {
  if (!source.value) return
  try {
    status.value = await getPvfStatus(source.value)
  } catch (e: any) {
    ElMessage.error(e.message || '加载状态失败')
  }
}

async function search() {
  if (!source.value) {
    ElMessage.warning('请先选择连接源')
    return
  }
  searching.value = true
  try {
    const data = await getPvfItemsPage(source.value, {
      keyword: keyword.value, kind: searchKind.value, page: page.value, size
    })
    items.value = data.records
    total.value = data.total
  } catch (e: any) {
    ElMessage.error(e.message || '搜索失败（字典可能未导入）')
  } finally {
    searching.value = false
  }
}

async function onImportFromInstance() {
  if (!isInstance.value || !source.value?.instanceId) {
    ElMessage.warning('仅实例源支持自动拉取')
    return
  }
  try {
    const r = await importPvfFromInstance(source.value.instanceId)
    taskId.value = r.taskId
    ElMessage.success('已提交导入任务，见任务中心')
  } catch (e: any) {
    ElMessage.error(e.message || '提交失败')
  }
}

async function onUpload(file: File) {
  if (!source.value) {
    ElMessage.warning('请先选择连接源')
    return false
  }
  try {
    const r = await uploadPvf(source.value, file)
    taskId.value = r.taskId
    ElMessage.success('已提交导入任务，见任务中心')
  } catch (e: any) {
    ElMessage.error(e.message || '上传失败')
  }
  return false // 阻止 el-upload 默认行为
}

onMounted(async () => {
  await store.ensureLoaded().catch(() => { })
  loadStatus()
  search()
})

watch(() => store.activeSourceKey, () => {
  status.value = null
  items.value = []
  total.value = 0
  page.value = 1
  loadStatus()
  search()
})

watch(searchKind, () => {
  page.value = 1
  search()
})
</script>

<style scoped lang="scss">
.page { padding: 16px; }
.source-bar { display: flex; align-items: center; gap: 12px; margin-bottom: 12px; }
.source-name { color: var(--el-text-color-secondary); font-size: 13px; }
.header { display: flex; align-items: center; gap: 12px; }
.tip { margin-top: 10px; color: var(--el-text-color-secondary); font-size: 12px; line-height: 1.6; }
.search-card { margin-top: 16px; }
.search-bar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 10px; }
.pager { justify-content: flex-end; }
</style>
