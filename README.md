# 乡镇负责人计提测算系统（Spring Boot 后端 + Vue 前端）

面向乡镇负责人计提业务的自动化测算系统：分公司分别录入本单位目标，市公司管理员统一导入完成值，
目标/完成值均支持 Excel 拖入自动识别表头与字段映射，后台按配置化规则（阶梯 / 比例 / 固定、封顶、保底、否决项、生效期间）
自动计提，结果可追溯、可导出。规则调整无需改代码，重新测算即生效。

## 一、项目结构

```
ProvisionEstimation/
├─ .gitignore                      # 忽略依赖、构建产物、日志、本地数据文件与环境配置
├─ init_schema.sql                 # 数据库初始化脚本（库、表、主键、索引、外键、字段注释）
├─ init_data.sql                   # 字典/规则版本/脱敏样例数值初始化
├─ samples/
│  ├─ 目标导入样例.csv              # 脱敏样例：目标值导入
│  └─ 完成值导入样例.csv            # 脱敏样例：完成值导入
├─ backend/                        # Spring Boot 3.4 + JDK 21 + JdbcTemplate
│  ├─ pom.xml
│  └─ src/main/java/com/township/accrual/
│     ├─ controller/               # 接口层：Auth/BaseData/Value/Rule/Import/Result
│     ├─ service/                  # 业务层：CalcEngine 计提引擎、ImportService 解析校验等
│     ├─ repository/               # 数据访问层：NamedParameterJdbcTemplate
│     ├─ security/                 # 登录令牌、角色与数据范围拦截（越权留痕）
│     ├─ config/                   # MVC/CORS、BCrypt、默认账号初始化
│     └─ common/                   # 统一异常处理、数值工具
└─ web/                            # Vue3 前端（原 mock 数据层已替换为真实接口调用）
   └─ src/api/index.js             # 前端接口访问层（基础数据缓存 + HTTP 调用）
```

## 二、环境要求

| 组件 | 版本 |
| --- | --- |
| JDK | 21（Temurin 21.0.13 验证通过） |
| Maven | 3.9.x（3.9.16 验证通过） |
| MySQL | 8.4.9，端口 3306，账号密码由环境变量 `DB_USERNAME` / `DB_PASSWORD` 注入 |
| Node.js | 18+（Vue3 + Vite 6） |

## 三、启动步骤

### 1. 初始化数据库

```bash
# Windows PowerShell 下可用 mysql 客户端 -e "source xxx.sql"，密码按提示输入或使用本地凭据
mysql -u<你的数据库账号> -p --default-character-set=utf8mb4 < init_schema.sql
mysql -u<你的数据库账号> -p --default-character-set=utf8mb4 < init_data.sql
```

`init_schema.sql` 只建结构；`init_data.sql` 写入角色、13 个单位（市公司本级 + 12 个虚构示例分公司）、
5 个指标、3 个考核期间、20 条表头映射、6 个规则版本（含 20 个阶梯档位）与 2026-11 / 2026-12 的样例目标与完成值。
两个脚本均可重复执行。

登录账号由后端首次启动时自动创建（BCrypt 存储），初始密码取自环境变量 `ACCRUAL_DEFAULT_PASSWORD`，
未设置时使用占位值 `change_me`，仓库与日志中均不出现明文口令：

| 账号 | 密码 | 角色 | 数据范围 |
| --- | --- | --- | --- |
| admin | `$ACCRUAL_DEFAULT_PASSWORD` | 系统管理员 | 全部 |
| city | `$ACCRUAL_DEFAULT_PASSWORD` | 市公司管理员 | 全部 |
| bf01 | `$ACCRUAL_DEFAULT_PASSWORD` | 分公司用户（示例分公司01 / BF01） | 本单位 |
| bf03 | `$ACCRUAL_DEFAULT_PASSWORD` | 分公司用户（示例分公司03 / BF03） | 本单位 |

首次登录后请立即修改上述演示账号密码。

### 2. 启动后端（端口 8080）

```bash
cd backend
mvn -DskipTests package
java -jar target/township-accrual-1.0.0.jar
# 或开发模式：mvn spring-boot:run
```

数据库连接配置在 `backend/src/main/resources/application.yml`（`spring.datasource.*`），
账号密码通过环境变量注入，启动前先设置：

```bash
# PowerShell
$env:DB_USERNAME="<你的数据库账号>"
$env:DB_PASSWORD="<你的数据库密码>"
$env:ACCRUAL_DEFAULT_PASSWORD="<演示账号初始密码>"

# Bash
export DB_USERNAME="<你的数据库账号>"
export DB_PASSWORD="<你的数据库密码>"
export ACCRUAL_DEFAULT_PASSWORD="<演示账号初始密码>"
```

