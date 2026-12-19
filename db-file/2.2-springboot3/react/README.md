# React 生成模板

先部署包含 `ReactTemplate` 和 `CodeBuilder` 变更的生成器。脚本面向 MySQL 8.4，依赖 OPSLI 的 `gen_template`、`gen_template_detail`、`gen_logs` 和原始 Form 模板 `1398253704724828162` 的 8 个后端文件

| 模板 | ID | 输出 |
|---|---|---|
| ReactArcoDesign | `2050101000000000100` | Arco React 页面和资源定义 |
| ReactAntDesign | `2050101000000000200` | Ant Design 页面和资源定义 |

## 初始化或增量安装

全新空库先按项目原流程初始化 `../opsli-boot.sql`。已有库只执行增量脚本，切勿在已有库重放全量 SQL。先备份并在隔离库核对目标、模板和字段编码

```sh
mysql --default-character-set=utf8mb4 -u USER -p DATABASE < install.sql
```

每个新模板会复制安装时原始 Form 的 8 个服务端文件，再添加 `resource.ts` 和 `index.tsx`。原 Vue 文件和自定义记录保持不变。预留明细 ID 为父 ID 加 1 至 10。出现同 ID、同名、明细冲突或源模板文件数不符时跳过相应模板，脚本最后输出本次新增的 ID。不要用 `--force` 忽略错误

```sql
SELECT t.id,t.temp_name,COUNT(d.id) AS files
FROM gen_template t LEFT JOIN gen_template_detail d ON d.parent_id=t.id
WHERE t.id IN (1398253704724828162,2050101000000000100,2050101000000000200)
GROUP BY t.id,t.temp_name;
```

生成器仍通过 `templateId` 选择模板。`#(reactResource)` 是 JSON 序列化的字段和权限配置，`#(reactModel)` 输出 TypeScript 接口。配置查询、表单、列表、字典、日期和必填后生成。页面复用 `@opsli/business` 的 `Crud`，需放入 opsli-ui 对应应用的 `src/views/modules` 中

## 回退

```sh
mysql --default-character-set=utf8mb4 -u USER -p DATABASE < rollback.sql
```

回退仅处理保留 ID、名称、标记、版本、时间和明细范围全部匹配且没有被生成日志引用的模板。已修改、已引用或明细不完整的记录会保留，需人工核对。脚本只识别应用记录的版本及更新时间，直接手改 SQL 且不更新版本和时间的内容无法据此识别。执行前请检查明细和备份。回退不会删除已生成的代码或菜单。生成器有 Redis 模板缓存，运行中切换脚本后应按部署环境的缓存管理流程刷新对应模板，避免清空共享 Redis

## 验证生成的汽车模块

在一次性 MySQL 和 Redis 环境完成模板安装，按前端 `docs/modern.md` 配置 `test_car` 并下载两份 `gentest/carinfo` 样例。只使用本地可信的启动 JAR 和生成包。以下命令在后端仓库根目录执行，需要 Python 3 和 JDK 25

```sh
./mvnw -pl opsli-starter -am package
python3 db-file/2.2-springboot3/react/verify_generated.py \
  opsli-starter/target/opsli-starter-1.6.2.jar \
  "$OPSLI_GENERATED_OUTPUT/arco.zip" "$OPSLI_GENERATED_OUTPUT/antd.zip" \
  --output "$OPSLI_GENERATED_OUTPUT/car-test.jar"
```

脚本移除临时类路径中的内置汽车类及 Mapper XML，检查每个 ZIP 的 8 个后端文件，分别编译 7 个 Java 源文件。省略 `--output` 时只检查编译。指定输出时，用最后一个 ZIP 的编译结果和 XML 生成仅供隔离联调的 JAR，不覆盖原文件

使用与测试服务相同的隔离配置启动 `car-test.jar`，将两个 ZIP 的页面分别放入对应 React 应用，在前端仓库使用已授权的租户测试账号运行 `pnpm exec playwright test -g '生成的汽车页面'`。验证日期、增删改查和 Excel 导出后移除临时页面、JAR 和一次性服务

