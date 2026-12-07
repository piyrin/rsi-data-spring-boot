# RSI Data 后端 · Dr.Spider 任务 3（路线 A）

`task3` 分支基于课程 `dev_examples`，在 `dev_rsi` 引擎上支持 **路线 A（13 个数据库无关原子 Skill 与自底向上复合流动态注册/执行）** 及任务 3 兼容接口。

## 核心能力与契约

- **业务统一入口**：`POST /api/engine/flow`，`flowId = @com.horsecoder.common.whuTalent.dataTesting.core/FLOW_RUN`，动作载荷放在 `params.structure` JSON 字符串中，结果位于 `data.value.result`。
- **路线 A 主线动作**：
  - `auto_catalog`：调用 `@course/AUTO_RETRIEVE`（`FlowEngine.getFlows()`），返回当前引擎已注册的 **13 个数据库无关原子 Skill**（`@course/ATOM_INIT`、`ATOM_INTENT`、`ATOM_SCHEMA_LINK`、`ATOM_GROUND_CHECK`、`ATOM_LOOKUP`、`ATOM_SAMPLE`、`ATOM_SEMANTIC_ALIGN`、`ATOM_GENERATE`、`ATOM_EXECUTE`、`ATOM_OUTPUT_CHECK`、`ATOM_DIAGNOSE`、`ATOM_REPAIR`、`ATOM_EMIT`）与演化复合子流程 `@course/AUTO_SUB_*`。
  - `auto_register`：在 `FlowEngine` 内校验（安全 JEXL 条件白名单、端口依赖、可达性、`MAX_GRAPH_STEPS=28` 防死锁）并通过 `addFlow` 幂等注册子流程或顶层流程。
  - `auto_exec`：按 `sample_id` 与 `flow_id` 执行只读 SQLite 探查与 SQL 生成，支持高并发下 `clearRouteAScopes()` 作用域隔离。
- **兼容与辅助动作**：`dataset`（按 `sample_id` 返回公开题面、SQLite 标识与建表 DDL）、`catalog`、`run`、`evo_seed` / `evo_extend`、`@course/FLOW_RETRIEVE`、`@course/DR_SPIDER_DYNAMIC`。
- **最新任务 3 正式汇报**：以 `dr-spider-baseline` 的路线 A 报告为准——[任务 3 路线 A 自底向上演化编排实验报告](https://github.com/piyrin/dr-spider-baseline/blob/main/reports/%E4%BB%BB%E5%8A%A13%E8%B7%AF%E7%BA%BF%E8%87%AA%E5%BA%95%E5%90%91%E4%B8%8A%E6%BC%94%E5%8C%96%E7%BC%96%E6%8E%92%E5%AE%9E%E9%AA%8C%E6%8A%A5%E5%91%8A.md)（早期 `structure` 注入对照仅保留为历史归档）。

## 离线构建与启动

将 `dr-spider-baseline` 放在本仓库同级目录，并按其说明准备 `.venv`、Dr.Spider 数据和课程 Maven 缓存。在本仓库根目录使用 Windows PowerShell 运行下列命令（已有公开索引时可跳过索引生成步骤）：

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

启动脚本默认使用本地 H2 并监听 `127.0.0.1:30845`（按 `Ctrl+C` 停止），支持 `-Port`、`-JavaHome`、`-H2Jar`。运行记录默认写入 `core-starter/target/task3-records/`。模型配置从 `dr-spider-baseline/.env` 或环境变量读取 `THINGO_BASE_URL` 与 `THINGO_API_KEY`。

| 环境变量 | 默认值 |
| --- | --- |
| `COURSE_DYNAMIC_ROOT` | 同级 `dr-spider-baseline` |
| `COURSE_DYNAMIC_PYTHON` | 分析仓库下的 `.venv/Scripts/python.exe` |
| `COURSE_DYNAMIC_INDEX` | 分析仓库下的 `runs/course-dynamic/build/dataset/public-samples.json` |
| `COURSE_DYNAMIC_RECORDS` | 后端仓库下的 `core-starter/target/task3-records` |
