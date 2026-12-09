/** 与后端 WarehouseVO 对齐 */
export interface Warehouse {
  code: string
  name: string
  /** 所属组织已停用录入，仅保留历史值 */
  org?: string
  city?: string
  address?: string
  remark?: string
  status: '启用' | '停用'
  operator?: string
  updatedAt?: string
  /** 启用中的库区数：停用前置校验用 */
  activeZoneCount?: number
  /** 关联规模：仓库 → 库区 → 货架 → 库位 */
  zoneCount?: number
  shelfCount?: number
  locationCount?: number
}

export interface WarehouseQuery {
  keyword?: string
  status?: string
  page: number
  size: number
}

export interface WarehouseSaveReq {
  code?: string
  name: string
  /** 不再录入，保留字段兼容 */
  org?: string
  city?: string
  address?: string
  status?: '启用' | '停用'
  remark?: string
}

export interface PageResult<T> {
  total: number
  page: number
  size: number
  records: T[]
}
