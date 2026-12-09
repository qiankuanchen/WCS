# 工程输入包 · 读法与交付说明

**版本**：V1.0 ｜ **用途**：把原型转成可生成的真实系统代码（Spring Boot 3 + Vue 3）

---

## 一、这套包解决什么问题

原型 `原型/HTML` 是「外壳 + 假数据」：交互靠 DOM 改值维持，跨页同步靠 `localStorage`，调度算法只画线段。**直接让代码生成 Agent 照 HTML 复刻，会得到一个能点但没有业务规则的系统**。

本包把「规则、契约、验收」从原型里抽出来，作为生成代码的输入；`原型/HTML` 只承担视觉与交互参考。

---

## 二、给 CodeBuddy 的推荐投喂顺序

按此顺序喂，生成质量最高：

1. `README-V1.0-WorkBuddy.md`（本文件）— 建立边界：哪些必须重写、哪些是 mock
2. `01_数据模型-V1.0-WorkBuddy.json` — 先让它建库、生成实体
3. `02_接口契约-V1.0-WorkBuddy.yaml` — 再生成 Controller / DTO / 前端 api 层
4. `03_状态机-V1.0-WorkBuddy.md` — 生成状态流转与守卫
5. `04_业务规则-V1.0-WorkBuddy.md` — 生成校验与调度策略
6. `05_验收用例-V1.0-WorkBuddy.md` — 生成测试，作为回归门禁
7. `原型/HTML/*.html` — 只在做页面时给对应单页，不要一次甩 29 个

**每轮只做一个聚合（模块）**，例如「主数据与绑定」，不要一次性要求全系统。

---

## 三、必须重写的「原型妥协」

以下实现是原型为了跑通演示做的，**不允许照抄进生产代码**：

| 位置 | 原型做法 | 生产做法 |
|---|---|---|
| 所有表格的增删改 | 只改 DOM + `data-cells` | 走 REST 接口 + 乐观锁 |
| `localStorage['wcs_pile_state']` | 地图与桩台账跨页同步的权宜之计 | 桩状态入库，接口通知刷新 |
| `planRoute()` | 按线边画折线，非真实寻路 | 独立 PathPlanner（A*/Dijkstra + 交通预占） |
| 派车 / 合单 / 15 s 调度 | 仅前端模拟与文案 | 调度引擎定时任务 + 幂等锁 |
| `#ptip` / 各种 toast | 前端硬编码文案 | 统一错误码 + i18n 资源 |
| 桩「故障」判定 | 人工在地图上标记 | 保持人工标记（无网络通讯，系统不自检），但需落库 + 审计 |

---

## 四、可复用的资产（省造数成本）

- `prototype_data.py` 里的种子数据可直接转 SQL fixture：**3 仓库 / 8 库区 / 6 货架 / 36 库位 / 75 点位 / 47 线边 / 9 充电桩 / 18 机器人**
- `_check.py` 的 3585 条断言、`.workbuddy/temp` 下的十余个探针脚本，本质是**验收测试用例**，已提炼到 `05_验收用例`

---

## 五、后端分层约定

```
domain/          实体、值对象、状态机、领域服务（不依赖框架）
rules/           调度规则、合单、预占、唯一性校验（纯函数，可单测）
application/     用例编排 + 事务边界（@Transactional）
infrastructure/  仓储实现（MyBatis-Plus）、消息（WMS 上行 / AGENT OS 下行）、时钟
api/             Controller + DTO + 统一异常与返回
```

**三条硬约束**：

1. 状态流转只能通过 `domain` 的状态机方法，禁止在 Controller 里直接改 `status` 字段
2. 调度相关逻辑必须注入 `Clock` 与 `Repository`，否则无法写确定性测试
3. 所有「唯一性 / 合法性校验」写进 `rules`，接口层与批量导入复用同一实现

---

## 六、范围与进度

**第一轮（已完成骨架）**：主数据与绑定 —— 库位台账、作业点绑定、充电桩、机器人、地图版本
**第二轮（已完成）**：前后端架构 + **仓库管理**一个完整界面（前后端联调）

