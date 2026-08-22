/**
 * 连接上下文 store（ADR-0003 多实例连接模型）。
 *
 * 维护"当前操作的连接源"（实例 / 连接档案），业务页面经 sourcePath 把它
 * 拼进 API 路径（/instances/{id} 或 /profiles/{id}）。选择持久化到
 * localStorage，切换来源时页面按 activeSourceKey watch 重载。
 */
import { defineStore } from 'pinia'
import { computed, ref, watch } from 'vue'
import { getConnections, toItemSource, type ConnectionItem, type ConnectionSource } from '@/api'

const STORAGE_KEY = 'dnf_tw.active_source'

export const useConnectionStore = defineStore('dnf-tw-connection', () => {
  /** 连接源清单（实例 + 档案） */
  const sources = ref<ConnectionItem[]>([])
  const loaded = ref(false)
  const loading = ref(false)
  /** 当前激活源（sourceKey：instance:N / profile:N） */
  const activeSourceKey = ref<string | null>(null)

  const activeItem = computed<ConnectionItem | null>(
    () => sources.value.find(s => s.sourceKey === activeSourceKey.value) || null
  )

  /** 业务 API 用的源引用（页面保证非空时使用） */
  const activeSource = computed<ConnectionSource | null>(() => {
    const item = activeItem.value
    return item ? toItemSource(item) : null
  })

  function persistActive() {
    try {
      if (activeSourceKey.value) {
        localStorage.setItem(STORAGE_KEY, activeSourceKey.value)
      } else {
        localStorage.removeItem(STORAGE_KEY)
      }
    } catch { /* ignore */ }
  }

  function restoreActive() {
    try {
      const saved = localStorage.getItem(STORAGE_KEY)
      if (saved && sources.value.some(s => s.sourceKey === saved)) {
        activeSourceKey.value = saved
        return
      }
    } catch { /* ignore */ }
    // 无有效持久化：默认选第一个实例，其次第一个档案
    const first = sources.value.find(s => s.kind === 'instance') || sources.value[0]
    activeSourceKey.value = first ? first.sourceKey : null
  }

  /** 加载连接源清单（幂等；强制刷新传 true，Connections 页保存后调用） */
  async function ensureLoaded(force = false) {
    if (loaded.value && !force) return
    loading.value = true
    try {
      sources.value = await getConnections()
      // 列表变化后校正激活源：仍在清单则保留，否则重新恢复默认
      if (!activeSourceKey.value || !sources.value.some(s => s.sourceKey === activeSourceKey.value)) {
        restoreActive()
      }
      loaded.value = true
    } finally {
      loading.value = false
    }
  }

  function setActive(sourceKey: string) {
    activeSourceKey.value = sourceKey
    persistActive()
  }

  /** sourceKey → 展示名（日志过滤等场景） */
  function nameOf(sourceKey?: string | null): string {
    if (!sourceKey) return ''
    const item = sources.value.find(s => s.sourceKey === sourceKey)
    return item ? item.name : sourceKey
  }

  // 激活源被外部删除（档案删除后刷新清单）时兜底换源
  watch(sources, () => {
    if (activeSourceKey.value && !sources.value.some(s => s.sourceKey === activeSourceKey.value)) {
      restoreActive()
      persistActive()
    }
  })

  return {
    sources,
    loaded,
    loading,
    activeSourceKey,
    activeItem,
    activeSource,
    ensureLoaded,
    setActive,
    nameOf
  }
})
