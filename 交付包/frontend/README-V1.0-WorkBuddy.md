# frontend · 前端工程说明

> **维护归属**：本目录的代码由 CodeBuddy 维护，原型侧不再直接改动。
> 原型变化请走 `工具/diff_contract.py` 生成变更单后交给 CodeBuddy，不要手工同步代码。

Vite 5 + Vue 3.5 + TypeScript + Element Plus ｜ 本轮只开发 **仓库管理** 一个界面，其余页面用占位承接。

## 一、怎么跑

```bash
cd frontend
npm install            # 首次需要
npm run dev            # http://localhost:5173
```

后端需先启动在 `http://localhost:8080`（`/api` 已配代理，无跨域）。

## 二、目录

```
src/
├── api/
│   ├── http.ts              // axios 封装：统一包体、业务码非 0 抛错、X-Operator
│   └── warehouse.ts         // 仓库管理接口
├── layout/AppLayout.vue     // 侧栏 + 顶栏 + 页脚（视觉对齐原型）
├── router/index.ts          // 路由骨架，未开发页面指向占位组件
├── styles/index.scss        // 主题变量 + Element Plus 覆盖
├── types/warehouse.ts       // 与后端 VO 对齐的类型
└── views/
    ├── master/warehouse/index.vue   // 本轮唯一业务页
    └── placeholder/Developing.vue   // 未开发占位
```

## 三、视觉口径（与原型一致）

| 项 | 值 |
|---|---|
| 主色 | `#1E5EFF` |
| 侧栏 | `#0D1726`，宽 200px |
| 顶栏 | 高 56px，白底，1px `#E9ECF2` 下边框 |
| 内容区 | `#F5F7FA`，padding 16/24 |
| 卡片 | 白底，8px 圆角，1px 边框，无阴影 |
| 表头 | `#F7F8FB`，12px 灰字；行高 40 |
| 状态 | 6px 圆点 + 同色文字 |

## 四、仓库管理页功能

- 筛选：状态、仓库类型、关键字（编码 / 名称 / 地址）+ 查询 / 重置
- 表格：10 列（编码 / 名称 / 组织 / 城市 / 地址 / 类型 / 状态 / 操作人 / 更新时间 / 操作）
- 新增 / 编辑：编码在编辑态禁用（主键不可改），类型与状态用下拉/单选，备注限 255 字（可清空）
- 停用前置校验：`activeZoneCount > 0` 时前端直接拦截并提示，与后端 `2006` 双保险
- 删除：二次确认；有库区时后端返回 `2007` 拒绝
- 分页：total / sizes / prev / pager / next / jumper

## 五、与后端的对应

| 前端调用 | 后端接口 | 说明 |
|---|---|---|
| `warehouseApi.page` | `GET /api/v1/warehouses` | 分页 + 三条件筛选 |
| `warehouseApi.create` | `POST /api/v1/warehouses` | 编码唯一校验（2005） |
| `warehouseApi.update` | `PUT /api/v1/warehouses/{code}` | 编码忽略入参，不可改 |
| `warehouseApi.changeStatus` | `PATCH /api/v1/warehouses/{code}/status` | 停用前校验库区（2006） |
| `warehouseApi.remove` | `DELETE /api/v1/warehouses/{code}` | 有库区拒绝（2007） |

## 六、未做（下一轮）

1. 登录与路由守卫（当前操作人取 `localStorage.wcs_operator`，默认「陈钱宽」）
2. 按钮级权限（`@PreAuthorize` + 前端 `v-permission`）
3. 库区 / 库位 / 作业点绑定等页面
4. 统一错误码 → 文案映射（现在直接展示后端 msg）