```
backend/    43 个 Java 类（Spring Boot 3.2.5 + MyBatis-Plus 3.5.5）
frontend/   16 个文件（Vite 5 + Vue 3.5 + TS + Element Plus）
```

### 本轮（仓库管理界面）启动方式

> 已在本机实机跑通（Windows 10 + 便携运行时）：建库 → 后端 8080 → 前端 5173 → 接口冒烟 8/8 通过。
> 便携运行时位于仓库根的 `runtime/`（JDK 17.0.2 / Maven 3.9.16 / Node 20.19.5 / MariaDB 11.4.14），无需全局安装。

**一键启停（推荐）**

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File "..\启动调试.ps1"        # 启动
powershell -NoProfile -ExecutionPolicy Bypass -File "..\启动调试.ps1" -Stop  # 停止
```

**手动三步**

```powershell
# 0. 加载便携运行时（JAVA_HOME / MAVEN_HOME / node / mysql 到 PATH）
. ..\runtime\env.ps1

# 1. 建库 + 建表 + 种子（首次执行；脚本内置 CREATE DATABASE wcs）
mysql -uroot -proot --default-character-set=utf8mb4 -e "source 06_DDL-V1.0-WorkBuddy.sql"

# 2. 后端
cd backend
mvn spring-boot:run                          # http://localhost:8080

