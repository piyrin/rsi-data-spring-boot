package com.horsecoder.common.whuTalent.core.flow.Run.code;

import cc.eamon.open.flow.core.FlowEngine;
import cc.eamon.open.flow.core.stereotype.Flow;
import cc.eamon.open.flow.spring.FlowComponent;

@FlowComponent
public class FlowCodeRun {
    static final String FLOW_ID = "@com.horsecoder.common.whuTalent.dataTesting.core/FLOW_RUN";

    private final CourseDynamicFlows courseDynamicFlows;

    public FlowCodeRun(CourseDynamicFlows courseDynamicFlows) {
        this.courseDynamicFlows = courseDynamicFlows;
    }

    @Flow("FLOW_CODE_RUN")
    public void flowCodeRun(String structure) {
        String result = courseDynamicFlows.executeStructure(structure);
        FlowEngine.instance().register(FLOW_ID, "result", result);
    }
}
