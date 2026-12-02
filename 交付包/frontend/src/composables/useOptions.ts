import { computed, ref, watch, type Ref } from 'vue'
import { warehouseApi } from '@/api/warehouse'
import { zoneApi } from '@/api/zone'
import { shelfApi } from '@/api/shelf'
import type { ShelfOption, Zone } from '@/types/domain'
import type { Warehouse } from '@/types/warehouse'

/**
 * 级联下拉：仓库 → 库区 → 货架。
 * 三个 hook 都在 onMounted 之外调用也可用，缺省立即加载，避免页面各自写重复逻辑。
 * 单仓部署：仓库不再切换，页面直接用 currentWarehouse 作为当前仓库。
 */
export function useWarehouses() {
  const warehouses = ref<Warehouse[]>([])
  async function loadWarehouses() {
    try {
      const data = await warehouseApi.page({ page: 1, size: 200 })
      warehouses.value = data.records
    } catch {
      warehouses.value = []
    }
  }
  void loadWarehouses()

  /**
   * 当前部署对应的仓库，取数规则与后端 WarehouseResolver 一致：
   * 启用状态优先、按编码升序取第一条。
   */
  const currentWarehouse = computed<Warehouse | undefined>(() => {
    const list = [...warehouses.value].sort((a, b) => a.code.localeCompare(b.code))
    return list.find((w) => w.status === '启用') || list[0]
  })

  /** 当前仓库展示文案，如「WH-01 平顶山主仓」 */
  const currentWarehouseText = computed(() =>
    currentWarehouse.value ? `${currentWarehouse.value.code} ${currentWarehouse.value.name}` : '未维护仓库'
  )

  return { warehouses, loadWarehouses, currentWarehouse, currentWarehouseText }
}

/** 库区下拉：仓库变化时自动重载（空仓库 = 全部库区） */
export function useZones(warehouseCode: Ref<string | undefined>) {
  const zones = ref<Zone[]>([])
  async function loadZones() {
    try {
      zones.value = await zoneApi.options(warehouseCode.value || undefined)
    } catch {
      zones.value = []
    }
  }
  watch(warehouseCode, loadZones, { immediate: true })
  return { zones, loadZones }
}

/** 货架下拉：库区变化时自动重载（空库区 = 全部货架） */
export function useShelves(zoneCode: Ref<string | undefined>) {
  const shelves = ref<ShelfOption[]>([])
  async function loadShelves() {
    try {
      shelves.value = await shelfApi.options(zoneCode.value || undefined)
    } catch {
      shelves.value = []
    }
  }
  watch(zoneCode, loadShelves, { immediate: true })
  return { shelves, loadShelves }
}
