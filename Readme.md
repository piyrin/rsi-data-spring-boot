# RSI Data 后端 · Dr.Spider 任务 3

`task3` 基于课程 `dev_examples`，使用 `dev_rsi` 引擎动态注册和执行 Dr.Spider 流程。

## 离线构建与启动

将 `dr-spider-baseline` 放在本仓库同级目录，并按其说明准备 `.venv`、Dr.Spider 数据和课程 Maven 缓存。在本仓库根目录使用 Windows PowerShell 运行下列命令。已有公开索引时可跳过生成索引的一行。

```powershell
$baseline = (Resolve-Path '../dr-spider-baseline').Path
$runtime = Join-Path $baseline '.local/task2-rsi-data/spring-boot'
$maven = Join-Path $runtime 'runtime/apache-maven-3.9.16/bin/mvn.cmd'
$settings = Join-Path $runtime 'settings.xml'
$repository = Join-Path $baseline 'runs/week-20261130-course-engine/maven-repository'
$indexDir = Join-Path $baseline 'runs/course-dynamic/build/dataset'
if (!(Test-Path (Join-Path $indexDir 'public-samples.json'))) {
    & "$baseline/.venv/Scripts/python.exe" -B -X utf8 "$baseline/task2-rsi-data/experiment/prepare_course_dynamic.py" $indexDir
    if ($LASTEXITCODE -ne 0) { throw 'Dataset index preparation failed.' }
}
$env:JAVA_HOME = 'D:\IntelliJ-IDEA\jbr'
& $maven -o -s $settings "-Dmaven.repo.local=$repository" -pl core-starter -am package '-Dmaven.test.skip=true'
if ($LASTEXITCODE -ne 0) { throw 'Backend build failed.' }
& ./start-task3.ps1
```

启动脚本使用本地 H2，并监听 `127.0.0.1:30845`。按 Ctrl+C 停止。可传 `-Port`、`-JavaHome` 和 `-H2Jar`。Worker 路径可通过以下环境变量覆盖，Java 系统属性 `course.dynamic.root`、`course.dynamic.python`、`course.dynamic.index`、`course.dynamic.records` 优先。运行记录默认写入本仓库的 `core-starter/target/task3-records/`。

| 环境变量 | 默认值 |
| --- | --- |
| `COURSE_DYNAMIC_ROOT` | 同级 `dr-spider-baseline` |
| `COURSE_DYNAMIC_PYTHON` | 分析仓库下的 `.venv/Scripts/python.exe` |
| `COURSE_DYNAMIC_INDEX` | 分析仓库下的 `runs/course-dynamic/build/dataset/public-samples.json` |
| `COURSE_DYNAMIC_RECORDS` | 后端仓库下的 `core-starter/target/task3-records` |

模型动作从分析仓库的 `.env` 或进程环境读取 `THINGO_BASE_URL` 和 `THINGO_API_KEY`。SQLite 样本库以只读模式打开。

## 课程流程调用

任务 3 业务调用统一使用 `POST /api/engine/flow` 和 `@com.horsecoder.common.whuTalent.dataTesting.core/FLOW_RUN`。将动作载荷编码为 `params.structure` 字符串，返回结果位于 `data.value.result`，需要再解析一层 JSON。

```powershell
$url = 'http://127.0.0.1:30845/api/engine/flow'
$body = @{
    flowId = '@com.horsecoder.common.whuTalent.dataTesting.core/FLOW_RUN'
    params = @{ structure = '{"action":"dataset","sample_id":"NLQ_value_synonym-00162-post"}' }
} | ConvertTo-Json -Depth 4 -Compress
$response = Invoke-RestMethod -Method Post -Uri $url -ContentType 'application/json' -Body $body
$response.data.value.result | ConvertFrom-Json
```

- `dataset` 按 `sample_id` 返回题面、SQLite 标识及 schema，无需模型调用。 `catalog` 返回规划用 Skill 契约和流程示例。
- `run` 接收 `sample_id` 和可选的 `structure`。将人工提示或原生画布 ViewState 作为动作载荷内的 `structure` 对象。缺失或无效动作会返回包含 `status: "failed"` 和 `error` 的结果。
- `evo_seed` 注册可复用的首轮流程。 `evo_extend` 在同一后端进程按 `seed_id` 和 `sample_id` 复用它。
- 使用同一 HTTP 入口调用 `@course/FLOW_RETRIEVE`，并传 `params: {}`，可查看引擎已注册的 Skill。 `@course/DR_SPIDER_DYNAMIC` 为旧调用方保留兼容入口。