# 3. 前端
cd frontend
npm install --registry=https://registry.npmmirror.com
npm run dev                                  # http://localhost:5173/master/warehouse
```

数据库连接见 `backend/src/main/resources/application.yml`（默认 `wcs` / `root` / `root`，端口 3306），
换自备 MySQL 8 时只改这里；`db-warehouse.sql` 仅用于「已有库补建仓库两张表」的增量场景，全新环境用 `06_DDL` 即可。

**验收路径**：列表 → 新增 → 编辑（编码禁用）→ 停用（WH-01/02/03 均有启用库区，应被拦截 2006）→ 删除（有库区应被拦截 2007）→ 筛选与分页。

**未做**：库区 / 库位 / 作业点绑定的前端页面、登录与权限、任务下发、调度引擎、路径规划

详见 `backend/` 骨架与 `06_DDL-V1.0-WorkBuddy.sql`。

```
backend/                                 43 个 Java 类 + pom + yml
├── config/    分页与乐观锁插件、CorsConfig
├── common/    统一返回、错误码、全局异常、操作人头解码
├── entity/    Warehouse / Zone / Location / Shelf / MapPoint / MapVersion / Pile / LocPointBindLog
├── mapper/    BaseMapper 直用（无 XML）
├── dto/       入参出参（含校验注解）
├── rules/     PointBindRule / LocRule（纯函数，可单测）
├── service/   WarehouseService / LocationService / PointBindService / PileService
└── controller/ WarehouseController / LocationController / PointBindController / PileController
```

已实现：仓库 CRUD（编码唯一、启停与删除守卫、可空字段可清空、分页收敛）、
库位 CRUD（编码生成、层列上限、层高推导、乐观锁、删除守卫端口）、
单个/批量绑定与解绑（事务 + 变更日志 + 幂等）、可搜索点位枚举、桩三态变更。

---

## 七、版本与命名

- 工程文件：`XX-V1.0-WorkBuddy.md/.json/.yaml/.sql`
- 原型页面：`P{编号}_{页面名}.html`（不带版本号，避免链接失效）

---

## 八、架构增强（V1.1 新增）

在原有「Spring Boot 3 + Vue 3 + MyBatis-Plus」之上补齐了四项生产级能力。

### 8.1 鉴权：Spring Security + JWT

| 项 | 说明 |
|---|---|
| 登录 | `POST /api/v1/auth/login` 返回 `{ token, expiresIn, user }` |
| 令牌 | HS256，载荷含账号 / 姓名 / 角色，默认 8 小时，密钥用环境变量 `JWT_SECRET`（≥32 字节）覆盖 |
| 请求 | 前端自动带 `Authorization: Bearer <token>`，401 自动清会话跳登录页 |
| 放行 | `/api/v1/auth/login`、`/ws/**`、`/error` |
| 关键安全点 | **操作人一律取自 JWT**，伪造 `X-Operator` 头不再能冒充他人（`OperatorHeader` 优先读 SecurityContext） |

配置：`wcs.security.jwt.*`（`application.yml`）。

### 8.2 数据库迁移：Flyway

| 项 | 说明 |
|---|---|
| 脚本位置 | `backend/src/main/resources/db/migration/` |
| V1 | 基线：06_DDL + policy-schema + 07_种子，共 **31 张表**，全部幂等 |
| V2 | 调度引擎：`t_dispatch_run` + 派车策略默认值 |
| 既有库 | `baseline-on-migrate=true` + `baseline-version=1`，首次启动标记为已执行，不动数据 |
| 全新库 | 空库直接跑，从 V1 起逐版本建表并灌种子 |
| 约定 | 改表一律新增 `V{n}__xxx.sql`，不改历史脚本；`validate-on-migrate=false` |

### 8.3 实时推送：WebSocket + MQTT 双通道

```
业务变更 → RealtimePublisher
              ├─ WebSocketChannel → /topic/{robot|task|robot-task|alert}  → 浏览器（STOMP）
              └─ MqttChannel      → wcs/{robot|task|robot-task|alert}    → 上位机（MQTT）
```

| 项 | 说明 |
|---|---|
| WebSocket | STOMP over WS，端点 `/ws`，前端订阅后增量更新，不再靠轮询 |
| MQTT | **内嵌 HiveMQ CE**，随应用启停，监听 `1883`，无需外部安装；正式环境可 `wcs.realtime.mqtt.enabled=false` 关掉改连外部 broker |
| 容错 | 单通道异常不影响另一通道，也不影响业务；推送失败只记日志 |

配置：`wcs.realtime.*`。前端模块：`src/api/realtime.ts`（`connectRealtime` / `subscribeRealtime`）。

### 8.4 定时调度 + 自动派车引擎

| 项 | 说明 |
|---|---|
| 触发 | `@Scheduled` 默认 15 秒一轮（`wcs.dispatch.interval-ms`），也支持手动触发 |
| 开关 | **默认关闭**；配置 `wcs.dispatch.enabled` 或策略项 `dispatch_engine_enabled`，任一为 true 即生效 |
| 口径 | 单趟任务数 = min(该型号载货位格数 × 每格容量系数, 硬上限 12, 候选任务数)——一期保守估算，不做三维装箱 |
| 排序 | 优先级（紧急>普通）→ 截止时间近 → 接入时间早 |
| 选车 | `run_state=空闲` 且 `online=1`，按 `dispatch_priority` 升序，且不能有未结束机器人任务 |
| 防重 | 派车后该车转「调度中」；任务转「执行中」并累加 `robot_task_count`；每轮最多给每车派一趟 |
| 留痕 | 每轮写 `t_dispatch_run`（取到任务数 / 选中车数 / 生成趟数 / 派发数 / 跳过原因 / 明细） |
| 接口 | `GET /dispatch-engine/status`、`POST /dispatch-engine/run`、`PATCH /dispatch-engine/toggle`、`PATCH /dispatch-engine/params`、`GET /dispatch-engine/runs` |

> 派车只由 WCS 生成机器人任务并落库；实际运动控制仍归上位机。二期接上位机 `capacity/check` 后，把截断依据换成返回的 `fitCount` 即可。

### 8.5 数据库脚本执行注意

用 `mariadb.exe` 执行含中文的 SQL 时**必须加** `--default-character-set=utf8mb4`，否则中文会被写成 `?`：

```powershell
mariadb -h127.0.0.1 -uroot -proot --default-character-set=utf8mb4 -e "source xxx.sql"
```

PowerShell 通过管道（`$sql | mariadb ...`）传中文必然乱码，改用上面的 `source` 方式。

