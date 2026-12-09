<#
ReqForge A/B/C/D 回归脚本，沿用原 7A 文件名与冻结测试集。

脚本只接受已冻结的 cases.7a.frozen.json。每条样本依次调用 A、B、C、D 生成接口，
然后把四组已经生成的产物统一送到 /api/v1/evaluation/validate 做只读门禁检查。
检查结果不会反馈给生成节点，A、D 组也不会因此增加修复调用。

语义 MATCH/PARTIAL/MISS 不由脚本或模型自行判定；脚本只生成人工复核模板。
课程映射：第 22 章评测指标、第 23 章治理与风险、第 30 章 SPEC 与验收。
笔记外知识：黑盒基准测试、解析失败显式计数、生成链路与离线阅卷隔离。
#>
[CmdletBinding()]
param(
    [string]$BaseUrl = 'http://localhost:8080',
    [string]$InputFile = '',
    [string]$OutputDir = '',
    [string[]]$Groups = @('A', 'B', 'C', 'D'),
    # 0 表示处理全部组合；正数限制本次实际执行的“组别/样本”总数，不是每组的样本数。
    [int]$MaxCases = 0,
    # 已有 responses/<组>/<caseId>.json 的样本直接跳过，用于中断后续跑。
    [switch]$SkipExisting
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
# Invoke-WebRequest 默认会向进度流写“正在读取 Web 响应”，在批量循环里刷屏且拖慢速度。
$ProgressPreference = 'SilentlyContinue'
$scriptRoot = if ([string]::IsNullOrWhiteSpace($PSScriptRoot)) {
    (Get-Location).Path
} else {
    $PSScriptRoot
}
if ([string]::IsNullOrWhiteSpace($InputFile)) {
    $InputFile = Join-Path $scriptRoot 'cases.7a.frozen.json'
}
if ([string]::IsNullOrWhiteSpace($OutputDir)) {
    $OutputDir = Join-Path $scriptRoot ('runs/' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
}

function Get-Value {
    param($Object, [string]$Name, $DefaultValue = $null)
    if ($null -eq $Object) {
        return $DefaultValue
    }
    $property = $Object.PSObject.Properties[$Name]
    if ($null -eq $property) {
        return $DefaultValue
    }
    return $property.Value
}

function Get-MetricSum {
    param([string]$PrometheusText, [string]$MetricName)
    $sum = 0.0
    $escaped = [regex]::Escape($MetricName)
    foreach ($line in ($PrometheusText -split "`r?`n")) {
        if ($line -match ("^" + $escaped + '(?:\{[^}]*\})?\s+([0-9.eE+-]+)$')) {
            $sum += [double]$Matches[1]
        }
    }
    return $sum
}

function Get-MetricSumByLabel {
    param([string]$PrometheusText, [string]$MetricName, [string]$LabelFragment)
    $sum = 0.0
    $escaped = [regex]::Escape($MetricName)
    foreach ($line in ($PrometheusText -split "`r?`n")) {
        if (($line -match ("^" + $escaped + '\{([^}]*)\}\s+([0-9.eE+-]+)$')) -and $Matches[1].Contains($LabelFragment)) {
            $sum += [double]$Matches[2]
        }
    }
    return $sum
}

function Get-MetricSnapshot {
    $text = (Invoke-WebRequest -Uri ($BaseUrl.TrimEnd('/') + '/actuator/prometheus') -UseBasicParsing).Content
    return [pscustomobject]@{
        NodeCalls = Get-MetricSum $text 'reqforge_agent_node_calls_total'
        PromptTokens = Get-MetricSumByLabel $text 'reqforge_agent_tokens_total' 'type="prompt"'
        GenerationTokens = Get-MetricSumByLabel $text 'reqforge_agent_tokens_total' 'type="generation"'
        ToolCalls = Get-MetricSum $text 'reqforge_agent_tool_calls_total'
    }
}

function Invoke-JsonPost {
    param([string]$Uri, [string]$Body)

    # 学习映射：第 24 章参数校验、第 26 章统一错误。
    # 笔记外知识：Windows PowerShell 5.1 的 Invoke-RestMethod 在响应头只有
    # application/json、没有 charset 时，会按 ISO-8859-1 解码，中文因此变成
    # “ä¿å”这类西欧字母。这里改为发送 UTF-8 字节、再按 UTF-8 手工还原响应体，
    # 绕开默认代码页猜测；SendAsync 方案依赖 System.Net.Http 程序集，在部分
    # 环境里 New-Object 会直接报“找不到类型”，因此不使用。
    $bodyBytes = [System.Text.Encoding]::UTF8.GetBytes($Body)
    try {
        $webResponse = Invoke-WebRequest -Method Post -Uri $Uri `
            -ContentType 'application/json; charset=utf-8' `
            -Body $bodyBytes -UseBasicParsing -TimeoutSec 600
        $status = [int]$webResponse.StatusCode
        $text = [System.Text.Encoding]::UTF8.GetString($webResponse.RawContentStream.ToArray())
        return [pscustomobject]@{
            HttpStatus = $status
            Response = $text | ConvertFrom-Json
            RawText = $text
            ErrorMessage = ''
        }
    } catch {
        # 4xx/5xx 的业务错误同样带 JSON 响应体，必须读出来才能看到错误码。
        $webEx = $_.Exception
        $status = 0
        $text = ''
        if ($null -ne $webEx.Response) {
            $status = [int]$webEx.Response.StatusCode
            $stream = $webEx.Response.GetResponseStream()
            $memory = New-Object System.IO.MemoryStream
            $stream.CopyTo($memory)
            $text = [System.Text.Encoding]::UTF8.GetString($memory.ToArray())
        }
        return [pscustomobject]@{
            HttpStatus = $status
            Response = $null
            RawText = $text
            ErrorMessage = if ([string]::IsNullOrWhiteSpace($text)) { $webEx.Message } else { $text }
        }
    }
}

function Assert-ChinesePreserved {
    <#
    落盘自检：原文含汉字而响应里一个汉字都没有，说明客户端解码又退回了错误代码页。
    宁可立刻失败，也不要跑完一小时才发现整批数据作废。
    #>
    param([string]$FilePath, [string]$Group, [string]$CaseId, [string]$RawRequirement)
    if (-not (Test-Path -LiteralPath $FilePath)) { return }
    if ($RawRequirement -notmatch '[\u4e00-\u9fff]') { return }
    $content = Get-Content -Raw -Encoding UTF8 -LiteralPath $FilePath
    # 失败样本的四个产物可能全为 null（例如 PARSE_FAILED），此时没有中文是正常的，
    # 不能据此判定解码出错。只有当响应里确实带了文本产物时才要求出现汉字。
    $hasTextArtifact = ($content -match '"requirementJson":\s*\{') -or
                       ($content -match '"srsText":\s*"[^"]') -or
                       ($content -match '"usecaseCode":\s*"[^"]')
    if (-not $hasTextArtifact) { return }
    if ($content -notmatch '[\u4e00-\u9fff]') {
        throw ("中文解码失败：{0}/{1} 的响应中没有任何汉字，客户端解码仍然错误。" +
               "请检查 Invoke-JsonPost，不要继续运行。文件：{2}" -f $Group, $CaseId, $FilePath)
    }
}

function Get-GenerationArtifact {
    param([string]$Group, $Response)
    $data = Get-Value $Response 'data'
    $artifact = [ordered]@{
        data = $data
        requirementJson = $null
        srsText = $null
        usecaseCode = $null
        flowchartCode = $null
        status = 'HTTP_FAILED'
        parseFailed = $false
        parsedSuccessfully = $false
        repairRounds = 0
        reviewerIssueCount = 0
        reviewerToolCalls = 0
        modelCallCount = 0
        elapsedMs = 0
        failureMessage = ''
    }
    if ($null -eq $data) {
        return [pscustomobject]$artifact
    }

    $artifact.status = [string](Get-Value $data 'status' 'UNKNOWN')
    $artifact.parseFailed = [bool](Get-Value $data 'parseFailed' $false)
    $parsedFlag = Get-Value $data 'parsedSuccessfully' $null
    if ($null -eq $parsedFlag) { $parsedFlag = Get-Value $data 'isParsedSuccessfully' $false }
    $artifact.parsedSuccessfully = [bool]$parsedFlag
    $artifact.repairRounds = [int](Get-Value $data 'repairRounds' 0)
    $artifact.elapsedMs = [long](Get-Value $data 'elapsedMs' 0)
    $artifact.failureMessage = [string](Get-Value $data 'failureMessage' '')

    if ($Group -eq 'A' -or $Group -eq 'B') {
        $artifact.requirementJson = Get-Value $data 'requirementJson'
        $artifact.srsText = Get-Value $data 'srsText'
        $artifact.usecaseCode = Get-Value $data 'usecaseCode'
        $artifact.flowchartCode = Get-Value $data 'flowchartCode'
        $artifact.modelCallCount = [int](Get-Value $data 'modelCallCount' 0)
    } elseif ($Group -eq 'C') {
        $extractor = Get-Value $data 'extractor'
        $writer = Get-Value $data 'writer'
        $reviewer = Get-Value $data 'reviewer'
        $artifact.requirementJson = Get-Value $extractor 'requirementJson'
        $artifact.srsText = Get-Value $writer 'srsText'
        $artifact.usecaseCode = Get-Value $writer 'usecaseCode'
        $artifact.flowchartCode = Get-Value $writer 'flowchartCode'
        $artifact.repairRounds = [int](Get-Value $data 'repairRounds' 0)
        $artifact.reviewerIssueCount = @((Get-Value $reviewer 'issues' @())).Count
        $artifact.reviewerToolCalls = [int](Get-Value $reviewer 'toolCallCount' 0)
        $artifact.parsedSuccessfully = ($null -ne $artifact.requirementJson -and
            $null -ne $artifact.srsText -and $null -ne $artifact.usecaseCode -and
            $null -ne $artifact.flowchartCode)
        $artifact.modelCallCount = -1
    } elseif ($Group -eq 'D') {
        $artifact.requirementJson = Get-Value $data 'requirementJson'
        $artifact.srsText = Get-Value $data 'srsText'
        $artifact.usecaseCode = Get-Value $data 'usecaseCode'
        $artifact.flowchartCode = Get-Value $data 'flowchartCode'
        $artifact.modelCallCount = if ($null -ne $data) { 1 } else { 0 }
    } else {
        throw "Unsupported evaluation group: $Group"
    }
    return [pscustomobject]$artifact
}

function Get-GenerationUri {
    param([string]$Group)
    switch ($Group) {
        'A' { return $BaseUrl.TrimEnd('/') + '/api/v1/evaluation/a' }
        'B' { return $BaseUrl.TrimEnd('/') + '/api/v1/evaluation/b' }
        'C' { return $BaseUrl.TrimEnd('/') + '/api/v1/workflow/run' }
        'D' { return $BaseUrl.TrimEnd('/') + '/api/v1/evaluation/d-group' }
        default { throw "Unsupported evaluation group: $Group" }
    }
}

function New-GenerationPayload {
    param([string]$Group, [string]$CaseId, [string]$RawRequirement)
    if ($Group -eq 'C') {
        return [ordered]@{
            runId = "eval-$CaseId-$([DateTime]::UtcNow.ToString('yyyyMMddHHmmssfff'))"
            rawRequirement = $RawRequirement
        } | ConvertTo-Json -Depth 10
    }
    return [ordered]@{ rawRequirement = $RawRequirement } | ConvertTo-Json -Depth 10
}

if (-not (Test-Path -LiteralPath $InputFile)) {
    throw "Input file does not exist: $InputFile"
}
$loadedCases = Get-Content -Raw -Encoding UTF8 -LiteralPath $InputFile | ConvertFrom-Json
$cases = @($loadedCases)
if ($cases.Count -ne 30) {
    throw "7A requires exactly 30 cases, actual count: $($cases.Count)"
}
if (@($cases | Where-Object { [string]$_.annotationStatus -ne 'FROZEN' }).Count -gt 0) {
    throw 'Input file contains non-FROZEN cases; refusing to run the frozen regression suite.'
}
$validGroups = @('A', 'B', 'C', 'D')
foreach ($group in $Groups) {
    if ($validGroups -notcontains $group) { throw "Unsupported group: $group" }
}

# 学习映射：第 8 章配置隔离与故障前置检查。
# 笔记外知识：先用不含产物的请求确认只读评测接口在线，不会调用模型；
# 没开启 evaluation profile 时尽早提示，避免先付费生成后才发现无法统一校验。
$preflightBody = @{ rawRequirement = 'evaluation preflight' } | ConvertTo-Json
$preflight = Invoke-JsonPost ($BaseUrl.TrimEnd('/') + '/api/v1/evaluation/validate') $preflightBody
if ($preflight.HttpStatus -ne 200 -or (Get-Value $preflight.Response 'code') -ne '00000') {
    throw 'Evaluation endpoint unavailable. Start ReqForge with profiles dev,evaluation before running this script.'
}

$responseRoot = Join-Path $OutputDir 'responses'
$validationRoot = Join-Path $OutputDir 'validations'
New-Item -ItemType Directory -Force -Path $OutputDir, $responseRoot, $validationRoot | Out-Null
foreach ($group in $Groups) {
    New-Item -ItemType Directory -Force -Path (Join-Path $responseRoot $group), (Join-Path $validationRoot $group) | Out-Null
}

$rows = New-Object 'System.Collections.Generic.List[object]'
# 每条样本落盘后立即追加写 metrics.csv：中断再跑时用 -SkipExisting，已完成的部分不会丢。
$metricsFile = Join-Path $OutputDir 'metrics.csv'
$processed = 0
:groupLoop foreach ($group in $Groups) {
    foreach ($case in $cases) {
        if ($MaxCases -gt 0 -and $processed -ge $MaxCases) {
            Write-Host ("达到 -MaxCases {0}，停止本次运行。" -f $MaxCases)
            break groupLoop
        }
        $caseId = [string]$case.caseId
        $rawRequirement = [string]$case.rawRequirement
        $responseFile = Join-Path $responseRoot "$group\$caseId.json"
        $validationFile = Join-Path $validationRoot "$group\$caseId.json"
        # 两个文件都在才算这条样本完整；只跑到一半的样本会被重跑，避免出现有响应无校验的空洞。
        if ($SkipExisting -and (Test-Path -LiteralPath $responseFile) -and (Test-Path -LiteralPath $validationFile)) {
            Write-Host ("{0}/{1}: 已有完整结果，跳过。" -f $group, $caseId)
            continue
        }
        $generationBody = New-GenerationPayload $group $caseId $rawRequirement
        $before = Get-MetricSnapshot
        $watch = [System.Diagnostics.Stopwatch]::StartNew()
        $generation = Invoke-JsonPost (Get-GenerationUri $group) $generationBody
        $watch.Stop()
        $afterGeneration = Get-MetricSnapshot
        $artifact = Get-GenerationArtifact $group $generation.Response

        $generationSnapshot = if ($null -ne $generation.Response) { $generation.Response } else {
            [ordered]@{ httpStatus = $generation.HttpStatus; errorMessage = $generation.ErrorMessage }
        }
        $generationSnapshot | ConvertTo-Json -Depth 50 | Set-Content -LiteralPath $responseFile -Encoding UTF8
        Assert-ChinesePreserved -FilePath $responseFile -Group $group -CaseId $caseId -RawRequirement $rawRequirement

        $validationPayload = [ordered]@{
            rawRequirement = $rawRequirement
            requirementJson = $artifact.requirementJson
            srsText = $artifact.srsText
            usecaseCode = $artifact.usecaseCode
            flowchartCode = $artifact.flowchartCode
        } | ConvertTo-Json -Depth 50
        $validation = Invoke-JsonPost ($BaseUrl.TrimEnd('/') + '/api/v1/evaluation/validate') $validationPayload
        $afterValidation = Get-MetricSnapshot
        $validationSnapshot = if ($null -ne $validation.Response) { $validation.Response } else {
            [ordered]@{ httpStatus = $validation.HttpStatus; errorMessage = $validation.ErrorMessage }
        }
        $validationSnapshot | ConvertTo-Json -Depth 50 | Set-Content -LiteralPath (Join-Path $validationRoot "$group\$caseId.json") -Encoding UTF8

        $validationData = Get-Value $validation.Response 'data'
        $requirementGate = Get-Value $validationData 'requirementGateResult'
        $diagramGate = Get-Value $validationData 'diagramGateResult'
        $shapeComplete = [bool](Get-Value $validationData 'artifactShapeComplete' $false)
        $requirementGatePassed = [bool](Get-Value $requirementGate 'passed' $false)
        $diagramGatePassed = [bool](Get-Value $diagramGate 'passed' $false)
        $structurePassed = [bool](Get-Value $validationData 'passed' $false)
        $parseStatus = if ($artifact.parseFailed) { 'PARSE_FAILED' } elseif ($artifact.parsedSuccessfully) { 'PARSED' } else { 'MODEL_FAILED' }
        $failureMessage = if (-not [string]::IsNullOrWhiteSpace($artifact.failureMessage)) { $artifact.failureMessage } else { $generation.ErrorMessage }

        $rows.Add([pscustomobject]@{
            group = $group
            caseId = $caseId
            generationHttpStatus = $generation.HttpStatus
            validationHttpStatus = $validation.HttpStatus
            generationStatus = $artifact.status
            parseStatus = $parseStatus
            artifactShapeComplete = $shapeComplete
            requirementGatePassed = $requirementGatePassed
            diagramGatePassed = $diagramGatePassed
            structurePassed = $structurePassed
            modelCallCount = $artifact.modelCallCount
            repairRounds = $artifact.repairRounds
            reviewerIssueCount = $artifact.reviewerIssueCount
            reviewerToolCalls = $artifact.reviewerToolCalls
            generationWallClockMs = $watch.ElapsedMilliseconds
            reportedElapsedMs = $artifact.elapsedMs
            promptTokensDelta = [long]($afterGeneration.PromptTokens - $before.PromptTokens)
            generationTokensDelta = [long]($afterGeneration.GenerationTokens - $before.GenerationTokens)
            nodeCallsDelta = [long]($afterValidation.NodeCalls - $before.NodeCalls)
            toolCallsDelta = [long]($afterValidation.ToolCalls - $before.ToolCalls)
            failureMessage = $failureMessage
        })
        $newRow = $rows[$rows.Count - 1]
        if (Test-Path -LiteralPath $metricsFile) {
            $newRow | Export-Csv -LiteralPath $metricsFile -NoTypeInformation -Encoding UTF8 -Append
        } else {
            $newRow | Export-Csv -LiteralPath $metricsFile -NoTypeInformation -Encoding UTF8
        }
        $processed++
        Write-Host ("{0}/{1}: status={2}, parse={3}, structure={4}, elapsedMs={5}" -f $group, $caseId,
            $artifact.status, $parseStatus, $structurePassed, $watch.ElapsedMilliseconds)
    }
}

# 汇总统一从已落盘的 metrics.csv 重建：续跑（-SkipExisting）后仍能得到全量汇总。
if (Test-Path -LiteralPath $metricsFile) {
    $rows = @(Import-Csv -LiteralPath $metricsFile -Encoding UTF8 | ForEach-Object {
        [pscustomobject]@{
            group = [string]$_.group
            parseStatus = [string]$_.parseStatus
            structurePassed = ([string]$_.structurePassed).Trim() -eq 'True'
            generationWallClockMs = [double]$_.generationWallClockMs
            promptTokensDelta = [double]$_.promptTokensDelta
            generationTokensDelta = [double]$_.generationTokensDelta
        }
    })
}

$summary = New-Object 'System.Collections.Generic.List[object]'
foreach ($group in $Groups) {
    $groupRows = @($rows | Where-Object { $_.group -eq $group })
    $parsed = @($groupRows | Where-Object { $_.parseStatus -eq 'PARSED' }).Count
    $structure = @($groupRows | Where-Object { $_.structurePassed }).Count
    $parseFailed = @($groupRows | Where-Object { $_.parseStatus -eq 'PARSE_FAILED' }).Count
    $summary.Add([pscustomobject]@{
        group = $group
        samples = $groupRows.Count
        parsed = $parsed
        structurePassed = $structure
        parseFailed = $parseFailed
        avgGenerationWallClockMs = if ($groupRows.Count -eq 0) { 0 } else { [math]::Round((($groupRows | Measure-Object generationWallClockMs -Average).Average), 2) }
        avgPromptTokens = if ($groupRows.Count -eq 0) { 0 } else { [math]::Round((($groupRows | Measure-Object promptTokensDelta -Average).Average), 2) }
        avgGenerationTokens = if ($groupRows.Count -eq 0) { 0 } else { [math]::Round((($groupRows | Measure-Object generationTokensDelta -Average).Average), 2) }
        semanticMetrics = 'MANUAL_REVIEW_REQUIRED'
    })
}
$summaryFile = Join-Path $OutputDir 'summary.csv'
$summary | Export-Csv -LiteralPath $summaryFile -NoTypeInformation -Encoding UTF8

$reviewRows = New-Object 'System.Collections.Generic.List[object]'
foreach ($group in $Groups) {
    foreach ($case in $cases) {
        foreach ($expected in @($case.humanAnnotation.expectedRequirements)) {
            $reviewRows.Add([pscustomobject]@{
                group = $group
                caseId = [string]$case.caseId
                itemType = 'requirement'
                itemKey = [string]$expected.requirementKey
                expectedStatement = [string]$expected.statement
                modelItemId = ''
                manualLabel = ''
                reviewerNote = ''
            })
        }
        foreach ($element in @($case.humanAnnotation.acceptableDiagramElements)) {
            $reviewRows.Add([pscustomobject]@{
                group = $group
                caseId = [string]$case.caseId
                itemType = 'diagram'
                itemKey = [string]$element.elementType + ':' + [string]$element.label
                expectedStatement = [string]$element.label
                modelItemId = ''
                manualLabel = ''
                reviewerNote = ''
            })
        }
    }
}
$reviewFile = Join-Path $OutputDir 'manual-review-template.csv'
$reviewRows | Export-Csv -LiteralPath $reviewFile -NoTypeInformation -Encoding UTF8

Write-Host "Metrics file: $metricsFile"
Write-Host "Summary file: $summaryFile"
Write-Host "Manual review template: $reviewFile"
$summary | Format-Table -AutoSize
