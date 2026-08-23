/**
 * Wujie 嵌入模式下 Element Plus 弹层（popper）的几何修正。
 *
 * 现象：Element Plus 的 popper 定位在 Wujie 沙箱下计算错误
 * （offsetParent 跨 shadow 解析 + iframe window 尺寸不可用），
 * 弹层会漂移到错误位置（叠进结果表格 / 视口左下角）。
 *
 * 方案：不改 popper 配置（改 strategy/modifiers 在沙箱下会破坏
 * 弹层开关），把可见弹层改为 position:fixed 并贴合到锚点正下方。
 *
 * 反漂移（二次覆写问题）：EP 的 popper 在打开后仍会异步 update
 * （过渡结束 / ResizeObserver），用错误坐标覆写 style —— 首次钉住
 * 后用 MutationObserver 监听该弹层的 style/class 变化，一旦被外部
 * 改动立即重新钉回，保证我们的定位拥有最终决定权（写入后样式与
 * 期望一致即停止，不会无限循环）。
 *
 * 覆盖两类组件（l4d2 方案扩展）：
 *   - el-select：以 aria-expanded="true" 的输入框所属 .el-select 为锚
 *   - el-dropdown：capture 阶段记录最近点击的 .el-dropdown 触发器为锚，
 *     对可见的 .el-dropdown__popper / 含 .el-dropdown-menu 的 .el-popper 修正；
 *     弹层为点击后懒创建，点击后按递减频率重试捕获
 */
export function installWujieSelectPopperFix(): () => void {
  if (!window.__POWERED_BY_WUJIE__) {
    return () => {}
  }

  const GAP = 12
  /** 弹层 → 锚点元素 */
  const anchorOf = new WeakMap<HTMLElement, HTMLElement>()
  /** 已挂观察器的弹层 */
  const observed = new WeakSet<HTMLElement>()

  function enforce(popper: HTMLElement) {
    const anchor = anchorOf.get(popper)
    if (!anchor || !document.contains(anchor)) return
    if (getComputedStyle(popper).display === 'none') return
    const rect = anchor.getBoundingClientRect()
    const wantTop = `${Math.round(rect.bottom + GAP)}px`
    const wantLeft = `${Math.round(rect.left)}px`
    // 注意不能用 style.inset 判断：简写属性在单独设置 top 后返回
    // "100px auto auto auto"，守卫恒假会导致观察器无限重写（页面卡死）
    if (
      popper.style.position === 'fixed' &&
      popper.style.transform === 'none' &&
      popper.style.top === wantTop &&
      popper.style.left === wantLeft &&
      popper.style.right === 'auto' &&
      popper.style.bottom === 'auto'
    ) {
      return // 已钉住且未被外部改动
    }
    popper.style.position = 'fixed'
    popper.style.right = 'auto'
    popper.style.bottom = 'auto'
    popper.style.transform = 'none'
    popper.style.top = wantTop
    popper.style.left = wantLeft
    popper.dataset.wujieFixed = '1'
  }

  function pin(popper: HTMLElement, anchor: HTMLElement) {
    anchorOf.set(popper, anchor)
    if (!observed.has(popper)) {
      observed.add(popper)
      new MutationObserver(() => enforce(popper)).observe(popper, {
        attributes: true,
        attributeFilter: ['style', 'class']
      })
    }
    enforce(popper)
  }

  const correctSelect = () => {
    const inputs = Array.from(
      document.querySelectorAll<HTMLElement>('.el-select input[aria-expanded="true"]')
    )
    if (!inputs.length) return
    const poppers = Array.from(
      document.querySelectorAll<HTMLElement>('.el-select__popper')
    ).filter((p) => getComputedStyle(p).display !== 'none')
    if (!poppers.length) return

    for (const input of inputs) {
      const sel = input.closest('.el-select') as HTMLElement | null
      if (!sel) continue
      const popper = poppers.length === 1 ? poppers[0] : poppers.find((p) => !p.dataset.wujieFixed)
      if (popper) pin(popper, sel)
    }
  }

  /** 最近一次点击命中的 dropdown 触发器（popper 自身不保留锚引用，需外部记录） */
  let lastDropdownTrigger: HTMLElement | null = null

  const correctDropdown = () => {
    // EP 2.x 弹层类名为 .el-dropdown__popper；部分版本为通用 .el-popper 包 .el-dropdown-menu
    const candidates = Array.from(
      document.querySelectorAll<HTMLElement>('.el-dropdown__popper, .el-popper')
    )
    const poppers = candidates.filter((p) => {
      if (getComputedStyle(p).display === 'none') return false
      return p.classList.contains('el-dropdown__popper')
          || Boolean(p.querySelector('.el-dropdown-menu'))
    })
    if (!poppers.length) return false
    // 锚点：最近点击的触发器；找不到时退到第一个 .el-dropdown
    let anchor = lastDropdownTrigger
    if (!anchor || !document.contains(anchor)) {
      anchor = document.querySelector<HTMLElement>('.el-dropdown')
    }
    if (!anchor) return false
    for (const popper of poppers) {
      pin(popper, anchor)
    }
    return true
  }

  const correct = () => {
    correctSelect()
    correctDropdown()
  }

  const schedule = () => {
    requestAnimationFrame(() => requestAnimationFrame(correct))
  }

  const onClick = (e: Event) => {
    const target = e.target as HTMLElement | null
    lastDropdownTrigger = target?.closest?.('.el-dropdown') || lastDropdownTrigger
    schedule()
    // el-dropdown 弹层是点击后懒创建的（带过渡动画），双 rAF 时往往仍不可见；
    // 递减频率重试直至捕获到可见弹层（最多约 1s）
    retryDropdownFix(6)
  }

  const retryDropdownFix = (attempts: number) => {
    setTimeout(() => {
      if (correctDropdown()) return
      if (attempts > 0) retryDropdownFix(attempts - 1)
    }, 80)
  }

  document.addEventListener('click', onClick, true)
  window.addEventListener('scroll', schedule, true)
  window.addEventListener('resize', schedule, true)

  return () => {
    document.removeEventListener('click', onClick, true)
    window.removeEventListener('scroll', schedule, true)
    window.removeEventListener('resize', schedule, true)
  }
}
