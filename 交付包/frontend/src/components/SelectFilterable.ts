import { defineComponent, h } from 'vue'
import { ElSelect } from 'element-plus'

/**
 * 全局 el-select 包装：默认开启 filterable，下拉里可直接输入关键字模糊筛选。
 * 显式传 :filterable="false" 时保持关闭，避免个别场景被强制改成可搜索。
 * 只在 main.ts 里以 ElSelect 名称覆盖注册，业务模板仍写 <el-select>。
 */
export default defineComponent({
  name: 'ElSelect',
  inheritAttrs: false,
  setup(_, { attrs, slots }) {
    return () =>
      h(
        ElSelect,
        {
          ...attrs,
          // 默认开启模糊搜索；显式 false 时尊重调用方
          filterable: attrs.filterable !== false
        },
        slots
      )
  }
})