### 3. 启动前端（端口 5173）

```bash
cd web
npm install
npm run dev        # 开发模式，Vite 已配置 /api 代理到 http://127.0.0.1:8080
# 或：npm run build && npx vite preview --port 4173
```

浏览器访问 `http://127.0.0.1:5173`，使用 `admin` / `city` / `bf01` 任一账号登录，
密码为启动后端时设置的 `ACCRUAL_DEFAULT_PASSWORD`。

## 四、接口清单

统一前缀 `/api`，除登录外均需请求头 `Authorization: Bearer <token>`。
错误统一返回 `{ "status": 400|401|403|404|500, "message": "...", "path": "..." }`。

### 4.1 认证

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| POST | /api/auth/login | 登录，返回 token 与用户信息 | 公开 |
| POST | /api/auth/logout | 退出登录（令牌作废并记录日志） | 登录用户 |
| GET | /api/auth/me | 当前登录用户信息 | 登录用户 |

### 4.2 基础数据

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | /api/branch?includeCity=false | 单位列表（可选含市公司本级） | 全部角色 |
| POST | /api/branch | 新增单位 | 系统管理员 |
| PUT | /api/branch/{id} | 修改单位 | 系统管理员 |
| GET | /api/metric?all=false | 指标字典（all=true 含停用） | 全部角色 |
| POST | /api/metric, PUT /api/metric/{code} | 新增/修改指标 | 系统管理员 |
| GET | /api/period | 考核期间（倒序） | 全部角色 |
| POST | /api/period, PUT /api/period/{period} | 新增/修改期间 | 系统管理员 |
| GET | /api/role | 角色清单 | 全部角色 |
| GET | /api/user | 用户清单（不含密码摘要） | 系统管理员 |
| POST | /api/user, PUT /api/user/{id} | 新增/修改用户（未填密码时使用初始密码配置项） | 系统管理员 |
| GET | /api/log?module=&action=&keyword= | 操作日志（最近 300 条） | 系统管理员 |

### 4.3 目标 / 完成值

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | /api/target?period=&branchId=&metricCode=&keyword=&dataSource= | 目标查询（分公司用户自动限定本单位） | 全部角色 |
| POST | /api/target, PUT /api/target/{id} | 手工录入/覆盖目标（同期间+单位+指标唯一） | 系统管理员、分公司用户 |
| DELETE | /api/target/{id} | 删除目标 | 系统管理员、分公司用户（本单位） |
| GET | /api/actual?period=&branchId=&metricCode=&keyword=&dataSource= | 完成值查询 | 系统管理员、市公司管理员 |
| POST | /api/actual, PUT /api/actual/{id} | 手工录入/覆盖完成值 | 系统管理员、市公司管理员 |
| DELETE | /api/actual/{id} | 删除完成值 | 系统管理员、市公司管理员 |

### 4.4 规则配置

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | /api/rule?metricCode=&status= | 规则版本列表（含阶梯档位、指标名称） | 系统管理员 |
| GET | /api/rule/{id} | 规则版本详情 | 系统管理员 |
| POST | /api/rule | 新增规则版本（同编码自动递增版本号） | 系统管理员 |
| PUT | /api/rule/{id} | 修改规则版本（档位整体替换） | 系统管理员 |
| POST | /api/rule/{id}/status?status=0/1/2 | 启用/停用/草稿 | 系统管理员 |
| POST | /api/rule/{id}/version | 基于当前版本升版（生成草稿） | 系统管理员 |
| DELETE | /api/rule/{id} | 删除版本（生效中或被结果引用则拒绝） | 系统管理员 |
| POST | /api/rule/trial | 规则试算，返回命中档位、金额与计算步骤 | 系统管理员 |

### 4.5 拖入导入

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| POST | /api/import/preview | multipart：file + bizType(TARGET/ACTUAL) + period + branchId，返回表头映射、逐行校验、重复文件拦截结果 | 全部角色（分公司用户仅 TARGET 且限本单位） |
| POST | /api/import/commit | `{ "batchId": 1 }` 确认导入，写入目标/完成值并自动触发该期间测算 | 同上 |
| GET | /api/import/batch?bizType=&period=&keyword= | 导入批次列表（分公司用户仅本单位/本人） | 全部角色 |
| GET | /api/import/batch/{id}/detail | 批次行级解析与校验明细 | 全部角色 |
| GET | /api/import/template?bizType=&period=&branchId= | 下载含脱敏样例行的 CSV 模板 | 全部角色 |

