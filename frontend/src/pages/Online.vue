<template>
  <div class="page">
    <el-card shadow="never">
      <template #header>
        <div class="header">
          <span>在线玩家监控</span>
          <div class="actions">
            <ConnectionSwitcher />
            <el-input v-model="filter.accountName" placeholder="账号名" clearable style="width: 140px" @keyup.enter="load" />
            <el-input v-model="filter.characName" placeholder="角色名" clearable style="width: 140px" @keyup.enter="load" />
            <el-checkbox v-model="filter.onlyOnline">仅在线</el-checkbox>
            <el-button type="primary" :disabled="!source" @click="load(true)">查询</el-button>
          </div>
        </div>
      </template>

      <el-table :data="records" v-loading="loading" size="small">
        <el-table-column prop="uid" label="UID" width="80" />
        <el-table-column prop="accountName" label="账号" />
        <el-table-column prop="characNo" label="角色编号" width="90" />
        <el-table-column prop="characName" label="角色名" />
        <el-table-column prop="lev" label="等级" width="70" />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.online ? 'success' : 'info'" size="small">{{ row.online ? '在线' : '离线' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="lastPlayTime" label="最后游玩" width="180" />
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
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { useConnectionStore } from '@/stores/connection'
import ConnectionSwitcher from '@/components/ConnectionSwitcher.vue'
import { getOnlineList, type OnlineVO } from '@/api'

const store = useConnectionStore()
const source = computed(() => store.activeSource)

const loading = ref(false)
const records = ref<OnlineVO[]>([])
const total = ref(0)
const filter = reactive({ accountName: '', characName: '', onlyOnline: true, page: 1, size: 20 })

async function load(manual = false) {
  if (!source.value) {
    // 自动加载（页面打开/切换连接源）时静默跳过；手动点查询才提示
    if (manual) ElMessage.warning('请先选择连接源')
    return
  }
  loading.value = true
  try {
    const data = await getOnlineList(source.value, { ...filter })
    records.value = data.records
    total.value = data.total
  } catch (e: any) {
    ElMessage.error(e.message || '加载失败')
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  // 先恢复持久化的连接源（含默认选中第一个实例），避免"先弹提示再二次选择"
  await store.ensureLoaded().catch(() => { /* 切换器展示空态 */ })
  load()
})

watch(() => store.activeSourceKey, () => {
  filter.page = 1
  load()
})
</script>

<style scoped lang="scss">
.page { padding: 16px; }
.header { display: flex; justify-content: space-between; align-items: center; }
.actions { display: flex; gap: 12px; align-items: center; }
.pager { margin-top: 12px; justify-content: flex-end; }
</style>
