# RSI Data 后端 · Dr.Spider 十题验收

课程 `FlowCodeRun` 接收前端画布的 `structure`，注册本次运行入参，按案例流程 ID 调用 `rsi-flow` 并读取结果。十份案例编排位于 `core-flow/src/main/resources/flow/Task2/Cases/`，各节点引用 `Atoms/` 中独立注册的原子流程。每项原子能力由同名 `@Flow` 方法执行，Python 进程由 Spring Boot 在单次案例运行期间启动和回收。

现场验收前，将分析仓库放于与本仓库同级的 `dr-spider-baseline` 目录，按其说明准备 Dr.Spider、评测器和课程模型账户。路径不同时，可在启动后端的终端设置 `TASK2_ANALYSIS_ROOT` 和 `TASK2_PYTHON`。使用课程 Maven 配置编译，在 `30845` 端口启动本后端。`start-task2.ps1` 可使用课程验收的 H2 配置启动。

```powershell
mvn.cmd -s 'C:/course/settings.xml' -pl core-starter -am -DskipTests package
& ./start-task2.ps1 -H2Jar 'C:/course/h2-1.4.199.jar'
```

在前端打开十题入口，选择案例和题面后点击「运行」。[课程前端](https://github.com/piyrin/rsi-data-platform) · [Python 节点与实测报告](https://github.com/piyrin/dr-spider-baseline#课程十题验收)
