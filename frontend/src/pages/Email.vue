<template>
  <div class="page">
    <el-card shadow="never">
      <template #header>
        <div class="header">
          <span>GM 邮件发放</span>
          <div class="actions">
            <ConnectionSwitcher />
            <el-input v-model="uid" placeholder="UID" clearable class="uid-input" @keyup.enter="loadRoles" />
            <el-button :disabled="!source" @click="loadRoles">加载角色</el-button>
          </div>
        </div>
      </template>

      <el-form label-width="110px" class="email-form">
        <el-form-item label="收件角色">
          <el-select v-model="form.characNo" placeholder="先按 UID 加载角色" style="width: 320px">
            <el-option
              v-for="r in roles"
              :key="r.characNo"
              :value="r.characNo"
              :label="`${r.characName}（${r.characNo}，Lv.${r.lev}）`"
            />
          </el-select>
        </el-form-item>

        <el-form-item label="物品">
          <div class="item-row">
            <el-select
              v-model="form.code"
              filterable
              remote
              :remote-method="searchGold"
              :loading="goldLoading"
              placeholder="输入物品名搜索（首次会导入字典，稍慢）"
              style="width: 360px"
            >
              <el-option v-for="g in goldItems" :key="g.code" :value="g.code" :label="`${g.name}（${g.code}）`" />
            </el-select>
            <span class="field">数量</span>
            <el-input-number v-model="form.number" :min="1" />
          </div>
        </el-form-item>

        <el-form-item label="金币">
          <el-input-number v-model="form.gold" :min="0" />
        </el-form-item>

        <el-form-item label="装备等级">
          <el-input-number v-model="form.upgrade" :min="0" />
          <span class="field inline">锻造等级</span>
          <el-input-number v-model="form.seperateUpgrade" :min="0" />
        </el-form-item>

        <el-form-item label="异界属性">
          <el-switch v-model="form.isAmplify" />
          <template v-if="form.isAmplify">
            <span class="field inline">选项</span>
            <el-input-number v-model="form.amplifyOption" :min="0" />
            <span class="field inline">数值</span>
            <el-input-number v-model="form.amplifyValue" :min="0" />
          </template>
        </el-form-item>

        <el-form-item label="是否封装">
          <el-switch v-model="form.sealFlag" />
        </el-form-item>

        <el-form-item>
          <el-button type="primary" :disabled="!form.characNo" @click="onSend">发送邮件</el-button>
        </el-form-item>
      </el-form>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { getGoldList, getRolesByUid, sendEmail, type GoldItem, type RoleVO } from '@/api'
import { useConnectionStore } from '@/stores/connection'
import ConnectionSwitcher from '@/components/ConnectionSwitcher.vue'

const store = useConnectionStore()
/** 当前连接源（无源时仅展示切换器空态） */
const source = computed(() => store.activeSource)

const uid = ref('')
const roles = ref<RoleVO[]>([])
const goldItems = ref<GoldItem[]>([])
const goldLoading = ref(false)

const form = reactive({
  characNo: undefined as number | undefined,
  code: undefined as number | undefined,
  number: 1,
  gold: 0,
  upgrade: 0,
  seperateUpgrade: 0,
  isAmplify: false,
  amplifyOption: 0,
  amplifyValue: 0,
  sealFlag: false
})

async function loadRoles() {
  if (!source.value) {
    ElMessage.warning('请先选择连接源')
    return
  }
  const uidVal = Number(uid.value)
  if (!uid.value || !Number.isInteger(uidVal) || uidVal <= 0) {
    ElMessage.warning('请输入有效的 UID（正整数）')
    return
  }
  try {
    roles.value = await getRolesByUid(source.value, uidVal)
    if (!roles.value.length) ElMessage.info('该账号没有角色')
  } catch (e: any) {
    ElMessage.error(e.message || '加载角色失败')
  }
}

async function searchGold(name: string) {
  if (!source.value) return
  goldLoading.value = true
  try {
    const data = await getGoldList(source.value, { name, page: 1, size: 50 })
    goldItems.value = data.records
  } catch (e: any) {
    ElMessage.error(e.message || '搜索物品失败')
  } finally {
    goldLoading.value = false
  }
}

async function onSend() {
  if (!source.value) return
  if (form.code === undefined) {
    ElMessage.warning('请选择物品')
    return
  }
  try {
    await sendEmail(source.value, form.characNo!, form)
    ElMessage.success('邮件已发送（letter + postal）')
  } catch (e: any) {
    ElMessage.error(e.message || '发送失败')
  }
}

onMounted(async () => {
  await store.ensureLoaded().catch(() => { /* 切换器展示空态 */ })
  searchGold('')
})

// 切换连接源：物品字典与已加载角色随源失效
watch(() => store.activeSourceKey, () => {
  roles.value = []
  goldItems.value = []
  form.characNo = undefined
  searchGold('')
})
</script>

<style scoped lang="scss">
.page { padding: 16px; }
.uid-input { width: 140px; }
.header { display: flex; justify-content: space-between; align-items: center; }
.actions { display: flex; gap: 12px; align-items: center; }
.email-form { max-width: 720px; }
.item-row { display: flex; gap: 12px; align-items: center; }
.field { color: var(--el-text-color-secondary); font-size: 13px; }
.inline { margin: 0 4px 0 16px; }
</style>
