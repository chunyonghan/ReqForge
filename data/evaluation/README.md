# 需求生成回归工具

保留 30 条人工核验样本和一套 A/B/C/D 运行脚本，用于后续检查改动是否影响质量与成本。历史课程报告、结果、绘图和模型评分脚本已清理。本轮没有重新执行付费评测。

## 保留文件

| 文件 | 用途 |
| --- | --- |
| `cases.7a.frozen.json` | 30 条已冻结的原文和人工标注，保留原名与内容 |
| `eval-case.schema.json`、`cases.example.json` | 样本结构约定及示例；示例不能代替冻结集运行批量脚本 |
| `matching-rules.md` | [人工语义匹配准则](matching-rules.md) |
| `run-7a-eval.ps1` | 唯一批量入口，保留原名；输出原始响应、统一门禁及汇总 |

## 开启评测接口

启动 PostgreSQL，并配置好模型环境变量。使用 IDEA 激活 dev,evaluation，或执行：

```powershell
mvn spring-boot:run "-Dspring-boot.run.profiles=dev,evaluation"
```

| 组别 | 入口 | 行为 |
| --- | --- | --- |
| A | `/api/v1/evaluation/a` | 多节点直接生成，无门禁、无修复 |
| B | `/api/v1/evaluation/b` | 多节点生成后检查，只报告、不修复 |
| C | `/api/v1/workflow/run` | 日常完整工作流，含门禁、Reviewer 和有界修复 |
| D | `/api/v1/evaluation/d-group` | 单次生成四类产物，无修复 |

四组生成后统一调用 `/api/v1/evaluation/validate` 检查，结果不回传给模型。只运行 C 组时也需要 evaluation profile，供统一检查接口使用。

## 运行方式

在项目根目录的 PowerShell 执行；这些命令会实际调用模型：

```powershell
# 先跑 C 组一个样本，验证环境和客户端编码
.\data\evaluation\run-7a-eval.ps1 -Groups C -MaxCases 1

# 需要全量比较时才运行四组共 120 个“组别/样本”组合
.\data\evaluation\run-7a-eval.ps1

# 续跑时显式指定同一目录
.\data\evaluation\run-7a-eval.ps1 -OutputDir .\data\evaluation\runs\已有目录 -SkipExisting
```

`MaxCases` 限制本次实际处理的组别/样本组合总数，不是每组各跑这么多。默认输出到 `runs/<时间戳>/`，该目录已加入忽略规则。

输出包含 `metrics.csv`、`summary.csv`、`responses/`、`validations/` 和人工复核模板。结构门禁通过与业务语义正确分别判断；人工填写参照匹配准则，当前不自动算语义分数。

## 使用边界与经验

- 运行脚本时让应用只服务这一轮评测。Token 通过全局 Prometheus 指标差值估算，并发业务请求会污染计数。
- 每轮使用新结果目录，不把改动前后的 Prompt、参数或代码混在同一目录里；记录当轮模型和代码版本。
- 续跑只跳过已有响应与校验文件的样本，失败样本也可能有这两个文件；重测失败项应使用新目录。结果目录不是严密的可恢复任务队列。
- 保留显式 UTF-8 请求字节与响应解码，避免 Windows PowerShell 5.1 把中文读成乱码。
- 不用样本输出反改冻结答案，不让模型自行确认语义匹配；未来统计方案先版本化再运行。