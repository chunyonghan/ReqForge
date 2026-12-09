# ReqForge

把一段自然语言需求，整理成**结构化需求 JSON + SRS 文档 + PlantUML 用例图 + Mermaid 流程图**，并用确定性门禁和语义审查卡住质量。

一个 Spring Boot 单体应用：模型负责生成，规则负责验收，两者职责分开。

---

## 它解决什么问题

手工写需求文档的问题是：格式靠人记、图靠人画、写完没人检查一致性。把大模型接进来以后，新的问题是——模型会编、会漏字段、会画出语法错误的图，而且**你没法判断哪一次生成是可信的**。

ReqForge 的做法是把生成拆成有边界的两段：

```
原始需求文本
   │
   ├─ Extractor   抽取为结构化 JSON（受 JSON Schema 约束）
   │
   ├─ Gate        确定性门禁：Schema 校验 + 引用检查 + PlantUML 语法检查（独立 JVM 子进程）
   │                 └─ 不通过 → 带错误信息回炉修复（有次数上限）
   │
   ├─ Writer      生成 SRS / 用例图 / 流程图
   │
   ├─ Reviewer    语义审查（Reviewer Lite），产出问题清单
   │                 └─ 未通过 → 回流修复，连续两轮问题集合不变则提前终止
   │
   └─ Workflow    Java 状态机驱动，记录每个节点结果与检查点
```

**模型不负责“说自己对了”**：能不能入库由 Schema 和 PlantUML 编译器决定，语义是否成立由 Reviewer 提意见、由人最终验收。

---

## 技术栈

| 层 | 选型 |
| --- | --- |
| 语言 / 运行时 | Java 17 |
| 框架 | Spring Boot 3.5.16（Web、Validation、Data JPA、Actuator） |
| 数据库 | PostgreSQL，Flyway 管理表结构（`ddl-auto=validate`，禁止 Hibernate 自动改表） |
| 模型接入 | 自有 OpenAI 兼容 HTTP 客户端，默认 `api.deepseek.com` / `deepseek-chat`，可换任意兼容网关 |
| 结构校验 | networknt json-schema-validator 2.0.8，契约唯一来源 `data/contract/requirement-schema.json` |
| 图校验 | PlantUML 1.2026.9，Maven 锁定版本并打包，运行时起独立子进程 |
| 可观测性 | Micrometer + Prometheus，只暴露 `health`、`prometheus` 两个端点 |
| 测试 | JUnit 5 + Spring Boot Test，66 项测试（假模型 + 固定夹具，不调用付费接口） |

---

## 目录结构

```
src/main/java/com/reqforge
├── ai/            模型客户端、Prompt、extract / write / review 节点，可选评测基线
├── service/gate/  Schema、引用、PlantUML 语法三类门禁
├── workflow/      Java 状态机、检查点与进度记录
├── domain/        JPA 实体与 Repository
├── common/        统一响应、异常处理、TraceId、指标
└── controller/    健康检查等 HTTP 入口

src/main/resources
├── application.yml         数据源、模型、门禁参数（全部可用环境变量覆盖）
├── db/migration/           Flyway 版本脚本
├── prompts/                各节点的 Prompt 模板（*.st）
└── static/index.html       需求输入与产物展示页面

data/
├── contract/          需求 Schema、SRS 模板、门禁规则
└── evaluation/        30 条冻结评测样本、匹配准则、回归脚本
```

---

## 快速开始

### 1. 前置

- JDK 17、Maven 3.9+
- PostgreSQL（默认 `127.0.0.1:5432/reqforge`）

```sql
CREATE DATABASE reqforge;
```

### 2. 配置环境变量

密钥只从环境变量读取，**不要写进配置文件**。

```powershell
# 数据库（与默认值不同时才需要设置）
$env:REQFORGE_DB_URL      = 'jdbc:postgresql://127.0.0.1:5432/reqforge'
$env:REQFORGE_DB_USERNAME = 'reqforge'
$env:REQFORGE_DB_PASSWORD = '你的数据库密码'

# 模型（只做编译或单元测试时可以不配）
$env:REQFORGE_AI_API_KEY  = '你的密钥'
$env:REQFORGE_AI_BASE_URL = 'https://api.deepseek.com'
$env:REQFORGE_AI_MODEL    = 'deepseek-chat'
```

在 IDEA 里则填到 Run Configuration 的 Environment variables 中。

### 3. 启动

```bash
mvn spring-boot:run
```

或直接运行 `com.reqforge.ReqForgeApplication`。启动时 Flyway 执行迁移，Hibernate 只校验表结构，不会改动表。

