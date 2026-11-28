package com.horsecoder.common.whuTalent.core.flow.Run.code;

import cc.eamon.open.flow.core.FlowEngine;
import cc.eamon.open.flow.core.stereotype.Flow;
import cc.eamon.open.flow.spring.FlowComponent;
import com.horsecoder.common.whuTalent.core.flow.Task2.Task2FlowRegistry;
import com.horsecoder.common.whuTalent.core.flow.Task2.Task2PythonSession;

@FlowComponent
public class FlowCodeRun {
    @Flow("FLOW_CODE_RUN")
    public void flowCodeRun(String structure) throws Exception {
        FlowEngine engine = FlowEngine.instance();
        Task2FlowRegistry.register();
        try (Task2PythonSession session = Task2PythonSession.start(structure)) {
            engine.registerWithDefaultScope("task2RunId", session.runId());
            engine.run(session.flowId());
            Object result = engine.retrieveFlowResults(session.flowId()).get("task2Result");
            if (!(result instanceof String)) throw new IllegalStateException("案例流程未返回执行结果。");
            engine.registerWithDefaultScope("result", result);
        }
    }
}
