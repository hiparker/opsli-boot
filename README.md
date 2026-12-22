# OPSLI 快速开发平台 (v3.4.0)
<div align="center">
 <img width="500" src="https://gitee.com/hiparker/opsli-ui/raw/master/repository-images/logo.png"/>
 <br/> <br/>

[![AUR](https://img.shields.io/badge/license-Apache%20License%202.0-blue.svg)](https://github.com/hiparker/opsli-boot/blob/master/LICENSE) [![jdk](https://img.shields.io/badge/JDK-25-orange.svg)](https://openjdk.org) [![spring-boot](https://img.shields.io/badge/spring--boot-4.2.0-green.svg)](http://spring.io/projects/spring-boot) [![mybatis-plus](https://img.shields.io/badge/mybatis--plus-3.5.19-blue.svg)](http://mp.baomidou.com) [![React](https://img.shields.io/badge/React-18.3-149eca.svg)](https://react.dev) [![hutool](https://img.shields.io/badge/hutool-5.8.38-blue.svg)](https://www.hutool.cn) [![Stars](https://img.shields.io/github/stars/hiparker/opsli-boot?style=flat-square&label=Stars&logo=github)](https://github.com/hiparker/opsli-boot) [![Forks](https://img.shields.io/github/forks/hiparker/opsli-boot?style=flat-square&label=Forks&logo=github)](https://github.com/hiparker/opsli-boot)
</div>

## 关于

> OPSLI 是一款低代码快速开发平台，零代码开发，致力于做更简洁的后台管理系统！

> **OPSLI v3.4.0** 基于 **Spring Boot 4.2 + JDK 25** 与 **React 18（Arco Design 2 / Ant Design 6 双主题前端）** 构建，采用前后端分离架构，热插拔式业务模块与插件扩展性高，代码简洁，功能丰富，开箱即用，帮助 Java 项目解决 70% 的重复工作，让开发更关注业务逻辑，既能快速提高效率，节省研发成本，同时又不失灵活性！

## 地址

- 官方网站: <a href="https://opsli.com" target="_blank">https://opsli.com</a>
- 演示地址: <a href="https://demo.opsli.bedebug.com" target="_blank">https://demo.opsli.bedebug.com</a>
- 文档地址: <a href="https://wiki.opsli.bedebug.com" target="_blank">https://wiki.opsli.bedebug.com</a>
- 作者博客: <a href="https://www.bedebug.com" target="_blank">https://www.bedebug.com</a>
- 问题反馈: <a href="https://github.com/hiparker/opsli-boot/issues" target="_blank">https://github.com/hiparker/opsli-boot/issues</a>
- 交流Q群: 724850675 (1群)

## 技术选型

### 前端（`opsli-ui` v3.4.0）

- **React 18.3 + TypeScript 5.9 + Vite 8** 双前端工作台：
  - `opsli-arco`（Arco Design 2）
  - `opsli-antd`（Ant Design 6）
- 历史 `vue-admin-better`（Vue 2 + Element UI）继续保留供旧版项目兼容

### 后端版本

> 单机版

| 名称             | 版本号    |      | 名称              | 版本号        |
| ---------------- |--------| ---- |-----------------|------------|
| jdk版本          | 25     |      | springboot版本    | 4.2.0      |
| mybatis-plus版本 | 3.5.19 |      | pagehelper版本    | 6.1.1      |
| druid版本        | 1.2.28 |      | dynamic版本       | 4.6.0      |
| fastjson版本  | 1.2.84 |      | transmittable版本 | 2.14.5     |
| hutool版本      | 5.8.38 |      | easyexcel版本     | 4.0.3      |
| captcha版本      | 1.6.2  |      | guava版本         | 33.8.0-jre |
| enjoy版本        | 5.2.2  |      | caffeine版本      | 3.3.1      |

### 构建与验证

构建和运行均需 JDK 25，项目自带 Maven Wrapper 3.10.3。先将当前终端的 `JAVA_HOME` 指向 JDK 25，再运行以下命令，Windows 使用 `mvnw.cmd`

```sh
./mvnw --version
./mvnw test
./mvnw clean package
```

默认运行单元测试和本地集成测试，使用内存数据库，无需连接业务库。仅在独立压测环境中执行 `./mvnw -pl opsli-modulars/opsli-modulars-system -am -Dtest=LimiterLoadIT -Dsurefire.failIfNoSpecifiedTests=false test`，该命令会向本机 8080 端口发出 1000 次请求

MyBatis-Plus 负责创建会话工厂，PageHelper 通过 `PageInterceptor` 注册一次。编辑数据时请回传查询得到的 `version`，若收到业务码 `10107`，请刷新数据并核对修改，避免直接重试。旧客户端不传 `version` 仍可更新，这类写入无法检测并发修改

### v3.4.0 业务列表 AI 助手与数据分析

- 历史 1.x 初始化 SQL 已移除预置登录密钥、默认重置密码、邮箱及又拍云凭据。仅使用该历史脚本新装时，需自行生成登录密钥对、设置重置密码并按需配置外部服务。已部署环境不会自动变更，请轮换曾沿用的凭据

- 在「智能统计」或「AI 助手」中打开「交叉分析与多指标」，选择行、列和指标生成透视表。可以按一个维度对照多个指标，也可以按两个维度交叉查看。行列独立翻页，点击单元格按该指标的口径查看明细。手动调整和下钻不调用模型
- 业务列表的「AI 助手」支持概览、自然语言筛选、趋势与周期对比、连续追问、澄清和明细下钻。原筛选编辑器位于助手内，「组合筛选」「智能统计」仍可独立使用
- 对话记录仅保留在当前抽屉内，可追加、替换或移除对话条件，支持回到指定轮次和重做。原列表条件保持生效，回退时按当前身份重新查询。模型只接收本次问题、已授权字段与指标说明、上轮计划和条件键，不附带历史问答、筛选值或业务记录。请勿在提问中填写敏感信息
- 控制器可为指标声明别名和固定统计口径，生成器为合计指标自动生成基础说明。集中度、波动提醒和推荐追问不调用模型。复杂问题每次最多调用一次模型
- 按原业务菜单、租户和数据范围执行查询。先升级后端再更新两套 React 客户端，从 v3.3.7 升级无需新增 SQL

### v3.3.7 AI 筛选权限与可用性提示

已接入 AI 筛选的业务列表按实际查询权限开放。租户用户在演示模式下也能使用，仍受平台 AI 总开关和每日共享额度限制。模型管理仅对已授权的平台开发人员开放

Arco Design 和 Ant Design 在弹窗内提示权限不足、模型未配置或停用、服务地址受限、加密密钥不可用和额度用尽等原因。重新检查不调用模型。由 3.3.6 升级无需新增 SQL，先更新全部后端实例，再更新前端

### v3.3.6 AI 服务地址白名单

新环境默认关闭页面白名单，在「模型配置」填写一次 API 地址即可。已有名单保持生效，运维设置的地址限制始终有效。从 3.3.5 升级须先备份数据库，执行后端 `db-file/2.2-springboot3/generator/ai-allowlist.sql`，再依次更新全部后端和前端

### v3.3.5 AI 全局设置

平台超级管理员可在「系统配置 → 系统设置 → 常规设置 → AI 全局设置」管理全平台模型调用、初始化主密钥和维护可信地址。关闭总开关会阻止新调用，保留配置和用量记录

从 3.3.4 升级需先执行后端 `db-file/2.2-springboot3/generator/ai-global.sql`，准备独立的密钥持久目录，依次更新全部后端和前端。详见[升级说明](#ai-全局设置与自定义-https-模型)

### v3.3.4 AI 管理

- 两套 React 在「系统配置 → 系统设置 → AI 管理」集中提供模型配置、调用记录与用量统计。保留平台开发权限与身份校验，升级不自动授权
- 调用记录支持按用途和结果筛选，新增按用途汇总接口，支持查看对应记录。原查询参数保持兼容，详见[平台 AI 管理](#平台-ai-管理)
- 从 3.3.3 升级无需新增 SQL，沿用平台加密配置及历史记录。先更新全部后端实例，再更新前端

### v3.3.3 智能表格接入

- 标准分页控制器通过 `@SmartTable({"name:LIKE:text:名称", "created:RANGE:date:日期"})` 声明可组合筛选和统计的字段，继续使用 `WebQueryBuilder` 和标准分页服务。前端资源配置 `smartTable: ['name', 'created']`，对应字段需有相同的查询方式
- 需要自然语言筛选时，后端改用 `@SmartTable(value = {...}, ai = true)`，前端另设 `aiFilter: true`。服务端只接受实际 `findPage` 的单一 `hasAuthority('…_select')` 查看权限。有此权限的租户用户在演示模式下也能使用 AI 筛选，仍受平台总开关和共享每日额度限制。模型管理仅对有权限的平台开发人员开放。组合、统计和下钻无需模型
- 业务测试、示例用户和汽车信息支持上述三项能力。角色管理、数据字典、参数配置仅开放手动组合与统计，参数值不参与分组。用户管理的组织查询、树形菜单和日志等页面沿用原流程
- Arco、Ant Design 内置生成模板根据列表可见且支持查询的字段生成单表或主表声明，子表不独立开放。生成后请检查敏感字段。旧版 `@AiFilter` 和前端字段数组可继续使用，新声明优先。未声明过的旧模块可增量合并主控制器和 `resource.ts`
- 从 v3.3.2 升级无需执行 SQL，先部署全部后端，再更新两套 React。Vue 2 仍使用原查询方式

### v3.3.2 业务菜单与个人中心

两套 React 正式构建按菜单授权加载 `test`、`gentest` 业务页面及生成页面。个人中心通过 `system/user/getProfileNames` 显示当前身份的角色名称和直接所属组织，未分配时显示「未分配」

从 3.3.1 升级无需执行 SQL。先更新全部后端，再更新两套 React 前端。已有菜单授权将生效，请复核测试模块的菜单和操作权限

### v3.3.1 升级说明

从 v3.3.0 升级无需新增 SQL。先更新全部后端实例，再更新 Arco Design 和 Ant Design，避免旧后端只读取同名参数的第一项。已接入 AI 筛选并使用标准分页的单表和主表无需重新生成。Vue 2 保留原有业务流程

### v3.4.0 第六轮 · 交叉分析与多指标

- 复用当前业务列表的 `findPage`。例如已声明购方、开票日期和实付指标的列表可传 `statsGroup=buyer&statsColumn=issued&statsColumnGrain=month&statsMetric=count&statsExtra=sum.paid,avg.paid`。行粒度用 `statsGrain`，两个日期轴均可按日、月或年统计。省略列维度时通过 `statsExtra` 追加其他指标
- 行页 `pageNo` 与列页 `statsColumnPage` 从 1 开始，共用 `pageSize`。日期按时间倒序，其他轴按首项指标降序。返回 `statistics.pivot`，其中 `rows` 对应 `statistics.groups`，每行 `cells` 对应 `columns`，数值和各级 `totals` 均按 `ids` 排列。金额用十进制字符串，空值与零分开表示。合计覆盖筛选后的所有页，平均值和去重数独立聚合
- 下钻保留筛选、行列和粒度，将分组键传入 `statsKey` 与 `statsColumnKey`，只传被点击的 `statsMetric`，不传额外指标或列页。行合计下钻省略全部列参数。服务端重新校验权限，固定口径按指标分别生效
- 助手选择 `chart=pivot`，用 `group` 和 `column` 指定行列，`metric` 为首个指标，`extraMetrics` 仅列其余授权指标。上下文只新增这些结构信息和日期粒度。列值、行值和聚合结果均不回传模型。当前透视针对本列表，跨表关联指标和跨期对比仍按原独立方案使用

### v3.4.0 第一轮 · 业务指标与周期对比

继续调用原列表的 `findPage`。默认按记录数统计，不调用模型。Spring 方法鉴权、租户、部门或个人数据范围及逻辑删除规则与列表一致。下钻按当前请求重新查询，分组键不授予访问权限

```java
@SmartTable(value = {"paid:RANGE:number:实付", "issued:RANGE:datetime:开票日期", "buyer:LIKE:text:购方"},
    metrics = {"paid:sum:实付合计", "paid:avg:平均实付", "buyer:distinct:购方去重数:invoice_audit"})
```

- 指标由开发人员声明。字段必须在该列表的统计字段内，最后一段可选，表示除列表权限外还需具备的权限。数值支持 `sum`、`avg`、`min`、`max`，去重计数使用 `distinct`，忽略数据库 NULL。指标授权只限制该聚合，敏感字段应从列表和分组声明中移除
- `statsGroup=issued&statsMetric=sum.paid&statsGrain=month&statsCompare=1` 按月汇总。通过 `statistics.metrics` 获取当前可用指标，默认 `count`。统计值 `amount` 为十进制字符串，`total` 和 `count` 始终表示记录数。全局值按全部匹配记录独立计算，非时间维度按指标值降序
- 日期维度支持 `day`、`month`、`year`。开启对比后批量查询本页自然上期和上年同期，基期沿用相同筛选，增长率为差额除以基期绝对值，保留两位小数。缺期、闰日无对应日期或分母为零时不返回增长率。年分组只展示一次上年对比。下钻原样保留指标、粒度和筛选，再传 `statsKey`
- 内置双 React 模板为单表或主表的可见、可查询字段生成基础指标。按字段类型和名称排除标识、敏感列等，发布前仍须确认指标含义与权限。子表没有独立入口，不计算跨表数据。旧模块可手工补充声明或增量合并控制器，无需新增 SQL

### v3.3.1 第三轮 · 筛选结果统计与明细

- 已接入 `@AiFilter`、`WebQueryBuilder` 和标准分页服务的业务列表沿用 `findPage` 和原有查看权限，无需配置模型或执行 SQL 升级。普通查询的返回结构不变
- 在已生效的列表参数上添加 `statsGroup`，传控制器声明的字段名，例如 `produceData`。日期和时间按月倒序，其他字段按数量降序、值升序。统计请求的 `pageNo` 和 `pageSize` 用于分组分页，每页支持 1 至 50 组
- `total` 是匹配记录总数，`rows` 为空数组，`statistics.groups` 返回本页分组的 `key`、`value`、`count`，`statistics.more` 表示是否还有下一页。空结果返回 0 和空分组。数据库空值单独成组
- 下钻时保留筛选及 `statsGroup`，把对应的 `key` 原样传给 `statsKey`，从第一页查询。此时 `total` 和 `rows` 仅包含组内记录，`statistics.detailKey` 回显分组标识。日期按月初至下月初的左闭右开区间查询，保留原日期限制
- 统计在数据权限和租户条件追加后执行，数据库完成计数和分组，明细复用原列表分页。只统计主表记录数，不汇总子表金额，不调用模型

### v3.3.1 第二轮 · 组合筛选

- 已接入 `@AiFilter` 和 `WebQueryBuilder` 的标准列表支持同一字段内任选一项（或），不同字段同时满足（且）。原有单值请求不变，无数据库变更。先升级全部后端，再更新两套 React，避免旧后端只读取第一项
- AI 预览和追问 `current` 中，单值使用字符串，多个值使用字符串数组，例如 `{"invoiceNo_LIKE":"AI330","buyer_LIKE":["星河办公","青禾商贸"]}`。用户确认后列表请求重复同名参数，如 `invoiceNo_LIKE=AI330&buyer_LIKE=星河办公&buyer_LIKE=青禾商贸`，不要用逗号拼接或添加数组下标
- 文本 LIKE/EQ、字典 EQ、数字 EQ 每组可选 2 至 8 个不同的值。日期与数值范围仍用单个 BEGIN 和 END。字典按当前身份校验编码，旧生成代码中声明为数字的选项沿用数字校验。禁止跨字段或、任意嵌套和多组范围
- 模型只返回变更字段的完整新值。服务端复核后供用户编辑，查询时通过原有参数绑定并为每个或条件组加括号。手动组合、查询、方案复用和翻页都不请求模型

### v3.3.1 第一轮 · 基于当前筛选追问

- `POST /api/v1/ai/filter/parse` 兼容原请求。追问时可额外传 `current`，例如 `{"invoiceNo_LIKE":"AI330","issued_BEGIN":"2026-12-01","issued_END":"2026-12-31"}`。只传用户确认发送的、已生效的白名单参数，单值为字符串，字典传编码。不传分页、排序、固定范围或业务行。无可发送条件时省略 `current`
- 每次重新检查列表权限、可用字段、当前身份的字典选项、类型与范围，通过后才请求一次模型。用户消息只包含当前条件和本次描述。模型仅给出改动，省略的参数保留，明确移除用 JSON `null`，不支持的键、空改动对象及逆序范围均拒绝
- 客户端收到的是合并、校验后的完整筛选参数，仅供预览。明确移除最后一项可得到空对象，前端提示并由用户确认清空。撤销和编辑在浏览器完成。仍使用 `FILTER` 记录调用用量，不保存对话，无新增 SQL。先更新后端再更新双 React，已接入 AI 筛选的标准模块无需重新生成

### v3.3.0 升级说明

从 v3.2.2 升级无需新增 SQL。请先更新全部后端实例，再更新 Arco Design 和 Ant Design 前端。多实例部署须共享 Redis。已有模块按需增量合并主控制器和前端 `resource.ts`，核对允许筛选和导入的字段以及角色权限。Vue 2 保留原有列表与导入流程

### v3.3.0 · Excel 智能导入

- 保留原 Excel 导入接口。新入口复用业务控制器的导入权限、字段校验、字典与分批保存逻辑。内置 React 模板为单表和主子表的主表声明 `@SmartImport`，只允许白名单内的可编辑业务字段。旧模块需合并控制器和前端资源定义，已有汽车示例可参考。本轮无需新增 SQL
- `excel/smart/inspect` 读取首张工作表第一行表头，支持 .xls 和 .xlsx，每个文件最多 10 MB、64 列、10 万行数据。可选的 `suggest` 只向模型发送待匹配表头及可选字段，不传文件名、数据行和字典选项。使用平台配置和额度，调用用途为 `IMPORT`
- `preview` 逐行检查必填、格式、字典、公式及文件内重复数据。按映射顺序转换后的整行相同才算重复，不查询数据库推测业务唯一键。最多返回前 20 行通过样例，错误超过 10 万项需拆分文件
- 智能导入兼容 Excel 数字日期和 .xlsx 的 ISO 8601 日期单元格（`t="d"`）。纯日期保留原日历日，附带时间时仅接受午夜。ISO 日期时间按秒存储，有偏移量时换算为北京时间，无偏移量时按北京时间解释。非零小数秒和无效日期定位到原单元格
- 全部通过才签发 10 分钟有效的一次性凭证。`confirm` 重新核对权限、用户、租户、资源、文件、映射、字段和字典，重新校验后每 1000 行一批，在同一事务内新增。约束冲突整批回滚，不覆盖原数据。相同身份和上下文下，同一文件和映射在提交后 10 分钟内拒绝重复提交。多实例须共享 Redis

### v3.3.0 · 业务列表 AI 筛选

用户主动描述需求 → 服务端校验查询权限和可筛选字段 → 模型转换一次 → 服务端复核条件 → 用户编辑确认 → 原列表 `findPage`

- `GET /api/v1/ai/filter/capabilities?resource=biz/invoice` 返回 `enabled`、`remote`、`version`，不可用时由 `reason` 说明原因，不返回模型名称、地址或密钥。按实际资源路径检查，不调用模型、不占用额度，提交转换时再次校验权限和额度
- `POST /api/v1/ai/filter/parse` 首次查询传 `resource`、`text`（1 至 300 字）、`remote` 和 `version`。后两项来自刚获取的能力信息，服务变更后重新确认。转换只返回普通查询参数，例如 `{"buyerName_LIKE":"星河办公","issued_BEGIN":"2026-12-01","issued_END":"2026-12-31"}`。此接口不执行列表查询，也不接受 SQL 和客户端自定义字段
- 使用平台启用的模型、并发限制及每日总额度，调用记录标为 `FILTER`，不记录提问、结果或列表数据。首次查询时模型仅接收查询描述、筛选字段元数据、日期和转换规则。日期按北京时间解释，字典名称在服务端按当前身份解析。业务角色不因此获得模型管理或生成器权限
- 基于 v3.2.2 无需额外 SQL。内置 React 模板在单表和主表的控制器上生成 `@org.opsli.common.annotation.AiFilter`，只开放支持的列表查询字段。子表仍通过主表详情访问。整组拒绝未知参数、错误类型、非法日期、逆序范围和无法对应的字典项
- 旧模块可增量合并主控制器和前端 `resource.ts`，重新编译部署。手工接入时在控制器声明 `@AiFilter({"buyerName:LIKE:text:购方名称","issued:RANGE:date:开票日期"})`，并在前端资源声明 `aiFilter: ['buyerName', 'issued']`。支持文本 LIKE/EQ、日期时间或数字 RANGE/EQ、字典 EQ（如 `state:EQ:select:状态:字典编号`，末段替换为实际编号）。先检查业务敏感字段是否应排除
- 仅面向标准 `@ApiRestController` 列表及其 `findPage` 的简单 `hasAuthority('模块_子模块_select')` 查询权限，复合鉴权不会自动开放。新菜单默认平台可见，业务租户使用时还需按业务需要配置父菜单、业务菜单、查看按钮的可见范围和角色授权，数据隔离仍由原业务接口负责

### AI 业务设计助手

助手生成、校验单表或一主一子业务草稿，可在编辑时匹配字典。需启用代码生成器，同时具备 `dev_generator_select` 和 `dev_generator_insert` 权限。未确认的草稿不存库，保存生成器定义不会建业务表、写菜单或授权

| 接口 | 用途 |
| --- | --- |
| `GET /api/v1/generator/design/capabilities` | 返回本机与远程模式的可用状态，远程启用时返回目标主机、模型名和配置版本，不探测连接 |
| `POST /api/v1/generator/design/draft` | 使用当前启用的模型，远程请求示例 `{"mode":"remote","version":1,"description":"帮我设计开票记录"}`。版本取自 capabilities，需求支持 2 到 1000 字 |
| `POST /api/v1/generator/design/revise` | v3.2.1 新增。传入 `draft`、`instruction`（2 到 1000 字）、`mode`（`model` 或 `remote`）和 `version`（取自 capabilities），返回校验后的候选草稿 |
| `POST /api/v1/generator/design/validate` | 提交编辑后的草稿，复核字段、关联和生成器已有表名，单表成功后可带入新增向导 |

草稿包含 `tableName`、`comments` 和 1 至 30 个 `fields`。每个字段需提供 `name`、`label`、`type`、布尔值 `required` / `query` / `inList` / `inForm` 及 `dictionary`（未建议时为空字符串），枚举字段可附带 `options`。类型限 `varchar`、`text`、`int`、`decimal`、`date`、`datetime`。拒绝额外属性，主键和审计列由向导统一补充

点击「生成草稿」后直接调用平台启用的模型，无需预先列举字段。可选的 `model` 模式仅支持受信任的本机 Chat Completions 服务，设置 `OPSLI_DESIGN_ENDPOINT=http://127.0.0.1:端口/v1/chat/completions`（将端口替换为实际数字）及 `OPSLI_DESIGN_MODEL` 后重启。服务需要能直接返回包含草稿 JSON 的 `choices[0].message.content` 字符串。请确保本机服务不会转发请求到外部，仅使用虚构业务描述。服务端不携带业务表、登录凭据或历史会话，不跟随重定向，单实例最多 2 个并发请求，限时 20 秒、响应上限 128 KiB。模型未配置时可以使用生成器的手动新增功能

#### v3.2.2 · 主子表草稿与生成器接入

- 新客户端在 `capabilities` 返回 `relations: true` 时给 `draft` 请求增加 `"relations":true`，由当前模型在同一次生成中判断是否需要明细。旧请求仍使用单表协议，连接测试保持单表
- 单表结果结构不变。主子表在根对象的主表字段之外增加 `detail` 对象，包含 `tableName`、`comments`、`foreignKey` 和 `fields`。每表 1 至 30 个业务字段，子表至少一个表单字段。主表 `id` 和子表关联键按默认主键类型处理，不重复列在业务字段里。表名转换后的类名、子表关联键和字段名均须避免冲突，不接受嵌套明细
- 主子表追问发送两张表的当前结构和关联键，去除两边的字典选项。模型返回 `{"main":{"add":[],"update":[],"remove":[]},"detail":{"add":[],"update":[],"remove":[]}}`，两组各自按字段名定位，沿用下方单表变更规则。只要有一组无效就拒绝整次建议，保留原草稿。每次主动生成或预览调用一次模型，不重试。双表的单次 Token 用量可能增加
- `validate` 校验两份定义及关联，仅读取已有表名。此接口不保存主子表，不带入单表向导，不生成数据库外键

**v3.2.2 升级**　从 3.2.1 升级请先备份数据库并暂停生成与同步，执行 [generator/3.2.2.sql](db-file/2.2-springboot3/generator/3.2.2.sql)，再更新全部后端实例和双 React。新装 MySQL 镜像已包含脚本。预览需安装[内置 React 模板](db-file/2.2-springboot3/react/README.md)

- `capabilities.saveRelations` 为真时支持 `POST /api/v1/generator/design/relation/save`，请求体为完整主子表草稿。需查询及新增权限，演示模式禁止写入。服务端复核字典和表名，在一次事务内新增两份未同步的生成器定义、字段及默认关联。关联键由服务端补入子表，使用与主键一致的 bigint(19) / String，必填且不展示。任一步失败回滚，重复提交不会覆盖已有表
- 成功返回 `main`、`detail`（各含 `id`、`tableName`、`comments` 和 `tableType`）及 `foreignKey`。表定义仍沿用原生成器的共享范围。新增的 `gen_design_relation` 只保存主表 ID、子表 ID 和关联键名。删除任一表定义会清除对应默认关联，另一张表保留
- `GET /api/v1/generator/design/relation/get?tableId=主表ID` 需要查询和生成权限，按主表 ID 返回默认 `childTableId` 和 `foreignKey`。重新打开「生成代码」会带入该关联，从历史恢复时沿用历史参数。修改关联字段后须重新核对配置
- 有生成权限时以两份保存回执中的 ID 调用 `logs/preview`。预览在保存事务提交后独立执行，失败可调整参数重试，已保存的定义不重复提交。预览不写生成历史，下载仍需确认文件、时间戳和指纹。保存、预览、重试和下载均不调用模型

**运行生成的主子表**

- 代码生成器、模板、AI 设计和模型管理限平台身份（平台标识 `0`，未切换租户或用户），同时校验原操作权限。业务租户即使被误授开发权限也不能使用这些接口。表定义、模板和默认关联在平台共享，方案、预设与历史仍按开发者保留
- 新表默认普通模式。手工单表在字段配置中启用多租户，AI 单表在带入向导前也可开启。AI 主子表保存接口可传布尔值 `multiTenant: true`，在同一事务中为两表添加隐藏的 `tenant_id` 列，不额外调用模型。手工关联的主子表需要分别配置，生成时拒绝混用两种模式
- 内置 Arco 和 Ant Design 表单模板根据已保存的 `tenant_id` 生成租户保护。该列不能作主键或关联键，支持 bigint、varchar 和 char。生成服务继承 `TenantCrudServiceImpl`，按登录身份填写归属、过滤查询并校验写入，列表和表单不暴露租户字段。手写 SQL 需自行实施相同约束
- 已有表开启前先备份，预览同步只允许追加可空列。暂停旧模块写入，核对并回填每条记录的租户，确保明细和主记录归属一致，再合并、部署并验证新代码。未回填的空归属记录不会出现在租户查询中。保留已启用的租户列，旧代码和历史 ZIP 不会自动升级
- 明细接口位于主表路径下的 `details/{owner}`。查询需要主表查询权限，写入还需对应的新增、修改或删除权限。请求体的关联字段须与路径一致。修改和删除须验证明细属于该主表，传入过期版本返回冲突
- 主表删除与明细写入先锁主记录，存在有效明细时拒绝整批删除。直接写数据库不会触发应用层保护。旧模块需重新生成并审查差异后合并，参见[发票模块验收](db-file/2.2-springboot3/react/README.md#验证发票主子表和增量包)

#### 继续修改草稿

新接口沿用首次生成的权限、演示模式限制、平台额度和调用记录。每轮先验证当前草稿，再核对目标类型和配置版本。发送给模型的用户内容只有当前表名、表描述、字段配置和本次修改要求，不读取业务记录，不附带历史对话。草稿和指令不写入调用记录。停止等待后已发出的请求仍可能消耗额度

修改时模型应返回 `{"add":[],"update":[{"name":"invoice_no","required":true}],"remove":[]}` 形式的 JSON。新增列须给全属性，修改列按原名定位且仅列出需变更的属性，删除列须列出原名。服务端保留其余字段与表信息，拒绝冲突、重复操作和不合规的合并结果。客户端按字段展示差异、选择采纳，带入向导时再调用 validate。字典的显示名称和存储值不会自动随草稿发给模型，字段的字典编号仍会发送

#### v3.2.1 智能字典与表单

从 3.2.0 升级，先备份数据库并暂停生成与同步，执行 [generator/3.2.1.sql](db-file/2.2-springboot3/generator/3.2.1.sql)，再更新全部后端实例和两套 React。空库使用本目录 MySQL Dockerfile 时已包含该脚本。脚本可重复执行，只新增 `gen_design_dict`，不修改共享字典和角色授权

| 接口 | 所需权限与行为 |
| --- | --- |
| `GET /api/v1/generator/design/dictionary/matches` | 生成器查询、新增及 `system_dict_select`。按 `code`、`label` 匹配本租户和有选项的共享字典，可传 `search` 主动搜索 |
| `POST /api/v1/generator/design/dictionary/create` | 在匹配权限上另需 `system_dict_insert`。提交 `code`、`name` 和 `options`，按登录会话决定租户，演示模式禁止写入 |

- 草稿生成或修改可在同一次响应中返回选项，例如 `[{"label":"待开票","value":"pending"},{"label":"已开票","value":"issued"}]`。仅支持设置了字典编号的短文本，选项为 2 至 20 个，名称和值分别去重。建议可能增加单次请求的 Token 用量，匹配、编辑、创建和关联均不调用模型
- 共享字典不含租户列。新字典单独按租户存储，编号自动加 `tdict_` 前缀。通过原有 `getDictListByCode` 接口读取，租户选项不进入共享 Redis 缓存。创建前请核对编号和选项，确认后立即写入，撤销或关闭草稿不会删除字典。租户字典在助手中查找和复用，不会出现在共享字典管理列表
- 建议的手机号、邮箱、金额和整数校验可在向导中调整。新生成的 React 表单对 2 至 3 个短选项使用单选，其余使用下拉，字典查询条件保持下拉

#### 平台 AI 管理

两套 React 从「系统配置 → 系统设置 → AI 管理」进入。入口复用 `dev_generator_select` 和 `dev_generator_model`，平台开发人员必须同时具备两项权限且未切换身份。原开发工具启用检查、演示模式和密钥保护规则保留。自 3.3.3 升级无需新 SQL，先更新全部后端实例，再更新前端

- `GET /api/v1/generator/models/history` 保留 `days`、`page`，可选 `purpose`（`DESIGN`、`FILTER`、`IMPORT`、`TEST`）和 `result`（`SUCCESS`、`FAILED`、`PENDING`）。未提供时查询全部用途或结果，筛选条件同时作用于总数和明细
- `GET /api/v1/generator/models/usage` 按用途汇总平台用量，两接口的 `days` 均为 1、7 或 30，按北京时间自然日含今天。待回执不计成功或失败，未上报用量不按零统计。统计不调用模型，不返回调用人或配置

v3.2.2 沿用平台原有的配置、密文和调用记录，按平台共享每日额度。配置及用量明细仍需要模型管理权限。既有业务租户的配置、密钥和历史留在原存储，不迁移、不合并。如原来仅为业务租户配置过模型，需在平台重新配置。第四轮无需额外的系统表迁移

从 3.1.4 升级时，先备份并暂停生成与同步，执行 [generator/3.2.0.sql](db-file/2.2-springboot3/generator/3.2.0.sql)，升级全部后端实例后再更新两套 React。已执行过 v3.2.0 前几轮脚本的开发库也要重新执行当前脚本，补建 `gen_ai_provider`。脚本新增模型配置表 `gen_ai_setting`、服务地址及密钥密文表 `gen_ai_provider`、调用记录表 `gen_ai_call` 和「模型管理」按钮，不自动授权。给指定角色同时授权 `dev_generator_select`、`dev_generator_model` 后刷新权限并重新登录。演示模式限制保存、连接测试和模型生成

- 各实例使用一致的本机服务配置。`OPSLI_DESIGN_MODELS` 为逗号分隔的模型白名单，未配置时只允许 `OPSLI_DESIGN_MODEL`。设置白名单和地址、留空默认模型时，需由平台模型管理员选择并启用。提供白名单内的默认模型时，未初始化时沿用第一轮配置，默认启用、20 秒超时、每日 100 次。可选的服务凭据 `OPSLI_DESIGN_API_KEY` 仅在服务端设置
- 平台统一维护一套配置。连接测试使用固定虚构需求，校验完整草稿，允许在开启助手前测试。按北京时间自然日计次，测试与生成共用额度，已发起的失败请求也计入。超额拦截不计。停止等待不撤销服务端请求
- 记录时间、用户 ID、模型、用途、状态、耗时和已上报用量，不记录需求正文、响应正文、地址或凭据。缺少总 Token 时，若输入输出均有上报则相加，否则标记未上报。进程中断导致的待回执记录仍占额度，不计为成功或失败

#### AI 全局设置与自定义 HTTPS 模型

升级前备份数据库并暂停调用。3.3.4 及更早版本先执行 [AI 全局设置脚本](db-file/2.2-springboot3/generator/ai-global.sql)，已升级到 3.3.5 的环境可跳过这一步。然后执行 [地址白名单脚本](db-file/2.2-springboot3/generator/ai-allowlist.sql)，更新所有后端实例，再更新两套 React。两个脚本可重复执行，新装 MySQL 镜像已按顺序包含两者。混合版本期间请勿恢复调用

使用未切换身份的平台超级管理员进入「系统配置 → 系统设置 → 常规设置 → AI 全局设置」。需要代码生成器查看、模型管理以及系统设置查看、修改权限。全局开关关闭后，不再接受业务设计、AI 筛选、智能导入、连接测试的新调用，不计次。已发出的请求继续完成。仍可维护模型、查看记录、使用普通筛选和统计。首次升级继承已有部署的模型可用状态，没有配置的环境默认关闭

1. 配置自定义服务前，准备主密钥
   - 使用项目 Compose 文件时，独立持久卷挂载于服务端。其他部署通过 `OPSLI_DESIGN_KEY_DIRECTORY` 指定专用持久目录的绝对路径。多实例须共用同一安全目录，或统一由外部密钥管理系统提供主密钥。目录权限须为 0700，密钥文件为 0600，避免使用软链接。首次点击「初始化主密钥」后安全备份该目录的 `model.key`。密钥不会通过页面或接口返回，不得放入代码、数据库或日志。迁移和重建容器时保留该卷
   - 已配置的 `OPSLI_DESIGN_MASTER_KEY` 优先使用，值为 32 个随机字节的 Base64 编码。已有密文或密钥初始化记录时禁止重新生成，丢失时恢复原密钥，不能用新密钥解开旧密文
   - 「服务地址白名单」默认关闭，自定义服务只需在模型配置中填写一次 API 地址。开启后每行填写一个允许的模型服务地址，最多 32 个，按补全后的接口精确匹配。名单为空时拒绝所有自定义地址。关闭开关保留已保存的名单。升级后旧版主动保存过的名单继续生效，包括显式保存的空名单
   - 根地址补全为 `/v1/chat/completions`，版本路径补全为 `/chat/completions`。禁止账号、查询参数、片段和重定向。已设置 `OPSLI_DESIGN_ALLOWED_ENDPOINTS` 的部署始终受运维批准的逗号分隔列表限制。未设置运维名单时，默认支持公网和内网 HTTPS、后端本机 HTTP。平台超级管理员可在「AI 全局设置」中开启白名单，按补全后的服务地址精确匹配。关闭时保留名单，不按名单限制地址。请求前检查解析结果。部署时仍需配置网络出口限制
   - 本机 HTTP 仅接受 localhost、127.0.0.1 或 [::1]，localhost 会转换为 IPv4 回环地址。本机指运行后端的主机或容器。后端与模型不在同一网络命名空间时，使用内网 HTTPS 地址并确保证书受信任。仅批准可信的模型接口，禁止把普通管理端口加入名单
2. 通过 HTTPS 访问 OPSLI。在「系统配置 → 系统设置 → AI 管理 → 模型配置 → 配置自定义服务」录入地址、模型名和 API Key。平台共用一套配置。管理页面可查看地址，密钥使用 AES-256-GCM 加密并绑定平台存储标识和目标地址，接口不回显密钥。原地址留空密钥时沿用旧值，更换地址需重新录入。本机 HTTP 免鉴权服务首次配置时可不填 API Key，不发送鉴权头
3. 开启并保存 AI 全局开关。保持「允许助手调用」关闭，保存后点击「测试连接」。测试会向服务发送固定的虚构设备需求并校验返回的单表草稿，可能计费。测试成功后按需开启调用并再次保存
4. 根据平台模型配置自动确定调用目标。远程服务仅在用户点击生成后才提交 `mode=remote` 和当前配置的 `version`，配置变化时需重新确认。`mode=model` 只调用本机服务。保留 v3.2.0 旧客户端明确请求的 `mode=offline`，不会外发。新版助手不使用此模式，模型失败也不会降级为规则解析。移除自定义服务会删除平台的密钥密文并停用助手调用，保留调用记录

| 接口（前缀 `/api/v1/generator/models`） | 说明 |
| --- | --- |
| `GET /global` | 平台超级管理员查看总开关、白名单开关、允许地址、部署限制、主密钥状态与版本 |
| `POST /global` | 提交 `enabled`、`allowlistEnabled` 和 `version`。仅当开启白名单时提交 `endpoints` 数组。旧客户端只传总开关、地址数组和版本时仍强制匹配名单。并发修改返回 10107 |
| `POST /global/initialize` | 仅提交 `version`，一次性初始化服务端主密钥 |
| `GET /configuration` | 全局开关状态、平台配置、允许的模型、服务是否已配置及今日已用次数 |
| `POST /save` | 传入配置中的 `model`、`enabled`、`timeoutSeconds`（1–20）、`dailyLimit`（1–10000）和 `version`，版本冲突返回 10107 |
| `POST /custom` | 仅接受项目公钥加密的 `encryptData`，加密前为 `/save` 的五个字段加 `endpoint`、`apiKey` |
| `POST /removeCustom` | 传入当前保存的 `version`，移除自定义服务 |
| `POST /test` | 仅传入当前保存的 `version`，成功返回模型名、耗时和总 Token |
| `GET /history?days=1&page=1` | 今天、近 7 天或近 30 天的汇总与明细，每页 10 条 |

#### 从草稿到客户管理模块

使用 [React 模板与客户样例验证说明](db-file/2.2-springboot3/react/README.md) 准备两套模板。第三轮沿用前两轮的数据库升级脚本。先更新全部后端，再更新两套 React。保存表定义后，新增接口在 `data` 中返回新表 ID，可继续预览代码、下载、同步及核对菜单。每项操作分别校验权限，下载不自动部署，也不写业务库

- 新版双 React 通过 `POST /api/v1/generator/logs/menuPreview` 提交 `tableId`、`menuParentId`，查看最近生成记录对应的菜单、路由、页面组件和六项权限。选择已存在的站内上级目录，避免使用生产环境隐藏的开发示例目录
- 确认时调用 `POST /api/v1/generator/logs/confirmMenu`，附上预览的 `fingerprint`。重新核对生成记录、上级菜单和路径、组件、权限冲突。变更后重新预览。两个接口均需 `dev_generator_createMenu` 和 `system_menu_select`，旧客户端的 `createMenu` 接口保留。新建按钮不修改角色授权

### v3.1.4 结构检测历史、SQL 导出和批量同步

- 支持从生成方案检测结构、筛选异常及导出完整报告，按开发者账号和表保存快照，支持跨页对比
- 单表和批量同步预览支持导出 MySQL 增量脚本。批量同步先复核整批指纹，再逐表复核和执行，失败即停止，已提交的 DDL 无法整批回滚
- 从 3.1.3 升级前请备份并暂停生成与同步，执行 [generator/3.1.4.sql](db-file/2.2-springboot3/generator/3.1.4.sql)，升级全部后端实例后再更新前端，最后恢复操作

### v3.1.3 跨页选表、生成方案、批量检测和增量生成

- `POST /api/v1/generator/logs/batchDefaults` 只读核对 2 至 10 张同类型表，要求同时具备 `dev_generator_select` 和 `dev_generator_create` 权限。请求 `tables` 数组按顺序提供 `id`、`tableName` 和 `tableType`，响应逐项返回 `tableId`、当前描述 `comments` 和最近生成记录 `last`
- 表名或类型变化、记录不可见时拒绝整个清单，提示重新选表。该接口不保存生成记录，预览和下载沿用原有指纹及版本校验
- 生成方案接口位于 `/api/v1/generator/plans`，需要查询和生成权限。`GET /list` 仅返回当前开发者的方案，`POST /save` 保存公共配置及有序表清单，更新与 `POST /delete` 必须带方案 ID 和版本。冲突返回 `10107`，同名返回 `50173`。不保存生成记录版本、文件选择和源码
- `POST /api/v1/generator/table/inspectBatch` 接受 `{"ids":["1","2"]}`，需查询权限。只读检测 2 至 10 张不同表，按请求顺序返回报告或该表的业务错误，不执行同步
- 单表及批量预览的 `changes` 与文件一一对应，取值为 `NEW`、`CHANGED`、`SAME`。按开发者账号、表、模板和完整相对路径比较内容摘要，忽略换行差异及内置 Java 模板的生成时间注释。首次升级无摘要时，从该表最近 10 次历史中找同模板的最新文件，未找到的按新增处理
- 下载时仍需提交预览指纹和文件编号。批量可用 `skip: true` 并传空字符串 `selected` 跳过整张表，仍校验版本和指纹，整批至少选择一个文件。摘要与历史在同一事务更新，只更新实际选中的文件。跳过表不写生成记录和历史
- 修复 `PackageUtil` 扫描 JAR 时类加载或过滤器异常导致文件句柄泄漏的问题
- 从 3.1.2 升级前备份并暂停生成和同步，执行 [generator/3.1.3.sql](db-file/2.2-springboot3/generator/3.1.3.sql) 新增 `gen_code_plan`、`gen_code_file`。先升级全部后端实例，再更新 React 双前端，最后恢复操作。旧版单表及批量生成接口保留

### v3.1.2 批量生成、个人预设和结构检测与历史对比

从 3.1.1 升级时先备份数据库，执行 [3.1.2.sql](db-file/2.2-springboot3/generator/3.1.2.sql) 新建个人预设表，再升级全部后端实例，最后更新两套 React 前端。旧库还需先完成 3.1.1 的生成历史表升级。新库 Dockerfile 已包含两份增量，已有库不要重放初始化脚本

- `POST /api/v1/generator/logs/previewBatch` 与 `createBatch` 使用 `dev_generator_create` 权限。一次独立生成 2 至 10 张同类型的表，预览源码总量不超过 8 MiB。下载前重新渲染并检查整批参数、指纹和选择编号。各表记录及历史在同一事务中保存，成功后按表名分目录输出 ZIP。若传输中断，可在各表的生成历史中核对已保存的版本
- `/api/v1/generator/presets` 下的个人预设使用同一生成权限，按开发者账号和表类型隔离。只保存包路径、模块名、作者和模板，更新及删除校验版本
- `GET /api/v1/generator/table/inspect?id=表ID` 使用 `dev_generator_select` 权限，只读比较 MySQL 字段名、支持的字段类型、长度、精度、主键和非空约束。未覆盖索引、默认值、注释和列顺序。检测不触发 DDL 或变更同步状态，实际同步仍需独立权限和预览确认

- Arco 和 Ant Design 可跨页对比两次生成的文件和参数。单表生成在事务提交后发送 ZIP，避免连续生成后历史列表暂时缺少最新记录。下载中断可在生成历史中重新下载

### v3.1.1 代码生成与历史回溯

从 v3.1.0 升级时请先备份数据库，执行 [3.1.1.sql](db-file/2.2-springboot3/generator/3.1.1.sql) 新建历史表，再依次更新全部后端和前端。新库使用该目录的 MySQL Dockerfile 初始化时会自动执行增量脚本。已有数据库请勿重放初始化 SQL

代码生成支持预览、校验内容指纹、按文件下载和历史版本回溯。内置 React 模板可生成一层主子表及关联明细接口，明细复用主表权限，有明细时禁止删除主记录

### v3.1.0 个人消息中心

升级顺序为个人消息表 → 通知公告增量 → 全部后端实例 → 两套 React 前端

已有数据库先执行 [3.1.0-inbox.sql](db-file/2.2-springboot3/3.1.0-inbox.sql)，已经有个人消息表的环境直接执行下一步。然后执行 [3.1.0-notice.sql](db-file/2.2-springboot3/3.1.0-notice.sql)，新建 `sys_notice_document`，早期公告库重跑该脚本可补齐可空的 `published_by` 发送人字段。在 `sys_inbox_message` 追加可空的公告编号、隐藏时间和唯一索引，并在组织机构下登记管理权限。更新前备份，已有库请勿重放初始化 SQL 或切换数据目录

全新空库使用 [2.2-springboot3/Dockerfile](db-file/2.2-springboot3/Dockerfile) 构建时已包含初始化和两份增量，启动 MySQL 时设置 `MYSQL_DATABASE` 为实际库名。仓库的 `docker-compose-server.yml` 仍指向旧的 `2.0版本` 构建目录，不会自动执行增量

登录成功、带操作日志注解的批量删除成功和 Excel 附件生成后会写入个人通知。通知只包含事件摘要，不写入请求参数、文件或下载凭证。通知写入失败会记录服务端告警，不重试业务操作。消息时间使用北京时间

登录后访问 `/api/v1/system/inbox`，GET `/unread` 读取未读数，GET `/page` 通过 `page`、`size`、`unread` 分页筛选，每页最多 5 条。POST `/read`、`/delete` 接收 `id`，POST `/read-all` 接收列表最新消息 ID `through`，保留之后到达的未读消息。接收者取原始登录账号，租户取当前切换租户或所属租户。演示模式沿用已有写入限制

### v3.1.0 通知公告与业务发送

- 使用角色菜单授权中的「组织机构 → 通知公告管理」分配 `system_notice_manage`。该权限可以查看本租户接收人、模板、公告和阅读名单，以及面向本租户全员发布。增量不向普通角色自动授权。沿用旧 Redis 的升级环境需按现有权限刷新流程使相关账号的权限缓存失效并重新登录，检查 `getInfo` 的 `perms`
- `POST /api/v1/system/menu/findMenuTree?messageMenu=true` 在本次响应中加入「消息管理」。所有登录用户均有「我的消息」，有管理权限时另有「通知公告」「消息模板」「发送记录」。不修改菜单缓存或任何角色授权。未带此参数的客户端沿用原菜单
- `GET /api/v1/system/notice/records?state=sent&page=1&q=` 按租户和标题查询已发送记录，状态支持 `sent`、`published`、`withdrawn`，每页 5 条。返回公告、原发送时间、发送人、接收数和已读数。旧记录没有发布人时返回空值，不以撤回人代替
- 管理接口基址为 `/api/v1/system/notice`。草稿和模板用 POST `/save` 创建或编辑，更新和删除均校验版本。GET `/list` 按状态、标题分页，GET `/options` 搜索当前租户启用用户、角色、部门。POST `/resolve` 将模板渲染为可编辑的纯文本
- GET `/preview` 传入草稿 `id` 和 `version`，核实人数后将两者和返回的 `fingerprint` 作为参数 POST 到 `/publish`。重复发布、版本冲突、收件名单变化均被拒绝。发布结果和个人收件记录在同一事务内写入。POST `/withdraw` 撤回，已送达的内容可能已被阅读
- GET `/stats?id=1&filter=unread&page=1` 返回应收、已读人数及个人阅读状态，可用 `all`、`read`、`unread`。按用户标记已读的时间统计，个人删除、管理员撤回均保留回执
- SSE 订阅 `GET /api/v1/system/inbox/stream` 使用登录请求头 `T-Authorization`，事件仅提示客户端刷新，不传递正文或令牌。每 20 秒发送心跳，连接 5 分钟后重新鉴权。反向代理应支持流式传输，保留请求头并尊重 `X-Accel-Buffering: no`，读取超时需大于心跳间隔。SSE 仅通知同一后端实例的连接，其他实例和断线期间由最多每分钟一次的前台轮询补齐

业务模块可以注入 `org.opsli.api.web.system.inbox.NotificationSender` 并调用 `send(Request)`，也可以用同一登录身份 POST JSON 到 `/api/v1/system/notice/send`。两者均校验管理权限并从当前身份取得租户。调用直接发布，每次调用生成独立公告，请勿盲目重试

```json
{
  "title": "维护通知",
  "content": "周五晚 22 点进行维护",
  "audience": { "type": "user", "ids": ["123"] }
}
```

`type` 可选 `user`、`role`、`org`、`all`，指定对象时传入 1 至 100 个字符串 ID，部门仅含直属成员，多个对象取并集。全员显式传入 `"type": "all", "ids": []`，按当前租户启用且未删除的账号投递。统一接口也可使用已保存模板，示例中模板正文为 `{{date}} 进行维护`

```json
{
  "templateId": "42",
  "templateVersion": 1,
  "variables": { "date": "周五晚 22 点" },
  "audience": { "type": "role", "ids": ["123"] }
}
```

变量名由英文字母开头，可含数字和下划线，最长 32 位。模板只执行文本替换，替换后标题和正文分别限制为 120 和 500 字。返回 `data.id` 和 `data.recipients` 供后续跟踪

### v3.1.0 工作台活动摘要

新增 `GET /api/v1/system/op-logs/recent`，沿用行为日志查询权限 `system_op_logs_select` 和服务层租户过滤。接口不接收分页、排序或租户参数，按创建时间和 ID 降序返回最多 5 条记录，不执行总数查询

`data` 为数组，每项包含 `id`、`description`、`operationType`、`operator` 和 `createTime`。操作人优先显示真实姓名，空白时使用账号。工作台不读取请求参数和返回值，完整日志仍使用原分页接口

工作台摘要接口沿用原日志表。完整升级 v3.1.0 需先执行上方消息表增量

### v3.0.1 生成器和上传修复

先更新所有后端实例，再更新前端，升级期间暂停使用同步功能，避免旧实例执行删表重建。本次修复无需迁移业务库，已安装的 React 模板无需重复安装

- 同步权限仍为 `dev_generator_sync`。先 POST `/api/v1/generator/table/syncPreview?id=...`，核对 `tableName`、`operation` 和 `columns`，确认后 POST `/api/v1/generator/table/sync`，同时传入查询参数 `id` 和预览返回的 `fingerprint`。旧客户端只传 ID 无法同步
- MySQL 仅支持建表和追加可空列。已有表不改字段、注释、索引、默认值或列顺序。删除、改名、改变字段类型或约束、新增非空列会阻止本次变更，需单独审核迁移。表和字段名限制为 1 至 64 个英文字母、数字或下划线
- MySQL 表结构变更与状态更新无法一起回滚。预览过期或写入中断时，先核对实际库表，再重新预览。若结构已一致，可仅更新同步状态
- 核心模块显式依赖又拍云 SDK。使用正常构建的启动 JAR 即可加载本地和又拍云存储实现，仍需按实际存储提供方配置路径或凭据
- 生成代码时排除由 MySQL 自动初始化和更新、且未配置展示、查询或显式校验的隐藏时间戳。已导出的旧代码需重新生成并审核差异后合并，参见[生成样例编译检查](db-file/2.2-springboot3/react/README.md#验证生成的汽车模块)

### 已有环境升级

- 应用使用 Spring Boot 4.2 和 Java 25，部署前同步更新运行镜像。若挂载了应用目录，确认目录内的 `app.jar` 是本次构建产物
- Redis 镜像更新为 6.2.24，沿用原配置和持久化目录。升级前备份数据，在隔离环境验证恢复、登录和缓存读写
- MySQL 复用 `/var/mysql/data`，无需创建新的业务库。默认构建 8.0.46，仅用于原 8.0 系列过渡。启动更新后的数据库镜像可能升级数据文件，先备份并验证可恢复性
- 迁往 MySQL 8.4 LTS 前，按 [MySQL 升级路径](https://dev.mysql.com/doc/refman/8.4/en/upgrade-paths.html) 在备份副本上演练，检查账户认证插件、字符集和表名大小写设置。8.4 默认禁用 [mysql_native_password](https://dev.mysql.com/doc/refman/8.4/en/native-pluggable-authentication.html)
- 确认升级窗口后可设置 `OPSLI_MYSQL_VERSION=8.4.13.1`，执行 `docker compose -f docker-compose-server.yml build opsli-boot-mysql` 构建镜像。构建不会启动数据库，正式切换前请停写并完成最终备份。回退时使用升级前的备份和匹配的旧镜像，不要让旧镜像直接打开已升级的数据文件

## 在线演示

> - 地址：<a href="https://demo.opsli.bedebug.com" target="_blank">https://demo.opsli.bedebug.com</a>
> - 账号：demo
> - 密码：Aa123456

--------------------------------------------

> -  数据库监控/系统接口
> -  账号: admin
> -  密码: 123456

## 功能特点

**高扩展登录**：基于Spring Security 改造的高扩展接口，便于后期支持邮箱、手机、账号密码、第三方等登录

**高扩展API管控**：自动支持v1-vn 多版本、多终端接口兼容，业务扩展不打架

**代码生成**：采用自研的代码生成器 + JFinal Enjoy 模板引擎，内置 `ReactArcoDesign` / `ReactAntDesign` 与经典模板，在线可视化生成并导出前后端代码，支持在线编辑自定义代码模板

**结构检测历史与批量同步（v3.1.4）**

从 3.1.3 升级前备份并暂停生成与同步，执行 [检测历史增量脚本](db-file/2.2-springboot3/generator/3.1.4.sql)，升级全部后端实例后再更新两套 React 应用，最后恢复操作。脚本仅新增 `gen_inspection_history`，可重复执行。历史按开发者账号和表隔离，保存字段定义和差异，不含业务数据，不自动清理，请按容量和保密要求制定留存策略

下列接口均位于 `/api/v1/generator/table/`

- `POST inspectBatch` 传 `ids` 与 `archive: true`，逐表保存 1 至 10 张表的成功检测结果，演示受限账号只检测。原有 `GET inspect` 和未请求归档的批量检测保持只读。查询及归档均需 `dev_generator_select`
- `GET inspectionHistory` 传 `tableId`，按 ID 降序取 11 条，展示 10 条，下一页传第 10 条 ID 为 `before`。`GET inspectionSnapshot` 传 `tableId` 和记录 `id`，返回检测结果及全部字段
- `POST syncBatchPreview` 传 `tables` 数组，每项含 `id`、`tableName`。预览和 `POST syncBatch` 均需查询和同步权限，限 2 至 10 张不同的表。提交时每项还需预览返回的 `fingerprint`，服务端先校验整批，逐表再次校验并执行，仅允许建表、追加可空列或更新同步状态
- `POST syncScript` 需 `dev_generator_sync`，同样传入表和指纹，支持 1 至 10 张表。服务端重新计算 SQL，返回 UTF-8 脚本文本，不执行、不更新状态。导出后离线执行不再自动复核指纹，请核对目标库并备份
- MySQL DDL 会隐式提交。批量执行途中失败会中止，需逐表检查 `success`、`failed`、`skipped`，不能仅凭外层响应判断成功。同步状态更新失败时 DDL 可能已提交，请重新检测并核对实际状态

生成预览与按文件下载共用 `dev_generator_create` 权限。按需依次执行 [生成历史升级脚本](db-file/2.2-springboot3/generator/3.1.1.sql)、[个人预设升级脚本](db-file/2.2-springboot3/generator/3.1.2.sql)、[生成方案与增量摘要升级脚本](db-file/2.2-springboot3/generator/3.1.3.sql)、[检测历史升级脚本](db-file/2.2-springboot3/generator/3.1.4.sql)、[模型管理升级脚本](db-file/2.2-springboot3/generator/3.2.0.sql)、[租户字典升级脚本](db-file/2.2-springboot3/generator/3.2.1.sql) 和 [主子表关联脚本](db-file/2.2-springboot3/generator/3.2.2.sql)，再升级全部后端，最后更新两套 React 前端。Vue 2 仍可按原接口直接下载全量 ZIP

- `POST /api/v1/generator/logs/preview` 使用与生成相同的表单参数，返回按路径排序的 `files`、预览时间 `stamp` 与内容指纹 `fingerprint`，不保存生成记录
- `GET /api/v1/generator/logs/create` 在原参数上附加 `stamp`、`fingerprint` 与逗号分隔的 `selected` 文件下标（从 0 开始）。服务端重新渲染，核对全部文件路径和内容后仅打包所选文件。超过 30 分钟或内容变化返回 `50145`，生成记录冲突返回 `10107`。更新时请回传查询所得的 `id` 和 `version`，包括初始版本 0
- 主子表生成在预览和确认时同时提供 `childTableId` 和 `foreignKey`，支持内置 React 模板的一层一对多关联。主表与子表各自使用单列 id 主键，关联字段须为子表实际业务列，数据库类型与主键匹配、Java 类型为 String。当前按主记录先保存、明细分别维护的方式生成，明细接口路径为 `/{module}/{submodule}/details/{owner}/...`，复用主表菜单权限。首次集成需同时合入主表服务、明细服务及前端资源
- `GET /api/v1/generator/logs/history?tableId=...` 查询当前开发者的生成版本，按 ID 降序，最多返回 11 条。显示前 10 条，若有第 11 条，使用第 10 条 ID 作为下一页的 `before`。同目录下 `revision`、`downloadRevision` 均传 `tableId` 与历史 `id`。下载历史无需重新渲染，不写新版本
- `gen_code_history` 在生成事务内压缩保存实际选中的源码和配置，不记录浏览器本地文件。历史从升级后开始，不自动清理，需按项目容量和源码保密要求安排数据库备份与保留策略。回溯只提供历史文件及参数，不执行数据库回滚或应用部署



**多租户功能**：采用自研完善的多租户SaaS功能，提供行业SaaS全套解决方案

**登录安全**：登录数据采用双向加密模式，后台一键式切换加密秘钥，保障登录用户隐私安全

**数据安全**：支持自定义注解，一键式加密数据

**缓存安全**：采用自研的 Security Cache，解决缓存穿透、击穿、雪崩问题

**身份安全**：修改邮箱、手机号或忘记密码时，有独立的身份认证鉴权

**在线文档**：通过接入SpringDoc，实现在线API文档的查看与调试;

**业务分离**：采用前后端分离架构，v3.0 默认配套 `opsli-ui` React 18 双主题前端（`opsli-arco` / `opsli-antd`），同时兼容历史 `vue-admin-better`


## 扩展登录
![opsli-login-auth](https://gitee.com/hiparker/opsli-ui/raw/master/repository-images/login-auth-code.jpeg)


## 系统预览
![opsli-login](https://gitee.com/hiparker/opsli-ui/raw/master/repository-images/login.jpg)

![opsli-2](https://gitee.com/hiparker/opsli-ui/raw/master/repository-images/opsli-2.jpg)

![opsli-3](https://gitee.com/hiparker/opsli-ui/raw/master/repository-images/opsli-3.jpg)

![opsli-self](https://gitee.com/hiparker/opsli-ui/raw/master/repository-images/self.jpg)

![opsli-auth](https://gitee.com/hiparker/opsli-ui/raw/master/repository-images/auth.jpg)

![opsli-4](https://gitee.com/hiparker/opsli-ui/raw/master/repository-images/opsli-4.jpg)

![opsli-5](https://gitee.com/hiparker/opsli-ui/raw/master/repository-images/opsli-5.jpg)

![opsli-7](https://gitee.com/hiparker/opsli-ui/raw/master/repository-images/opsli-7.jpg)

![opsli-8](https://gitee.com/hiparker/opsli-ui/raw/master/repository-images/opsli-8.jpg)

![opsli-setting](https://gitee.com/hiparker/opsli-ui/raw/master/repository-images/setting.jpg)

![opsli-9](https://gitee.com/hiparker/opsli-ui/raw/master/repository-images/opsli-9.jpg)


## 代码结构
```
.
├── opsli-api                                               对外API 控制中心
│   ├── src
│   │   ├── main
│   │   │   ├── java
│   │   │   │   └── org
│   │   │   │       └── opsli
│   │   │   │           └── api
│   │   │   │               ├── base                          API 基础
│   │   │   │               ├── web                           API Web层
│   │   │   │               └── warpper                       API 封装对象
│   │   │   │
├── opsli-base-support                                      基础模块
│   ├── opsli-common                                          基础 - 公共模块
│   │   ├── src
│   │   │   ├── main
│   │   │   │   ├── java
│   │   │   │   │   └── org
│   │   │   │   │       └── opsli
│   │   │   │   │           └── common
│   │   │   │   │               ├── annotation                  公共模块 - 注解类
│   │   │   │   │               ├── api                         公共模块 - Result内部文件(暂时无用)
│   │   │   │   │               ├── base                        公共模块 - 基础类
│   │   │   │   │               ├── constants                   公共模块 - 常量
│   │   │   │   │               ├── enums                       公共模块 - Enums
│   │   │   │   │               ├── exception                   公共模块 - 异常类
│   │   │   │   │               ├── msg                         公共模块 - 信息
│   │   │   │   │               ├── thread                      公共模块 - 线程相关
│   │   │   │   │               └── utils                       公共模块 - 工具类
│   │   │   │   │
│   └── opsli-core                                          基础 - 核心模块
│       ├── src
│       │   ├── main
│       │   │   ├── java
│       │   │   │   └── org
│       │   │   │       └── opsli
│       │   │   │           ├── core                        核心
│       │   │   │           │   ├── api                         核心模块 - API接口相关（登录Token缓存）
│       │   │   │           │   ├── autoconfigure               核心模块 - 自动配置
│       │   │   │           │   │   ├── conf                      自动装配
│       │   │   │           │   │   └── properties                配置文件注入
│       │   │   │           │   ├── base                        核心模块 - 基础类 Entity Service
│       │   │   │           │   ├── cache                       核心模块 - 缓存处理
│       │   │   │           │   ├── eventbus                    核心模块 - 消息事件
│       │   │   │           │   ├── filters                     核心模块 - 过滤器
│       │   │   │           │   │   ├── aspect                     AOP切面
│       │   │   │           │   │   └── interceptor                Spring拦截器
│       │   │   │           │   ├── general                     核心模块 - 其他处理器
│       │   │   │           │   ├── handler                     核心模块 - 异常拦截处理
│       │   │   │           │   ├── holder                      核心模块 - 上下文数据
│       │   │   │           │   ├── listener                    核心模块 - 系统监听器
│       │   │   │           │   ├── log                         核心模块 - 日志处理
│       │   │   │           │   ├── msg                         核心模块 - 信息
│       │   │   │           │   ├── options                     核心模块 - 系统参数
│       │   │   │           │   ├── persistence                 核心模块 - 查询条件构造器
│       │   │   │           │   │   └── querybuilder
│       │   │   │           │   │       └── chain               核心模块 - 查询条件构造器 - 责任链(例: 租户处理)
│       │   │   │           │   ├── security                    核心模块 - 权限验证
│       │   │   │           │   │   ├── filter                       拦截器
│       │   │   │           │   │   └── service                      获取用户的Service
│       │   │   │           │   └── utils                       核心模块 - 工具类
│       │   │   │           └── pligins                   插件
│       │   │   │               └── oss                         插件模块 - OSS文件存储
│       │   │   │
├── opsli-modulars                                        业务
│   ├── opsli-modulars-generator                              代码生成器
│   │   ├── src
│   │   │   ├── main
│   │   │   │   ├── java
│   │   │   │   │   └── org
│   │   │   │   │       └── opsli
│   │   │   │   │           ├──core                           代码生成器 - 核心包
│   │   │   │   │           │   └── generator
│   │   │   │   │           │       ├── enums                   代码生成器 - 枚举类
│   │   │   │   │           │       ├── exception               代码生成器 - 异常类
│   │   │   │   │           │       ├── msg                     代码生成器 - 信息类
│   │   │   │   │           │       ├── strategy                代码生成器 - 策略类
│   │   │   │   │           │       └── utils                   代码生成器 - 工具包
│   │   │   │   │           │
│   │   │   │   │           └── modulars                      代码生成器 - 业务包
│   │   │   │   │               └── generator
│   │   │   │   │                   ├── column                  代码生成器 - 表结构
│   │   │   │   │                   ├── createrlogs             代码生成器 - 生成记录
│   │   │   │   │                   ├── general                 代码生成器 - 同步数据库执行器
│   │   │   │   │                   ├── importable              代码生成器 - 数据库导入
│   │   │   │   │                   └── table                   代码生成器 - 表管理
│   │   │   │   │
│   └── opsli-modulars-system                               系统模块
│       ├── src
│       │   ├── main
│       │   │   ├── java
│       │   │   │   └── org
│       │   │   │       └── opsli
│       │   │   │           └── modulars
│       │   │   │               ├── system                    系统模块 - 系统配置
│       │   │   │               │   ├── area                    系统模块 - 地域
│       │   │   │               │   ├── dict                    系统模块 - 字典
│       │   │   │               │   ├── login                   系统模块 - 登录
│       │   │   │               │   │   ├── dto                   系统模块 - 登录 - DTO
│       │   │   │               │   │   ├── event                 系统模块 - 登录 - 消息事件
│       │   │   │               │   │   ├── handler               系统模块 - 登录 - 前置、成功、失败处理器
│       │   │   │               │   │   ├── vo                    系统模块 - 登录 - 返回数据
│       │   │   │               │   │   └──web                    系统模块 - 登录 - 接口控制器
│       │   │   │               │   ├── logs                    系统模块 - 日志
│       │   │   │               │   ├── menu                    系统模块 - 菜单
│       │   │   │               │   ├── monitor                 系统模块 - 系统监控
│       │   │   │               │   ├── options                 系统模块 - 参数配置
│       │   │   │               │   ├── org                     系统模块 - 组织机构
│       │   │   │               │   ├── role                    系统模块 - 角色
│       │   │   │               │   ├── tenant                  系统模块 - 租户
│       │   │   │               │   └── user                    系统模块 - 用户
│       │   │   │               │
│       │   │   │               └── tools                     工具包
│       │   │   │                   ├── api                     工具包 - 版本控制API测试类
│       │   │   │                   ├── common                  工具包 - 公共服务
│       │   │   │                   ├── email                   工具包 - 邮件包
│       │   │   │                   ├── oss                     工具包 - 文件存储
│       │   │   │                   └── searchhis               工具包 - 搜索历史
│       │   │   │
├── opsli-plugins                                  插件
│   ├── opsli-plugins-crypto                              加解密插件包
│   │   ├── src
│   │   │   ├── main
│   │   │   │   ├── java
│   │   │   │   │   └── org
│   │   │   │   │       └── opsli
│   │   │   │   │           └── plugins
│   │   │   │   │               └── crypto
│   │   │   │   │                   ├── enums                 加解密插件包 - 枚举
│   │   │   │   │                   ├── exception             加解密插件包 - 异常处理类
│   │   │   │   │                   ├── model                 加解密插件包 - 模型
│   │   │   │   │                   ├── msg                   加解密插件包 - 异常消息
│   │   │   │   │                   ├── spring                加解密插件包 - Spring集成相关内容
│   │   │   │   │                   └── strategy              加解密插件包 - 加解密策略 包含 对称、非对称等等
│   │   │   │   │
│   ├── opsli-plugins-email                               邮件插件包
│   │   ├── src
│   │   │   ├── main
│   │   │   │   ├── java
│   │   │   │   │   └── org
│   │   │   │   │       └── opsli
│   │   │   │   │           └── plugins
│   │   │   │   │               └── email
│   │   │   │   │                   ├── conf                  邮件插件包 - 配置文件
│   │   │   │   │                   ├── exception             邮件插件包 - 异常处理类
│   │   │   │   │                   ├── msg                   邮件插件包 - 异常消息
│   │   │   │   │                   ├── service               邮件插件包 - 处理类
│   │   │   │   │                   └── wrapper               邮件插件包 - 包装器
│   │   │   │   │
│   ├── opsli-plugins-excel                               Excel插件
│   │   ├── src
│   │   │   ├── main
│   │   │   │   ├── java
│   │   │   │   │   └── org
│   │   │   │   │       └── opsli
│   │   │   │   │           └── plugins
│   │   │   │   │               └── excel
│   │   │   │   │                   ├── annotation            Excel插件 - 注解
│   │   │   │   │                   ├── exception             Excel插件 - 异常类
│   │   │   │   │                   ├── factory               Excel插件 - 工厂
│   │   │   │   │                   ├── listener              Excel插件 - 监听器
│   │   │   │   │                   └── msg                   Excel插件 - 信息
│   │   │   │   │
│   └── opsli-plugins-redis                               Redis缓存插件(一级缓存)
│   │   ├── src
│   │   │   ├── main
│   │   │   │   ├── java
│   │   │   │   │   └── org
│   │   │   │   │       └── opsli
│   │   │   │   │           └── plugins
│   │   │   │   │               └── redis
│   │   │   │   │                   ├── conf                  Redis缓存插件 - 自动装配
│   │   │   │   │                   ├── exception             Redis缓存插件 - 异常类
│   │   │   │   │                   ├── jsonserializer        Redis缓存插件 - json特殊处理器
│   │   │   │   │                   ├── lock                  Redis缓存插件 - 分布式锁
│   │   │   │   │                   ├── msg                   Redis缓存插件 - 信息
│   │   │   │   │                   ├── pushsub               Redis缓存插件 - 消息订阅
│   │   │   │   │                   └── scripts               Redis缓存插件 - 脚本处理
│   │   │   │   └── resources
│   │   │   │   │    └── lua                                  Redis缓存插件 - Lua脚本
│   │   │   │   │
│   └── opsli-plugins-redisson                            Redisson分布式锁
│   │   ├── src
│   │   │   ├── main
│   │   │   │   ├── java
│   │   │   │   │   └── org
│   │   │   │   │       └── opsli
│   │   │   │   │           └── plugins
│   │   │   │   │               └── redis
│   │   │   │   │                   ├── annotation            Redisson分布式锁 - 注解
│   │   │   │   │                   ├── conf                  Redisson分布式锁 - 自动装配
│   │   │   │   │                   ├── constant              Redisson分布式锁 - 常量
│   │   │   │   │                   ├── enums                 Redisson分布式锁 - 枚举类
│   │   │   │   │                   ├── properties            Redisson分布式锁 - 配置类
│   │   │   │   │                   └── strategy              Redisson分布式锁 - 策略
│   │   │   │   │
│   ├── opsli-plugins-security                            安全认证插件包
│   │   ├── src
│   │   │   ├── main
│   │   │   │   ├── java
│   │   │   │   │   └── org
│   │   │   │   │       └── opsli
│   │   │   │   │           └── plugins
│   │   │   │   │               └── security
│   │   │   │   │                   ├── authentication        安全认证插件包 - 识别器
│   │   │   │   │                   ├── checker               安全认证插件包 - 检查器
│   │   │   │   │                   ├── eventbus              安全认证插件包 - 消息事件
│   │   │   │   │                   ├── eventdto              安全认证插件包 - 消息事件DTO
│   │   │   │   │                   ├── exception             安全认证插件包 - 异常
│   │   │   │   │                   ├── handler               安全认证插件包 - 登陆处理器
│   │   │   │   │                   ├── properties            安全认证插件包 - 配置文件
│   │   │   │   │                   ├── provider              安全认证插件包 - Security认证器
│   │   │   │   │                   ├── service               安全认证插件包 - 加载用户信息抽象Service
│   │   │   │   │                   ├── utils                 安全认证插件包 - 工具包
│   │   │   │   │                   └── vo                    安全认证插件包 - VO
│   │   │   │   │
│   ├── opsli-plugins-sms                               短信插件包
│   │   ├── src
│   │   │   ├── main
│   │   │   │   ├── java
│   │   │   │   │   └── org
│   │   │   │   │       └── opsli
│   │   │   │   │           └── plugins
│   │   │   │   │               └── sms
│   │   │   │   │                   ├── enums                 短信插件包 - 配置文件
│   │   │   │   │                   ├── exception             短信插件包 - 异常处理类
│   │   │   │   │                   ├── model                 短信插件包 - 模型
│   │   │   │   │                   ├── msg                   短信插件包 - 异常消息
│   │   │   │   │                   └── service               短信插件包 - 服务处理
│   │   │   │   │
│   └── opsli-plugins-waf                                 Waf软防火墙
│       ├── src
│       │   ├── main
│       │   │   ├── java
│       │   │   │   └── org
│       │   │   │       └── opsli
│       │   │   │           └── plugins
│       │   │   │               └── redis
│       │   │   │                   ├── conf                  Waf软防火墙 - 自动装配
│       │   │   │                   ├── filter                Waf软防火墙 - 拦截器
│       │   │   │                   ├── msg                   Waf软防火墙 - 信息
│       │   │   │                   ├── properties            Waf软防火墙 - 配置类
│       │   │   │                   ├── servlet               Waf软防火墙 - Servlet处理器
│       │   │   │                   └── util                  Waf软防火墙 - 工具包
│       │   │   │
└── opsli-starter                                        启动类
    └── src
        └── main
            ├── java
            │   └── org
            │       └── opsli                              启动类 - 启动器
            └── resources                                  启动类 - 配置
                └── config                                 启动类 - 其他配置
```

## 作者寄语

感谢Star，感恩相遇，愿世间美好与我们环环相扣，加油！屏幕前的我们，打破桎梏，坚守初心。其实人生改变命运的机会并没有太多，我们并不是不优秀，我们也并不是一无是处，我们也希望驻足山巅被众人仰望，也许我们缺少的只是一个机会，缺少的只是生命中的导师，我希望这个框架帮助到更多的人，希望有一天，我们面试的时候不再胆怯，希望有一天别人看到的不仅仅是你的努力，还有你的功成名就，出人头地。

## 鸣谢

- <a href="https://www.jetbrains.com/?from=opsli-boot" rel="nofollow">感谢 JetBrains 提供的免费开源 License:</a>

    <a href="https://www.jetbrains.com/?from=opsli-boot" rel="nofollow"><img src="https://camo.githubusercontent.com/a4b533abbf1bd277a3943956fa8bed240b02184ccc6b5e9f751ae2f5afd7cfa6/687474703a2f2f7374617469632e786b636f64696e672e636f6d2f737072696e672d626f6f742d64656d6f2f3036343331322e6a7067" width="100px" alt="jetbrains"  style="max-width:100%;"></a>

## 版权说明

`opsli-boot` 与 v3.0 React 前端采用 Apache License 2.0 协议

历史 `vue-admin-better` 目录延用原有对应开源协议，请相关开发者遵循对应前端框架的开源协议

代码可用于个人项目等接私活或企业项目脚手架使用，完全免费

二次开发如用于开源竞品请先联系群主沟通，未经审核视为侵权

请不要删除和修改源码头部的版权与作者声明及出处

## 贡献者列表

[![contributors](https://whnb.wang/contributors/hiparker/opsli-boot)](https://github.com/hiparker/opsli-boot)

## Stars 趋势

### Gitee
[![Stargazers over time](https://whnb.wang/stars/hiparker/opsli-boot)](https://github.com/hiparker/opsli-boot)

### Github
[![Stargazers over time](https://starchart.cc/hiparker/opsli-boot.svg)](https://github.com/hiparker/opsli-boot)


## 支持

> 谢谢您愿意支持开源

<div align="center">
<img width="200" src="https://gitee.com/hiparker/opsli-ui/raw/master/repository-images/vx.png"/>
<img width="200" src="https://gitee.com/hiparker/opsli-ui/raw/master/repository-images/zfb.png"/>
</div>


### v3.4.0 第二轮 · AI 数据分析助手

在已有智能统计的业务列表上启用 `@SmartTable(ai = true, ...)`。沿用上例的字段和指标，用户可以问「按开票日期比较本月和上月，各购方的实付合计减少了多少？」。未开放 AI 的页面继续使用手动统计

1. 先读取 `GET /ai/filter/capabilities`。提交问题时调用 `POST /ai/filter/analysis`，参数为 resource、text（最多 300 字）、version、remote 和 nonce（每次提问随机生成的 32 位小写十六进制字符串，重发同一次请求必须沿用）
2. 服务端核对实际部署的 findPage、菜单查询权限、AI 开关和可用指标。仅将问题与获准的字段、指标说明交给模型，当前列表条件、明细和聚合结果均不发送。平台调用记录按 ANALYSIS 记账，同租户同一用户的同一 nonce 由调用记录主键去重，失败不自动重试
3. 普通图表使用单指标、单分组，多指标或双维度使用透视表。模型返回的指标、分组、图形、周期和附加条件均须通过校验。不能传入 SQL。统计和下钻重新走原 findPage 的权限与数据范围
4. 指定两期比较时，附加 `statsWindow=issued:month:2026-12:previous:decrease`，五段分别为日期字段、粒度、自然周期、基期（previous 或 yearAgo）和按差额排序的方式（decrease、rise 或 change）。change 按差额绝对值降序。两期保留相同筛选和租户范围，按组计算本期减基期。本期缺席的分组也保留，记录数、去重数和无记录的合计按零处理，均值和最值不补零。点击本期查看明细

沿用 gen_ai_call、全局开关和平台每日额度，无需新增数据库脚本。先更新后端再更新前端

### v3.4.0 第三轮 · 业务列表 AI 助手

- 新增 `POST /ai/filter/ask`，沿用分析接口的 `resource`、`version`、`remote`、`text`、`nonce`，增加必填 `context`。其中 `plan` 只接受指标、分组、图表、可选粒度和对比周期，`keys` 只接受当前生效的筛选键，不接受值、历史消息和查询结果
- 每次核对实际部署的列表方法、查询权限及允许的字段和指标。模型只返回概览、分组序号、筛选、统计或澄清意图，不执行 SQL。统计、筛选与下钻均通过业务列表的 `findPage` 执行，继续校验当前租户、查询权限与数据范围
- 概览和快捷追问不调用模型。复杂提问的意图与计划合并为一次请求，沿用共享额度和租户、用户、请求编号去重，调用用途为 `ASSISTANT`。不自动重试，不将查询结果发回模型
- 保留旧版分析及筛选接口。先升级后端，再更新两套 React，无需新表、菜单或权限脚本

### v3.4.0 第四轮 · 业务别名、统计口径和数据洞察

在生成的单表或主表控制器上为已有指标增加可选的 `meanings`。例如，下例将「到账金额」映射到实付合计，并只计入到账状态的记录

```java
@SmartTable(value = {"buyer:LIKE:text:购方", "paid:RANGE:number:实付", "state:EQ:text:状态"},
    ai = true, metrics = {"paid:sum:实付合计"},
    meanings = @SmartTable.Meaning(metric = "sum.paid", aliases = {"到账金额", "实收款"},
        description = "仅统计已到账的实付金额，空值不计", field = "state", include = {"paid"}))
```

- `description` 解释计算方式。固定条件由 `field` 和 `include` 共同执行，只支持一个已声明的 EQ 字段（文本、整数或字典）及 1 到 32 个允许值。字典使用编码。服务端参数绑定后与列表条件、租户和数据权限取交集，当前期、基期和下钻均生效
- 别名和口径只随获准的指标提供给助手，不向模型传入固定条件的内部编码。开发者应避免在说明中填写任何敏感数据。生成器自动提供合计指标别名和求和说明，具体交易状态须由业务开发者显式声明
- `statistics.insights` 复用已有汇总结果。非时间分类按总记录数或无负值的合计给出首组或前三组占比，只展示在首页。时间趋势取本页最新周期与上一周期比较，两期对比沿用指定基期。变化幅度达到 30% 时提醒，按未舍入的差额判断，基期缺失或为零时不计算涨跌幅。这是一条固定阈值规则，无法据此推断因果
- 无需变更数据库。先升级后端再使用新生成的控制器和两套 React 客户端

### 在列表上声明跨表分析和主子表联合分析

在已有 `@SmartTable` 中添加 `relations`。下面的示例假定主表已将 `buyerName`、`customerCode` 声明为可查询的文本字段，目标服务实现标准 `CrudServiceInterface` 并按业务列表权限过滤数据

```java
relations = {
    @SmartTable.Relation(id = "lines", label = "明细金额合计",
        group = "buyerName", dimension = "购方名称",
        service = ILineService.class, target = "invoiceId", value = "amount",
        permission = "biz_invoice_select", description = "逐行合计可见明细金额"),
    @SmartTable.Relation(id = "industry", label = "各行业发票数",
        group = "customerCode", dimension = "客户行业", lookup = true,
        service = ICustomerService.class, target = "customerCode", value = "industry",
        permission = "crm_customer_select", description = "按唯一客户编码匹配后统计发票数")
}
```

- 主子表用主表 ID 与明细外键关联，按主表字段合计子表的数值列。行数和下钻按主表 ID 去重，金额直接按声明的列累加，不额外乘数量
- 跨表用主表编码与目标表唯一业务编码精确匹配，按目标属性统计主记录数。使用稳定唯一的编码，不依赖模糊名称匹配。重复匹配拒绝计算，未匹配或无权查看的记录不计入汇总
- 必须显式授权目标查询权限，字段和服务类由开发者固定。只绑定通过服务层执行全部可见性规则的列表。目标端若有控制器独有的数据限制，须先将限制下沉至服务层。可见的主表与目标表记录分别经数据权限处理
- 目前一次分析一条关联路径，支持主表筛选、表格、柱状图和返回原主表明细。最多 2000 条主表记录和 10000 条关联记录，超出时须缩小范围。暂不支持跨期对比或任意多跳关联