### 4.6 计提结果与工作台

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| POST | /api/result/recalc | `{ "period": "2026-12", "branchId": null }` 重算并返回 {batchNo, computed, skipped[], total} | 全部角色（分公司用户仅本单位） |
| GET | /api/result?period=&branchId=&metricCode=&keyword=&vetoOnly= | 计提结果查询（含计算过程 calc_detail.steps） | 全部角色 |
| GET | /api/result/export?period=&branchId=&metricCode=&vetoOnly= | 导出 CSV（服务端生成，含 BOM，Excel 直接打开） | 全部角色 |
| GET | /api/dashboard?period=&branchId= | 工作台统计：合计、平均完成率、达标单位、否决数、趋势、单位排名、分布、最近批次与日志 | 全部角色 |

## 五、权限与数据范围

- **系统管理员（SYS_ADMIN）**：规则、基础数据、用户与权限、全部数据查询、操作日志；可录目标与完成值。
- **市公司管理员（CITY_ADMIN）**：统一录入/导入完成值、查询目标与全量计提结果、触发重算、导出结果。
- **分公司用户（BRANCH_USER）**：仅可录入/导入**本单位**目标，仅可查看本单位目标、计提结果与导入批次。

实现方式（`security/AuthInterceptor` + service 层二次校验）：

1. 令牌校验：`Authorization: Bearer <token>`，令牌 12 小时滑动过期，未登录返回 401。
2. 接口级角色白名单：如 `/api/rule`、`/api/user`、`/api/log` 仅系统管理员；`/api/actual` 仅市公司管理员与系统管理员。
3. 数据范围：分公司用户的查询条件被强制改写为本单位 branchId；写入/提交其他单位数据返回 403。
4. 越权留痕：所有 401/403 与关键操作写入 `sys_oper_log`（`result_code = DENIED/SUCCESS/FAIL`）。

## 六、计提引擎规则

计算顺序：**否决项 → 计基 → 命中档位/比例 → 封顶 → 保底**，结果落库并保存每一步计算过程。

| 配置项 | 取值 | 说明 |
| --- | --- | --- |
| calc_mode | TIER / RATE / FIXED | 阶梯 / 单一比例 / 固定金额 |
| base_type | TARGET / ACTUAL / FIXED | 计基取目标值 / 完成值 / 固定金额 |
| tier_field | RATE / ACTUAL | 按完成率或完成值分档 |
| cap_amount / floor_amount | 金额或空 | 封顶 / 保底，空表示不启用 |
| veto_enabled / veto_condition / veto_amount | `RATE<0.6` 或 `ACTUAL<100` | 命中后计提金额置为否决金额 |
| start_period / end_period | yyyy-MM | 生效期间，命中多条时取版本号最大者 |
| 阶梯档位 | [lower, upper) + rate 或 fixed_amount | 左闭右开，上下限可空表示无界 |

- 计量单位换算：指标单位为「万元」时，计基自动 ×10000 换算为元。
- 目标值为 0：完成率无法计算，测算时跳过该条（`skipped` 中记录原因）。
- 未命中任何档位、目标/完成值缺失、无生效规则：跳过该条并返回原因，不中断整批测算。
- 重算按「期间 + 单位 + 指标」覆盖写入，同时刷新命中规则版本与计算过程快照。

## 七、导入解析与校验

1. 支持 `.xlsx` / `.xls`（Apache POI）与 `.csv`（UTF-8，兼容 BOM）；单文件 ≤ 5MB，单批 ≤ 5000 行。
2. 表头按 `imp_field_mapping` 自动识别（单位编码/乡镇编码、单位名称、指标编码、指标名称、期间/月份、目标值/目标、完成值/完成量），
   未识别表头会提示并忽略；缺少必填列时禁止提交。
3. 逐行校验：单位与指标存在性、市公司本级不参与计提、数值非空/合法/非负、目标值不为 0、
   期间格式与期间是否维护、超出本单位范围、文件内重复行（同单位+指标+期间）。
4. 重复导入拦截：按文件 SHA-256 与已成功批次比对，命中则返回原批次号与时间且禁止提交。
5. 确认导入后：有效行按「期间 + 单位 + 指标」覆盖入库（来源标记 EXCEL 并记录批次号），
   随后自动对涉及的期间触发测算，返回 `{batchNo, summary:{computed, skipped, total}}`。

## 八、容错与校验清单

