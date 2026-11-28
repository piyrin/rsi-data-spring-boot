package com.horsecoder.common.whuTalent.core.flow.Task2;

import cc.eamon.open.flow.config.flow.FlowConfig;
import cc.eamon.open.flow.config.flow.FlowNodeConfig;
import cc.eamon.open.flow.core.context.Initializer;
import cc.eamon.open.flow.core.context.InitializerEnums;
import cc.eamon.open.flow.core.stereotype.execute.holder.FlowHolder;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

public final class Task2FlowRegistry {
    private static final Logger LOGGER = LoggerFactory.getLogger(Task2FlowRegistry.class);
    private static boolean registered;

    private Task2FlowRegistry() {}

    public static synchronized void register() throws Exception {
        if (registered) {
            return;
        }
        Map<String, FlowConfig> atoms = load("Atoms");
        Map<String, FlowConfig> cases = load("Cases");
        if (atoms.isEmpty() || cases.size() != 10) {
            throw new IllegalStateException("未找到原子能力或十道案例的流程配置。");
        }
        Map<String, FlowConfig> configs = new LinkedHashMap<>(atoms);
        configs.putAll(cases);
        Map<FlowNodeConfig, FlowConfig> owners = new IdentityHashMap<>();
        for (FlowConfig config : configs.values()) {
            for (FlowNodeConfig node : config.getNodes()) {
                owners.put(node, config);
            }
        }
        Initializer registry = InitializerEnums.DEFAULT.getInitializer();
        registry.addFlowNodeConfigFlowConfig(owners);
        registry.addExtraFlowConfig(configs);
        for (Map.Entry<String, FlowConfig> flow : configs.entrySet()) {
            Map<String, FlowHolder> holder = new LinkedHashMap<>();
            holder.put(flow.getKey(), new FlowHolder(flow.getValue()));
            registry.addExtraFlowHolder(holder);
        }
        registered = true;
        LOGGER.info("Task2 流程已注册，原子能力 {} 个，案例 {} 道", atoms.size(), cases.size());
    }

    private static Map<String, FlowConfig> load(String group) throws IOException {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        ObjectMapper mapper = new ObjectMapper();
        Map<String, FlowConfig> configs = new LinkedHashMap<>();
        for (Resource resource : resolver.getResources("classpath:/flow/Task2/" + group + "/*.json")) {
            try (InputStream stream = resource.getInputStream()) {
                FlowConfig config = mapper.readValue(stream, FlowConfig.class);
                if (configs.put(config.getId(), config) != null) {
                    throw new IllegalStateException("流程 ID 重复 " + config.getId());
                }
            }
        }
        return configs;
    }
}
