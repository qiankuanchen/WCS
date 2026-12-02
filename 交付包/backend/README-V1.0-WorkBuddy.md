# backend · 后端骨架说明

> **维护归属**：本目录的代码由 CodeBuddy 维护，原型侧不再直接改动。
> 原型变化请走 `工具/diff_contract.py` 生成变更单后交给 CodeBuddy，不要手工同步代码。

Spring Boot 3.2.5 + MyBatis-Plus 3.5.5 + MySQL 8 ｜ 范围：**主数据（仓库 / 库位 / 货架）+ 作业点绑定**

## 一、怎么跑

```powershell
# 建库建表 + 种子数据（脚本自带 CREATE DATABASE wcs）
mysql -uroot -proot --default-character-set=utf8mb4 -e "source ../06_DDL-V1.0-WorkBuddy.sql"

cd backend
mvn spring-boot:run                                  # 默认 8080
```

便携运行时可直接复用仓库根的 `..\runtime\env.ps1`（JDK / Maven / Node / MySQL 全部免安装）；一键启停见 `..\启动调试.ps1`。

已有 `t_warehouse` 的库单独升级时执行 `src/main/resources/db-warehouse.sql`（含增量 `ALTER` 注释）。改 `application.yml` 的数据库账号后启动。

前后端联调：前端 `npm run dev`（5173）通过 Vite 代理访问 `/api`；后端 `CorsConfig` 也已放行本地 5173/127.0.0.1，直连 8080 同样可用。

> **已实机验证**：JDK 17 + Maven 3.9.16 + MariaDB 11.4.14 下 `mvn spring-boot:run` 编译启动通过，
> 8 条接口冒烟用例（新增 / 重复编码 2005 / 编辑清空可空字段 / 停用 / 删除守卫 2007 / 编码格式 1001 / 删除 / 重复删除 2004）全部通过。
> 落地时踩过两个坑，已修正：MyBatis-Plus 必须用 `mybatis-plus-spring-boot3-starter`（`boot-starter` 与 Spring Boot 3.2.5 冲突报 `Invalid value type for attribute 'factoryBeanObjectType'`）；
> `@Pattern` 正则里的 `\+` 是 Java 非法转义，改用 `[+]`。

## 二、目录

```
com.qingcang.wcs
├── config/        MyBatis-Plus 分页 + 乐观锁插件、CorsConfig（本地联调跨域）
├── common/        ApiResult / PageResult / ErrCode / BizException / 全局异常 / OperatorHeader
├── entity/        Warehouse / Zone / Location / Shelf / MapPoint / MapVersion / Pile / LocPointBindLog
├── mapper/        BaseMapper 直用，无 XML
├── dto/           入参与出参（含校验注解）
├── rules/         PointBindRule / LocRule（纯函数，可单测）
├── service/       WarehouseService / LocationService / PointBindService / PileService
└── controller/    WarehouseController / LocationController / PointBindController / PileController
```

## 三、已实现的关键逻辑

| 逻辑 | 位置 | 要点 |
|---|---|---|
| 仓库分页查询 | `WarehouseService.page` | `keyword` 模糊匹配编码/名称/地址；状态与类型精确过滤；分页收敛 1~200 |
| 仓库新增 | `WarehouseService.create` | 编码格式 `WH-{2位}` + 唯一性校验（2005）；状态默认启用 |
| 仓库编辑 | `WarehouseService.update` | 编码不可改；`LambdaUpdateWrapper` 显式 set，允许清空城市/地址/备注 |
| 仓库启停 | `WarehouseService.changeStatus` | 停用前校验启用库区（2006） |
| 仓库删除 | `WarehouseService.delete` | 存在库区拒绝（2007）；不存在返回 2004 |
| 操作人解码 | `OperatorHeader.decode` | 前端 `encodeURIComponent` → 服务端 UTF-8 还原，避免中文乱码 |
| 库位编码生成 | `LocRule.buildCode` | `LOC-{货架}-{层:2}-{列:2}`，地堆走生成库位接口 |
| 库位字段约束 | `LocRule.checkSave` | 地堆不关联货架、高度为 0；层列不超货架上限（查 t_shelf 真实上限） |
| 作业高度推导 | `LocationService.create` | 货架库位 = 每层高度 × 层，传入不一致直接拒绝 |
| 编码与类型不可改 | `LocRule.checkEditable` | 改类型直接拒绝 |
| 删除守卫 | `LocationService.delete` | `StockQueryPort` 可选注入，未装配视为无占用 |
| 乐观锁 | 全实体 `@Version` | 更新返回 0 行抛 4090，避免并发静默覆盖 |
| 单个绑定/换绑 | `PointBindService.bindOne` | 幂等（同点位直接返回） |
| 批量绑定 | `PointBindService.batchBind` | 全成功或全回滚；先全量校验再逐行更新；逐行写日志 |
| 批量解绑 | `BatchUnbindReq` + `batchUnbind` | 与批量绑定分开的 DTO，解绑不需要点位参数 |
| 可绑定点位枚举 | `PointBindService.searchBindable` | 生效地图 + 排除禁行点/充电桩/已禁用 + 模糊搜索 |
| 桩三态 | `PileService.changeState` | 充电中不可直接下线/标故障 |

## 四、故意留空的（第二轮）

1. `LocationService.StockQueryPort` — 库存与任务模块实现后自动生效（当前 `getIfAvailable()` 为 null 即跳过守卫）
2. `PointBindService.warehouseOf` — 目前按库区前缀推断，第二轮改 zone 表关联
3. 地图版本生效接口、换版本后的绑定失效校验任务、权限拦截（`@PreAuthorize`）
4. 地堆库位的「生成库位」批量接口（按排位展开，`LOC-FLOOR-{排}-{位}`）
5. 库区 / 库位 / 作业点绑定的页面（前端当前只实现仓库管理）

## 五、与契约的对应关系

- 字段 → `01_数据模型-V1.0-WorkBuddy.json`
- 接口 → `02_接口契约-V1.0-WorkBuddy.yaml`（路径与方法已对齐）
- 状态 → `03_状态机-V1.0-WorkBuddy.md`
- 校验 → `04_业务规则-V1.0-WorkBuddy.md`
- 测试 → `05_验收用例-V1.0-WorkBuddy.md`（A1–B9 可直接落成集成测试）