| 入口 | 用途 |
| --- | --- |
| `http://localhost:8080/` | 需求输入与产物展示页面 |
| `GET /api/v1/health/ok` | 存活探针（不查库、不调模型） |
| `GET /actuator/health` | 应用与数据库健康状态 |
| `GET /actuator/prometheus` | Micrometer 指标 |

### 4. 跑一次完整流程

```bash
curl -X POST http://localhost:8080/api/v1/workflow/run \
  -H "Content-Type: application/json" \
  -d '{"rawRequirement":"管理员可以提交需求。无法保存时显示错误提示。"}'
```

返回 `SUCCESS` / `FAILED` / `DEGRADED` 及逐节点结果。**文档和图生成出来不等于语义已验收**，浏览器里的图渲染结果与后端门禁结果是两套独立检查。

### 5. 测试

```bash
mvn test                                  # 全量
mvn "-Dtest=!ReqForgeApplicationTests" test   # 跳过需要真实数据库的启动测试
mvn package -DskipTests                   # 打包可执行 JAR
```

测试使用假模型与固定夹具，不产生模型费用；`ReqForgeApplicationTests` 需要 PostgreSQL 在线。

---

## 主要配置项

全部通过环境变量覆盖，冒号后为默认值。

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `REQFORGE_DB_URL` | `jdbc:postgresql://127.0.0.1:5432/reqforge` | 数据源地址 |
| `REQFORGE_DB_USERNAME` | `reqforge` | 数据库用户 |
| `REQFORGE_DB_PASSWORD` | 无（必须提供） | 数据库密码 |
| `REQFORGE_AI_API_KEY` | 空 | 模型密钥；`prod` profile 下缺失即启动失败 |
| `REQFORGE_AI_BASE_URL` | `https://api.deepseek.com` | OpenAI 兼容网关 |
| `REQFORGE_AI_MODEL` | `deepseek-chat` | 模型标识 |
| `REQFORGE_AI_READ_TIMEOUT_MS` | `120000` | 单次生成等待上限 |
| `REQFORGE_AI_MAX_OUTPUT_TOKENS` | `4096` | 输出上限，控制成本 |
| `REQFORGE_WORKFLOW_MAX_REVIEW_ROUNDS` | `2` | Reviewer 回流轮数上限 |
| `REQFORGE_PLANTUML_TIMEOUT_MS` | `5000` | 图语法检查子进程超时 |
| `SERVER_PORT` | `8080` | 服务端口 |

---

## 接口一览

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET` | `/api/v1/health/ok` | 存活探针 |
| `POST` | `/api/v1/workflow/run` | 跑完整需求生成流程 |
| `GET` | `/api/v1/workflow/{runId}/checkpoint` | 查询某次运行的检查点 |
| `POST` | `/api/v1/agent/extract` | 单独调用需求抽取节点 |
| `POST` | `/api/v1/agent/write` | 单独调用文档撰写节点 |
| `POST` | `/api/v1/evaluation/{a,b,validate,d-group}` | 对照回归接口，需启用 `evaluation` profile |

对照回归默认不注册，需显式启用：

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=dev,evaluation
```

---

## 设计取舍

- **门禁不用模型判**：Schema 与图语法交给机器，语义交给 Reviewer 和人工。模型自评“我写对了”不作为验收依据。
- **修复有上限**：Reviewer 回流最多两轮，连续两轮问题集合不变即终止，避免调用次数失控。
- **表结构只有一个来源**：Flyway。`ddl-auto=validate` 让实体与迁移不一致时启动失败，而不是悄悄改表。
- **密钥不进代码**：配置文件里只留 `${ENV_VAR}` 占位，仓库中没有任何真实凭据。

---

## 文档

| 文档 | 内容 |
| --- | --- |
| [`data/README.md`](data/README.md) | 环境、启动、验证的完整说明 |
| [`data/项目进度与学习路线.md`](data/项目进度与学习路线.md) | 当前进度、代码阅读顺序、后续规划 |
| [`data/contract/requirement-schema.json`](data/contract/requirement-schema.json) | 需求结构契约 |
| [`data/contract/quality-gate-rules.md`](data/contract/quality-gate-rules.md) | 门禁规则与错误格式 |
| [`data/evaluation/README.md`](data/evaluation/README.md) | 评测样本与回归方式 |
| [`allData/ReqForge项目全局指导书.md`](allData/ReqForge项目全局指导书.md) | 项目目标、协作约定、实现边界 |

---

## 状态

课程大作业已提交，项目转入长期建设：主链路可运行、测试可通过，功能开发阶段性暂停，正在按计划补设计与文档。未实现或未验证的能力不会写成已完成。
