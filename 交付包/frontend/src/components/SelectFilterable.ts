import { defineComponent, h, type Component } from 'vue'
import { ElSelect } from 'element-plus'

/**
 * 全局 el-select 包装：
 * 1) 默认开启 filterable，下拉里可直接输入关键字模糊筛选；显式 :filterable="false" 保持关闭。
 * 2) 下拉面板固定在触发框正下方展开，不做左右翻转。
 *    Element Plus 默认 fallback 链里带 right / left，控件贴着屏幕右侧或所在容器太窄时会「侧着弹出来」，
 *    这里把备选方向收敛为「下方 → 上方」两档，保证全系统视觉一致。
 * 只在 main.ts 里以 ElSelect 名称覆盖注册，业务模板仍写 <el-select>。
 */
const FALLBACK_PLACEMENTS = ['bottom-start', 'top-start', 'bottom-end', 'top-end']

export default defineComponent({
  name: 'ElSelect',
  inheritAttrs: false,
  setup(_, { attrs, slots }) {
    // 透传的 attrs 类型比 ElSelect 的 props 更宽（如 popperClass 允许 undefined），
    // 这里统一按组件类型渲染，避免 h() 的重载推断报错。
    const Select = ElSelect as unknown as Component
    return () =>
      h(
        Select,
        {
          ...attrs,
          // 默认开启模糊搜索；显式 false 时尊重调用方
          filterable: attrs.filterable !== false,
          // 下拉固定朝下展开；调用方显式指定时以调用方为准
          placement: attrs.placement || 'bottom-start',
          fallbackPlacements: attrs.fallbackPlacements || FALLBACK_PLACEMENTS
        },
        slots
      )
  }
})
