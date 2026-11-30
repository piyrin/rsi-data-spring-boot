package com.horsecoder.common.whuTalent.core.flow.Run.code;

import cc.eamon.open.flow.config.builder.flow.FlowConfigBuilder;
import cc.eamon.open.flow.config.flow.FlowConfig;
import cc.eamon.open.flow.core.FlowEngine;
import cc.eamon.open.flow.core.stereotype.Flow;
import cc.eamon.open.flow.spring.FlowComponent;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.horsecoder.common.whuTalent.core.request.GPTContext;

import java.lang.String;
import java.util.List;


/**
 * 运行
 * @com.horsecoder.common.whuTalent.dataTesting.core/FLOW_RUN
 * <p>
 * Author: horsecoder
 * Email: eamon@horsecoder.com
 */
@FlowComponent
public class FlowCodeRun {

    /**
     * 运行
     * FLOW_CODE_RUN
     *
     * @param structure 结构
     * @result result 运行结果
     */
    @Flow("FLOW_CODE_RUN")
    public void flowCodeRun(
            String structure
    ) throws Exception{
        // 初始化流程出参
        String result = null;
        // TODO：开始流程

        // structure 可以是先验知识，比如，编排好的数据库结构，编排好的人际关系
        // structure 可以直接是原子能力、流程能力的编排结构
        // structure 可以是Agent的编排结构

        JSONArray array = JSONObject.parseObject(structure).getJSONArray("elements");

        try {
            // 取一个编排示例
            FlowConfig exampleConfig = FlowEngine.instance().getFlows().get("@cn.edu.whu.ymxiong/FLOW_ADD_ABS");
            String exampleString = FlowConfigBuilder.toJSONString(exampleConfig);

            // 描述一段需求
            StringBuilder flowStrings = new StringBuilder(exampleString+
                    "\n参考如上示例生成编排json，id为@cn.edu.whu.ymxiong/FLOW_SUBTRACT_ADD，编排的目标是输入三个数num1,num2,num3,,后两个数相减,再与第一个数相加。" +
                    "\n参数对应关系很重要，节点参数描述里，前面参数的输出名，必须对应后续参数的输入名，前后的参数请对应。" +
                    "\n有以下skills可供调用：" +
                    "\n");

            // 检索可用的skills
            @SuppressWarnings("unchecked") List<String> skills = (List<String>) FlowEngine.instance()
                    .register("structure", structure)
                    .run("@com.horsecoder.common.whuTalent.flowTesting.core/FLOW_RETRIEVE")
                    .retrieve("skills");

            for (String skill : skills) {
                flowStrings.append(skill).append("\n");
            }

            // 交给gpt去生成
            String gptResult = GPTContext.gptRequest.run(flowStrings.toString());

            // 注册编排结果给FlowEngine
            FlowEngine.instance().addFlow(gptResult);


            // 运行并取出结果
            Object flowResult = FlowEngine.instance()
                    .register("num1", -10.6494)
                    .register("num2", 5)
                    .register("num3", 6)
                    .run("@cn.edu.whu.ymxiong/FLOW_SUBTRACT_ADD")
                    .retrieve("result");
            System.out.println(flowResult);
            System.out.println();

            // 递归进化的示例
            // 检索可用的skills
            @SuppressWarnings("unchecked") List<String> newSkills = (List<String>) FlowEngine.instance()
                    .register("structure", structure)
                    .run("@com.horsecoder.common.whuTalent.flowTesting.core/FLOW_RETRIEVE")
                    .retrieve("skills");

            StringBuilder evoFlowBuilder = new StringBuilder(exampleString+
                    "\n参考如上示例生成编排json，id为@cn.edu.whu.ymxiong/FLOW_EVO，必须使用@cn.edu.whu.ymxiong/FLOW_SUBTRACT_ADD，扩展编排这个流程，并再实现一个功能。" +
                    "\n参数对应关系很重要，节点参数描述里，前面参数的输出名，必须对应后续参数的输入名，前后的参数请对应。" +
                    "\n有以下skills可供调用：" +
                    "\n");

            for (String skill : newSkills) {
                evoFlowBuilder.append(skill).append("\n");
            }

            // 交给gpt去生成
            gptResult = GPTContext.gptRequest.run(evoFlowBuilder.toString());
            // 注册编排结果给FlowEngine
            FlowEngine.instance().addFlow(gptResult);

            System.out.println();

            // 结束流程
            FlowEngine.instance().register("result", result);
        } catch (Exception e) {
            System.out.println();
        }

    }


}
