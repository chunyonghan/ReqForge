# ReqForge：启动与验证

项目方向、已确认约定和后续路线见 [全局指导书](../allData/ReqForge项目全局指导书.md)。课程作业已提交，当前保留可运行主链路与回归资产。

现阶段做了哪些、先读哪些代码和接下来怎么推进，统一查看 [项目进度与学习路线](项目进度与学习路线.md)。

## 环境

- JDK 17、Maven 3.9.x。
- 可访问的 PostgreSQL；本机默认地址为 `127.0.0.1:5432/reqforge`。
- 需要模型生成时配置 API Key、兼容网关及模型名。只做编译或单元测试不需要 Key。
- Redis、pgvector 暂未接入业务主链路，当前不要求 Redis 在线。

实际依赖见 [pom.xml](../pom.xml)，数据库和模型参数见 [application.yml](../src/main/resources/application.yml)。

在 IDEA 的运行配置中设置环境变量；也可以在启动 Maven 的同一个 PowerShell 会话内设置：

```powershell
$env:REQFORGE_AI_API_KEY = '你的密钥'
$env:REQFORGE_AI_BASE_URL = '你的兼容模型网关'
$env:REQFORGE_AI_MODEL = '该网关支持的模型标识'
```

如数据库不同于默认本地配置，再设置 `REQFORGE_DB_URL`、`REQFORGE_DB_USERNAME`、`REQFORGE_DB_PASSWORD`。密钥不要写入配置文件或发送到运行日志。

## 启动

以下命令假设 Maven 已加入 PATH；也可用 IDEA 的 Maven 面板执行同名目标。

```powershell
mvn spring-boot:run
```

也可以在 IDEA 启动 `com.reqforge.ReqForgeApplication`。默认 profile 为 dev；Flyway 执行迁移后，Hibernate 仅校验表结构。不要为了启动成功改为 ddl-auto=update 或修改已经执行过的迁移。

| 入口 | 用途 |
| --- | --- |
| `http://localhost:8080/` | 需求输入及文档、图展示 |
| `GET /api/v1/health/ok` | Web/TraceId 探针，不调用模型或数据库 |
| `GET /actuator/health` | 应用与数据库健康状态 |
| `GET /actuator/prometheus` | Micrometer 指标 |
| `POST /api/v1/workflow/run` | 完整需求生成流程 |

工作流请求体：

```json
{
  "rawRequirement": "管理员可以提交需求。无法保存时显示错误提示。"
}
```

生成调用会使用已配置的模型。接口返回 SUCCESS/FAILED/DEGRADED 及节点结果；文档和图存在不代表语义已被人工确认。前端图渲染依赖网络，后端门禁结果与浏览器渲染结果是不同检查。

## 测试与构建

```powershell
mvn test
mvn package -DskipTests
```

- 节点、门禁、状态机、评测配置隔离等测试使用固定夹具、假模型或内存指标，不调用付费模型。
- `ReqForgeApplicationTests` 是真实应用启动检查，要求 PostgreSQL 可用，会校验 Flyway/JPA 配置。
- 如果只做不依赖数据库的代码检查，可执行 `mvn "-Dtest=!ReqForgeApplicationTests" test`；这不等于完整测试通过。
- PlantUML JAR 由 Maven 固定版本准备并打包，测试包含真实子进程检查。
- 报告位于 `target/surefire-reports/`；打包产物位于 `target/`。

## 按需运行对照回归

日常启动不注册 `/api/v1/evaluation/**`。需要回归时显式启用 dev,evaluation，方式见 [评测说明](evaluation/README.md)。此配置只控制组件加载，不代替身份认证或生产部署权限控制。

## 2026-12-02 整理验证

已补充测试，验证审核意见与旧产物确实进入修复 Prompt、审核建议不会污染原文引用、修复后重新过门禁、混合意见分别路由、重复意见提前终止、节点与工作流预算有效，以及评测组件默认关闭/按需装配。

验证结果：执行 `mvn -B package`，66 项测试全部通过（0 失败、0 错误、0 跳过），并生成可执行 JAR。首次运行的启动测试因本机 PostgreSQL 未启动失败，恢复现有 Docker 环境后完整重跑通过。测试未调用付费模型。

三份运行契约和 30 条冻结测试集均保留原内容；PowerShell 回归脚本通过语法检查，付费全量回归未在本轮执行。核心修复由假模型验证了上下文传递和轮次控制，真实模型的语义效果需在后续业务验收时评估。