## 验证 AI 生成的客户管理模块

在独立的 MySQL 和 Redis 上测试。按前端「模块接入」说明将客户草稿保存为 `biz_customer`，包路径 `org.opsli.modulars`，模块 `crm`，子模块 `customer`。用 Arco 和 Ant Design 模板各下载一次完整 ZIP，两个包均应包含 7 个 Java 文件、1 个 Mapper XML 和 2 个页面文件。核对差异后确认建表。仅使用自己审查过的模板和可信源码

```sh
./mvnw -pl opsli-starter -am package
python3 db-file/2.2-springboot3/react/verify_generated.py \
  opsli-starter/target/opsli-starter-1.6.2.jar \
  "$OPSLI_GENERATED_OUTPUT/arco.zip" "$OPSLI_GENERATED_OUTPUT/antd.zip" \
  --sample customer --output "$OPSLI_GENERATED_OUTPUT/customer-test.jar"
```

脚本分别编译两套 Java 源码，核对页面文件是否齐全。指定 `--output` 后，用最后一个 ZIP 的 Java 结果和 XML 写入新的隔离测试 JAR。此操作不会部署，也不会替你合并手写代码。省略 `--sample` 时仍按原有汽车样例验证

启动测试 JAR，将两个页面文件放入各自应用的 `src/views/modules/crm/customer/`，分别执行类型检查与生产构建。选择路径为 `/crm` 的业务目录预览并确认生成菜单，给隔离账号授权后重新登录。按前端验收说明验证 `/crm/customer`。客户示例不需要额外的预置客户表或角色授权脚本

## 验证发票主子表和增量包

仅在隔离库中运行。使用已审查的 React 内置模板，保存以下表定义并分别预览、确认同步。选择包路径 `org.opsli.modulars`、模块 `biz`、子模块 `invoice`，主表标题「发票」。用两个模板分别下载完整包，每份应有 17 个文件

| 表 | 业务字段 | 关联 |
| --- | --- | --- |
| `biz_invoice` | 发票号码 `invoice_no` varchar，开票日期 `issued` date | 主键 `id` |
| `biz_line` | 数量 `quantity` int，金额 `amount` decimal | `invoice_id` 指向主表 `id` |

将业务字段设为表单、列表可见。运行前一节的编译命令，把 `--sample customer` 替换为 `--sample invoice` 并指定独立输出文件。将前端文件分别放在两套应用的 `src/views/modules/biz/invoice/`。在隔离库业务目录 `/biz` 下配置 `invoice` 菜单，组件路径为 `views/modules/biz/invoice/index`。测试写入账号需有 `biz_invoice_select`、`biz_invoice_insert`、`biz_invoice_update`、`biz_invoice_delete`，只读账号仅授予查询。重新登录后运行前端发票用例

在子表末尾追加可空的 varchar 字段 `line_note`（行备注，表单和列表可见），核对同步预览只有追加该列，再确认同步。重新打开主表的「生成代码」，保持各模板的原参数，分别点「仅选增量」并下载。仅变更 `BizLine.java`、`BizLineModel.java` 和 `resource.ts`。再次预览应无增量。下面的命令对照两版 ZIP 校验相对路径和新增字段，编译原版和合并版，在临时目录完成合并，不改源码

```sh
python3 db-file/2.2-springboot3/react/verify_generated.py \
  opsli-starter/target/opsli-starter-1.6.2.jar \
  "$OPSLI_GENERATED_OUTPUT/arco.zip" "$OPSLI_GENERATED_OUTPUT/antd.zip" \
  --sample invoice --invoice-deltas "$OPSLI_GENERATED_OUTPUT/arco-delta.zip" "$OPSLI_GENERATED_OUTPUT/antd-delta.zip" \
  --output "$OPSLI_GENERATED_OUTPUT/invoice-merged.jar"
```

启动合并后的 JAR，分别合入对应增量包里的前端资源文件，再用 `OPSLI_INVOICE_DELTA=yes` 运行前端用例，核对原有行仍可见且行备注可以保存和修改