| 场景 | 系统行为 |
| --- | --- |
| 文件不存在/为空 | 400「文件为空，请检查后重新上传」 |
| 格式不支持（如 .txt） | 400「文件格式不支持，仅支持 .xlsx / .xls / .csv」 |
| 缺少必填列 | 预览返回 missing 列表，`canCommit=false` |
| 数值非法 / 负数 / 目标值为 0 | 行级错误「数值非法」「数值不能为负数」「目标值为 0，无法计算完成率」 |
| 期间格式非法 / 未维护 | 行级「期间格式应为 yyyy-MM」；整体导入 400 |
| 单位/指标不存在 | 行级「单位编码/名称不存在」「指标编码/名称不存在」 |
| 重复文件 | 预览返回 duplicate 批次信息，禁止提交 |
| 完成率无法计算、无生效规则、未命中档位 | 测算跳过并写入 skipped 原因，不影响其他数据 |
| 未登录 / 令牌过期 | 401，前端自动跳转登录页 |
| 越权访问 | 403 并写入 DENIED 日志 |
| 请求体 JSON 非法 | 400「请求参数格式错误，请检查 JSON 内容」 |

## 九、本机验证结果（2026-12-25）

| 验证项 | 结果 |
| --- | --- |
| 数据库初始化 | 13 单位 / 5 指标 / 3 期间 / 6 规则版本 / 20 档位 / 20 条表头映射 / 120 目标 / 120 完成值 |
| 登录 | `city`、`admin`、`bf01` 三个示例账号均返回 32 位令牌与角色信息 |
| 测算 2026-12（市公司管理员） | 生成 36 条结果，跳过 24 条（无生效规则/无数据），合计 452,307.00 元；导入完成值后重算为 459,106.50 元 |
| 测算 2026-11 | 生成 36 条结果，跳过 24 条，合计 413,620.00 元 |
| 规则试算（R-REV-001 v2） | 目标 500 / 完成 250 → 完成率 50% 触发否决，最终 0 元；目标 500 / 完成 650 → 计基 5,000,000 元、档位 50,000 元、未触发封顶 |
| 导入预览（完成值样例，10 行） | 通过 10 行、失败 0 行，映射识别正常，未检测到重复文件 |
| 导入提交 | 批次 IMP202612250001，自动重算 36 条，合计 459,106.50 元 |
| 重复导入拦截 | 再次上传同一文件 → 预览返回 duplicate=IMP202612250001、`canCommit=false` |
| 非法数据校验 | 目标值 0 / 数值 abc / 指标 REV9 / 单位 ZZ99 / 期间 2026-13 / 负数 均逐行给出对应错误 |
| 权限拦截 | 分公司用户访问完成值、规则 → 403；未登录访问结果 → 401；市公司管理员访问规则 → 403 |
| 数据范围 | 分公司用户 bf01 查询 2026-12 目标仅返回本单位 5 条；导入其他单位行被标记“超出本单位数据范围” |
| 结果导出 | 导出 36 行 CSV，`Content-Disposition: attachment`，含 BOM 与完成率百分比 |
| 工作台统计 | 合计 459,106.50 元、36 条结果、平均完成率 91.03%、达标单位 9/12、否决 1 条，趋势含 2026-11 与 2026-12 |
| 操作日志 | 登录、导入、测算、导出、DENIED 越权均落库可查（27 条） |
| 前端联调 | `npm run build` 通过，Vite 代理 `/api` → 8080；浏览器实测登录后工作台显示 459,106.50 元 / 36 条结果 / 12 个单位，与接口一致 |

## 十、数据安全说明

- 仓库仅含表结构与自生成脱敏样例，不包含任何真实业务数据或原始考核文件。
- 单位、负责人、金额均为虚构示例值（`示例分公司01`～`示例分公司12`、`示例负责人01`～`示例负责人12`）。
- 样例数值由脚本按固定算法生成（目标 = 指标基准值 × 0.85~1.15，完成值 = 目标值 × 0.55~1.24），仅用于功能演示。
- 数据库账号密码、演示账号初始密码均通过环境变量注入，仓库内只保留占位符，不含任何明文凭据。
- 用户密码以 BCrypt 摘要存储，接口与日志均不返回密码摘要。

## 十一、分支模型

| 分支 | 用途 | 说明 |
| --- | --- | --- |
| `main` | 主干 | 始终可运行，只接受经过验证的合并 |
| `feature/backend-api` | 特性分支 | 后端接口与业务能力演进 |
| `feature/web-console` | 特性分支 | 前端控制台页面演进 |

合并方式：特性分支完成后以 `--no-ff` 方式合并回 `main`，保留特性分支的提交上下文：

```bash
git switch main
git merge --no-ff feature/backend-api -m "chore: 合并后端接口特性分支"
git push origin main
```
