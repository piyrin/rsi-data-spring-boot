package com.horsecoder.common.whuTalent.core.flow.Run.code;

import cc.eamon.open.flow.core.FlowEngine;
import cc.eamon.open.flow.config.flow.FlowConfig;
import cc.eamon.open.flow.core.context.FlowContextHolder;
import cc.eamon.open.flow.core.context.initializer.InitializerEnums;
import cc.eamon.open.flow.core.stereotype.Flow;
import cc.eamon.open.flow.core.stereotype.definition.FlowCode;
import cc.eamon.open.flow.core.stereotype.support.route.ExecutorHolder;
import cc.eamon.open.flow.model.enums.TypeEnums;
import cc.eamon.open.flow.route.Routes;
import cc.eamon.open.flow.spring.FlowComponent;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONException;
import com.alibaba.fastjson.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@FlowComponent
public class CourseDynamicFlows {
    private static final String ENTRY = "@course/DR_SPIDER_DYNAMIC";
    private static final String EXAMPLE = "@course/DR_SPIDER_EXAMPLE";
    private static final String RETRIEVE = "@course/FLOW_RETRIEVE";
    private static final String AUTO_RETRIEVE = "@course/AUTO_RETRIEVE";
    private static final int MAX_GRAPH_STEPS = 28;
    private static final AtomicInteger REGISTRATIONS = new AtomicInteger();
    private static final Map<String, Seed> SEEDS = new ConcurrentHashMap<>();
    private static final ThreadLocal<Run> ACTIVE = new ThreadLocal<>();
    private static final ThreadLocal<GraphRun> ACTIVE_GRAPH = new ThreadLocal<>();
    private volatile Map<String, Map<String, TypeEnums>> atomicResultTypes;
    private static final ScheduledThreadPoolExecutor TIMEOUT = new ScheduledThreadPoolExecutor(1, task -> {
        Thread thread = new Thread(task, "course-dynamic-worker-timeout");
        thread.setDaemon(true);
        return thread;
    });
    static { TIMEOUT.setRemoveOnCancelPolicy(true); }

    private JSONObject catalog() throws IOException {
        try (InputStream source = getClass().getResourceAsStream("/course-dynamic/skills.json")) {
            if (source == null) throw new IOException("Missing course dynamic skill contract");
            JSONObject catalog = JSON.parseObject(source, JSONObject.class);
            for (Object entry : catalog.getJSONArray("skills")) {
                JSONObject skill = (JSONObject) entry;
                String reference = skill.getString("reference");
                FlowCode code = InitializerEnums.getFlowCode(reference);
                JSONArray inputs = skill.getJSONArray("params");
                if (code == null || code.getParamTypes().size() != inputs.size()) {
                    throw new IOException("Missing atomic event or wrong arity: " + reference);
                }
                List<TypeEnums> types = code.getParamTypes();
                for (int i = 0; i < inputs.size(); i++) {
                    if (types.get(i) != TypeEnums.getTypeByKeyword(inputs.getJSONObject(i).getString("type"))) {
                        throw new IOException("Event input type differs from contract: " + reference);
                    }
                }
            }
            return catalog;
        }
    }

    private JSONObject atomicCatalog() throws IOException {
        try (InputStream source = getClass().getResourceAsStream("/course-dynamic/atomic-skills.json")) {
            if (source == null) throw new IOException("Missing Route A atomic skill contract");
            JSONObject catalog = JSON.parseObject(source, JSONObject.class);
            Map<String, Map<String, TypeEnums>> resultTypes = new HashMap<>();
            for (Object entry : catalog.getJSONArray("skills")) {
                JSONObject skill = (JSONObject) entry;
                String reference = skill.getString("reference");
                FlowCode code = InitializerEnums.getFlowCode(reference);
                JSONArray inputs = skill.getJSONArray("params");
                if (code == null || code.getParamTypes().size() != inputs.size()) {
                    throw new IOException("Missing atomic Route A event or wrong arity: " + reference);
                }
                List<TypeEnums> types = code.getParamTypes();
                for (int i = 0; i < inputs.size(); i++) {
                    if (types.get(i) != TypeEnums.getTypeByKeyword(inputs.getJSONObject(i).getString("type"))) {
                        throw new IOException("Route A event input type differs from contract: " + reference);
                    }
                }
                Map<String, TypeEnums> ports = new HashMap<>();
                for (Object resObj : skill.getJSONArray("results")) {
                    JSONObject res = (JSONObject) resObj;
                    TypeEnums portType = TypeEnums.getTypeByKeyword(res.getString("type"));
                    if (portType == null) {
                        throw new IOException("Unsupported Route A result port type: " + res.getString("type"));
                    }
                    ports.put(res.getString("name"), portType);
                }
                resultTypes.put(reference, ports);
            }
            this.atomicResultTypes = resultTypes;
            return catalog;
        }
    }

    @Flow("AT_RETRIEVE")
    public void autoRetrieve() {
        FlowEngine engine = FlowEngine.instance();
        JSONArray skills = new JSONArray();
        for (Map.Entry<String, FlowConfig> item : new TreeMap<>(engine.getFlows()).entrySet()) {
            String id = item.getKey();
            boolean atomic = id.startsWith("@course/ATOM_");
            boolean composite = id.startsWith("@course/AUTO_SUB_");
            if ((!atomic && !composite) || InitializerEnums.getFlowHolder(id) == null) continue;
            FlowConfig config = item.getValue();
            JSONObject skill = new JSONObject();
            skill.put("id", id);
            String description = config.getDescription();
            if (description == null || description.trim().isEmpty()) {
                description = atomic
                        ? "Atomic SQLite workflow node."
                        : "Composite evolved sub-flow operating on workflow state.";
            }
            skill.put("description", description);
            skill.put("params", publicPorts(config.getParams()));
            skill.put("results", publicPorts(config.getResults()));
            skill.put("kind", atomic ? "atomic" : "composite");
            skills.add(skill);
        }
        JSONObject result = new JSONObject();
        result.put("skills", skills);
        engine.register(AUTO_RETRIEVE, "result", result.toJSONString());
    }

    @Flow("CD_RETRIEVE")
    public void retrieve() {
        FlowEngine engine = FlowEngine.instance();
        JSONArray skills = new JSONArray();
        for (Map.Entry<String, FlowConfig> item : new TreeMap<>(engine.getFlows()).entrySet()) {
            String id = item.getKey();
            boolean atomic = id.startsWith("@course/SKILL_");
            if ((!atomic && !id.startsWith("@course/EVO_STAGE")) || InitializerEnums.getFlowHolder(id) == null) continue;
            FlowConfig config = item.getValue();
            JSONObject skill = new JSONObject();
            skill.put("id", id);
            String description = config.getDescription();
            if (description == null || description.trim().isEmpty()) {
                description = id.startsWith("@course/EVO_STAGE1_")
                        ? "Build a read-only SQLite draft from question, schema and evidence."
                        : "Execute an evolved SQLite workflow and return the final result.";
            }
            skill.put("description", description);
            skill.put("params", publicPorts(config.getParams()));
            skill.put("results", publicPorts(config.getResults()));
            skill.put("kind", atomic ? "atomic" : "composite");
            skills.add(skill);
        }
        JSONObject result = new JSONObject();
        result.put("skills", skills);
        engine.register(RETRIEVE, "result", result.toJSONString());
    }

    private JSONArray publicPorts(Object ports) {
        JSONArray result = new JSONArray();
        for (Object entry : (JSONArray) JSON.toJSON(ports)) {
            JSONObject port = (JSONObject) entry;
            JSONObject output = new JSONObject();
            for (String key : Arrays.asList("name", "type", "notnull")) output.put(key, port.get(key));
            result.add(output);
        }
        return result;
    }

    @Flow("CD_RUN")
    public void run(String structure) {
        FlowEngine.instance().register(ENTRY, "result", executeStructure(structure, ENTRY));
    }

    public String executeStructure(String structure) {
        return executeStructure(structure, FlowCodeRun.FLOW_ID);
    }

    private String executeStructure(String structure, String entry) {
        String runId = UUID.randomUUID().toString().replace("-", "");
        try {
            JSONObject input = parseRequest(structure);
            String action = input.getString("action");
            FlowEngine engine = FlowEngine.instance();
            try (Worker worker = new Worker()) {
                try {
                    JSONObject request = new JSONObject();
                    request.put("request", input);
                    request.put("catalog", catalog());
                    request.put("example", engine.getFlows().get(EXAMPLE));
                    request.put("run_id", runId);
                    if ("auto_catalog".equals(action) || "auto_register".equals(action) || "auto_exec".equals(action)) {
                        JSONObject available = JSON.parseObject((String) execute(engine, AUTO_RETRIEVE, "result", entry));
                        request.put("registry", available.getJSONArray("skills"));
                        request.put("atomic_catalog", atomicCatalog());
                        JSONObject reply = (JSONObject) worker.request("begin", request);
                        if ("auto_catalog".equals(action)) {
                            return reply.toJSONString();
                        }
                        if ("auto_register".equals(action)) {
                            boolean allowExisting = Boolean.TRUE.equals(input.getBoolean("allow_existing"));
                            JSONObject flow = reply.getJSONObject("register");
                            String targetId = flow.getString("id");
                            String regStatus;
                            if (allowExisting && engine.getFlows().containsKey(targetId)
                                    && InitializerEnums.getFlowHolder(targetId) != null) {
                                regStatus = "already_registered";
                            } else {
                                registerDynamicFlow(engine, flow);
                                regStatus = "registered";
                            }
                            JSONObject updated = JSON.parseObject((String) execute(engine, AUTO_RETRIEVE, "result", entry));
                            JSONObject registered = new JSONObject();
                            registered.put("status", regStatus);
                            registered.put("id", targetId);
                            registered.put("registry", updated.getJSONArray("skills"));
                            return registered.toJSONString();
                        }
                        JSONObject execSpec = reply.getJSONObject("exec");
                        String flowId = execSpec.getString("flow_id");
                        JSONObject inlineFlow = execSpec.getJSONObject("flow");
                        if (inlineFlow != null) {
                            flowId = registerDynamicFlow(engine, inlineFlow);
                        } else if (!engine.getFlows().containsKey(flowId) || InitializerEnums.getFlowHolder(flowId) == null) {
                            throw new IOException("Requested Route A flow is not registered: " + flowId);
                        }
                        return runGraphPlan(engine, worker, flowId, entry);
                    }
                    if ("evo_seed".equals(action) || "evo_extend".equals(action)) {
                        JSONObject available = JSON.parseObject((String) execute(engine, RETRIEVE, "result", entry));
                        request.put("registry", available.getJSONArray("skills"));
                        String seedId = input.getString("seed_id");
                        Seed seed = seedId == null ? null : SEEDS.get(seedId);
                        if (seed != null && seed.sample.equals(input.getString("sample_id"))) {
                            request.put("seed", seed.plan);
                        }
                    }
                    JSONObject reply = (JSONObject) worker.request("begin", request);
                    JSONObject plan = reply.getJSONObject("plan");
                    if (plan == null) return reply.toJSONString();

                    String output = runPlan(engine, worker, plan, entry);
                    if ("evo_seed".equals(action)) {
                        SEEDS.put(plan.getJSONObject("flow").getString("id"), new Seed(input.getString("sample_id"), plan));
                    }
                    return output;
                } catch (Exception error) {
                    JSONObject receipt = new JSONObject();
                    try {
                        receipt.putAll((JSONObject) worker.request("fail", errorDetail(error)));
                    } catch (IOException | JSONException ignored) { }
                    return failure(runId, error, receipt);
                }
            }
        } catch (Exception error) {
            return failure(runId, error, new JSONObject());
        }
    }

    private static JSONObject parseRequest(String structure) {
        Object payload;
        try {
            payload = structure == null ? null : JSON.parse(structure);
        } catch (JSONException error) {
            throw new IllegalArgumentException("params.structure must be a valid JSON object encoded as a string.");
        }
        if (!(payload instanceof JSONObject)) {
            throw new IllegalArgumentException("params.structure must be a JSON object encoded as a string with an action.");
        }
        JSONObject request = (JSONObject) payload;
        Object action = request.get("action");
        if (!(action instanceof String)) {
            throw new IllegalArgumentException("Task 3 requires an action. Place a canvas ViewState in the request's structure field with action=run and sample_id. Generated flow JSON is accepted from the validated worker only.");
        }
        if (!Arrays.asList("dataset", "catalog", "run", "evo_seed", "evo_extend",
                "auto_catalog", "auto_register", "auto_exec").contains(action)) {
            throw new IllegalArgumentException("Unknown Task 3 action. Expected dataset, catalog, run, evo_seed, evo_extend, auto_catalog, auto_register, or auto_exec.");
        }
        if (!Arrays.asList("catalog", "auto_catalog", "auto_register").contains(action)
                && !(request.get("sample_id") instanceof String)) {
            throw new IllegalArgumentException("This action requires a string sample_id.");
        }
        return request;
    }

    private static String errorDetail(Exception error) {
        return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
    }

    private static String failure(String runId, Exception error, JSONObject result) {
        result.put("run_id", runId);
        result.put("status", "failed");
        result.put("error", errorDetail(error));
        return result.toJSONString();
    }

    private String runPlan(FlowEngine engine, Worker worker, JSONObject plan, String entry) throws Exception {
        JSONObject flow = plan.getJSONObject("flow");
        String id = flow.getString("id");
        if (REGISTRATIONS.incrementAndGet() > 256) {
            throw new IOException("Dynamic registry batch limit reached. Restart the isolated backend for a new batch.");
        }
        if (engine.getFlows().containsKey(id) || InitializerEnums.getFlowHolder(id) != null) {
            throw new IOException("Unexpected existing runtime flow ID");
        }
        Run run = new Run(worker, plan.getJSONArray("steps"));
        ACTIVE.set(run);
        try {
            engine.addFlow(flow.toJSONString());
            if (!engine.getFlows().containsKey(id) || InitializerEnums.getFlowHolder(id) == null) {
                throw new IOException("addFlow did not produce an executable holder");
            }
            worker.request("registered", id);
            for (Object item : plan.getJSONArray("literals")) {
                JSONObject literal = (JSONObject) item;
                engine.register(literal.getString("scope"), literal.getString("name"), literal.getString("value"));
            }
            String port = flow.getJSONArray("results").getJSONObject(0).getString("name");
            Object result = execute(engine, id, port, entry);
            if (run.position != run.steps.size() || !(result instanceof String)) {
                throw new IOException("Incomplete execution or missing terminal result");
            }
            return (String) worker.request("finish", result);
        } finally {
            ACTIVE.remove();
        }
    }

    private String registerDynamicFlow(FlowEngine engine, JSONObject flow) throws Exception {
        String id = flow.getString("id");
        if (REGISTRATIONS.incrementAndGet() > 256) {
            throw new IOException("Dynamic registry batch limit reached. Restart the isolated backend for a new batch.");
        }
        if (engine.getFlows().containsKey(id) || InitializerEnums.getFlowHolder(id) != null) {
            throw new IOException("Unexpected existing runtime flow ID: " + id);
        }
        engine.addFlow(flow.toJSONString());
        if (!engine.getFlows().containsKey(id) || InitializerEnums.getFlowHolder(id) == null) {
            throw new IOException("addFlow did not produce an executable holder for " + id);
        }
        return id;
    }

    private void clearRouteAScopes(String flowId) {
        FlowContextHolder.get().getScopeContextMap().keySet().removeIf(scope ->
                scope.equals(flowId)
                        || scope.startsWith("@course/ATOM_")
                        || scope.startsWith("@course/AUTO_SUB_")
                        || scope.startsWith("@course/AUTO_FLOW_"));
    }

    private String runGraphPlan(FlowEngine engine, Worker worker, String flowId, String entry) throws Exception {
        GraphRun graphRun = new GraphRun(worker);
        ACTIVE_GRAPH.set(graphRun);
        clearRouteAScopes(flowId);
        try {
            Object result = execute(engine, flowId, "result", entry);
            if (graphRun.stepCount == 0 || !(result instanceof String)) {
                throw new IOException("Incomplete graph execution or missing terminal result");
            }
            String finished = (String) worker.request("finish", result);
            JSONObject out = JSON.parseObject(finished);
            out.put("flow_id", flowId);
            out.put("step_count", graphRun.stepCount);
            out.put("skill_sequence", graphRun.skillSequence);
            return out.toJSONString();
        } finally {
            ACTIVE_GRAPH.remove();
            clearRouteAScopes(flowId);
        }
    }

    private Object execute(FlowEngine engine, String id, String port, String entry) throws Exception {
        Routes outer = ExecutorHolder.get().getRoutes();
        try {
            return engine.run(id).retrieveFlowResults(id).get(port);
        } finally {
            // Nested FlowHolders can leave several route frames on an exception.
            try {
                while (ExecutorHolder.get().getRoutes() != outer) {
                    Routes current = ExecutorHolder.get().getRoutes();
                    ExecutorHolder.recoverRoutes();
                    if (ExecutorHolder.get().getRoutes() == current) throw new IOException("Could not restore outer routes");
                }
            } finally {
                engine.setFlowScope(entry);
            }
        }
    }

    private static final class Seed {
        final String sample;
        final JSONObject plan;
        Seed(String sample, JSONObject plan) { this.sample = sample; this.plan = plan; }
    }

    @Flow("CD_EVIDENCE") public void evidence() throws IOException { emit("CD_EVIDENCE"); }
    @Flow("CD_SAMPLE") public void sample(String evidence, String table, String column) throws IOException {
        emit("CD_SAMPLE", evidence, table, column);
    }
    @Flow("CD_LOOKUP") public void lookup(String evidence, String table, String column, String term) throws IOException {
        emit("CD_LOOKUP", evidence, table, column, term);
    }
    @Flow("CD_SEMANTICS") public void semantics(String evidence) throws IOException { emit("CD_SEMANTICS", evidence); }
    @Flow("CD_GENERATE") public void generate() throws IOException { emit("CD_GENERATE"); }
    @Flow("CD_GENERATE_EVIDENCE") public void generateWithEvidence(String evidence) throws IOException {
        emit("CD_GENERATE_EVIDENCE", evidence);
    }
    @Flow("CD_EXECUTE") public void execute(String sql) throws IOException { emit("CD_EXECUTE", sql); }
    @Flow("CD_REVIEW") public void review(String result) throws IOException { emit("CD_REVIEW", result); }
    @Flow("CD_FINALIZE") public void finish(String decision) throws IOException { emit("CD_FINALIZE", decision); }

    @Flow("AT_INIT") public void atomInit() throws IOException { emitAtom("AT_INIT", "@course/ATOM_INIT"); }
    @Flow("AT_INTENT") public void atomIntent(String state) throws IOException { emitAtom("AT_INTENT", "@course/ATOM_INTENT", state); }
    @Flow("AT_SCHEMA_LINK") public void atomSchemaLink(String state) throws IOException { emitAtom("AT_SCHEMA_LINK", "@course/ATOM_SCHEMA_LINK", state); }
    @Flow("AT_LOOKUP") public void atomLookup(String state) throws IOException { emitAtom("AT_LOOKUP", "@course/ATOM_LOOKUP", state); }
    @Flow("AT_SAMPLE") public void atomSample(String state) throws IOException { emitAtom("AT_SAMPLE", "@course/ATOM_SAMPLE", state); }
    @Flow("AT_GROUND_CHECK") public void atomGroundCheck(String state) throws IOException {
        emitAtom("AT_GROUND_CHECK", "@course/ATOM_GROUND_CHECK", state);
    }
    @Flow("AT_SEMANTIC_ALIGN") public void atomSemanticAlign(String state) throws IOException {
        emitAtom("AT_SEMANTIC_ALIGN", "@course/ATOM_SEMANTIC_ALIGN", state);
    }
    @Flow("AT_GENERATE") public void atomGenerate(String state) throws IOException { emitAtom("AT_GENERATE", "@course/ATOM_GENERATE", state); }
    @Flow("AT_EXECUTE") public void atomExecute(String state) throws IOException { emitAtom("AT_EXECUTE", "@course/ATOM_EXECUTE", state); }
    @Flow("AT_DIAGNOSE") public void atomDiagnose(String state) throws IOException { emitAtom("AT_DIAGNOSE", "@course/ATOM_DIAGNOSE", state); }
    @Flow("AT_OUTPUT_CHECK") public void atomOutputCheck(String state) throws IOException { emitAtom("AT_OUTPUT_CHECK", "@course/ATOM_OUTPUT_CHECK", state); }
    @Flow("AT_REPAIR") public void atomRepair(String state) throws IOException { emitAtom("AT_REPAIR", "@course/ATOM_REPAIR", state); }
    @Flow("AT_EMIT") public void atomEmit(String state) throws IOException { emitAtom("AT_EMIT", "@course/ATOM_EMIT", state); }

    private void emitAtom(String reference, String flowScope, String... arguments) throws IOException {
        GraphRun run = ACTIVE_GRAPH.get();
        if (run == null) throw new IOException("Missing active Route A graph run");
        if (++run.stepCount > MAX_GRAPH_STEPS) {
            throw new IOException("Graph execution exceeded max step budget (" + MAX_GRAPH_STEPS + ")");
        }
        if (this.atomicResultTypes == null) atomicCatalog();
        JSONObject message = new JSONObject();
        message.put("reference", reference);
        message.put("flow_scope", flowScope);
        message.put("arguments", Arrays.asList(arguments));
        JSONObject outputs = (JSONObject) run.worker.request("atom_step", message);
        Map<String, TypeEnums> types = this.atomicResultTypes.get(reference);
        if (types == null || !outputs.keySet().equals(types.keySet())) {
            throw new IOException("Unexpected atom outputs for " + reference);
        }
        FlowEngine engine = FlowEngine.instance();
        for (Map.Entry<String, TypeEnums> port : types.entrySet()) {
            String name = port.getKey();
            Object raw = outputs.get(name);
            if (port.getValue() == TypeEnums.BOXED_INT) {
                if (!(raw instanceof Number)) {
                    throw new IOException("Missing Integer output " + name + " for " + reference);
                }
                engine.register(flowScope, name, ((Number) raw).intValue());
            } else {
                if (!(raw instanceof String)) {
                    throw new IOException("Missing String output " + name + " for " + reference);
                }
                engine.register(flowScope, name, (String) raw);
            }
        }
        run.skillSequence.add(flowScope);
    }

    private static final class GraphRun {
        final Worker worker;
        final List<String> skillSequence = new ArrayList<>();
        int stepCount;
        GraphRun(Worker worker) { this.worker = worker; }
    }

    private static void emit(String reference, String... arguments) throws IOException {
        Run run = ACTIVE.get();
        if (run == null || run.position >= run.steps.size()) throw new IOException("Missing active serial run");
        JSONObject step = run.steps.getJSONObject(run.position);
        JSONArray inputs = step.getJSONArray("params");
        if (!reference.equals(step.getString("reference")) || inputs.size() != arguments.length) {
            throw new IOException("Unexpected event in serial run: " + reference);
        }
        // Check the named scope directly, since retrieveVariable can fall back to defaultScope.
        for (int i = 0; i < inputs.size(); i++) {
            JSONObject port = inputs.getJSONObject(i);
            Map<String, Object> values = FlowContextHolder.get().getScopeParams(port.getString("scope"));
            if (values == null || arguments[i] == null || !arguments[i].equals(values.get(port.getString("name")))) {
                throw new IOException("Missing local value for port " + port.getString("name"));
            }
        }
        JSONObject message = new JSONObject();
        message.put("id", step.getString("id"));
        message.put("reference", reference);
        message.put("arguments", Arrays.asList(arguments));
        String value = (String) run.worker.request("step", message);
        JSONObject output = step.getJSONObject("output");
        FlowEngine.instance().register(output.getString("scope"), output.getString("name"), value);
        run.position++;
    }

    private static final class Run {
        final Worker worker;
        final JSONArray steps;
        int position;
        Run(Worker worker, JSONArray steps) { this.worker = worker; this.steps = steps; }
    }

    private static final class Worker implements AutoCloseable {
        final Process process;
        final BufferedReader output;
        final BufferedWriter input;
        final ScheduledFuture<?> deadline;

        Worker() throws IOException {
            Path backend = Paths.get("").toAbsolutePath();
            Path root = setting("root", "COURSE_DYNAMIC_ROOT", backend.resolveSibling("dr-spider-baseline"));
            Path script = requireFile(root.resolve("task2-rsi-data/experiment/course_dynamic/worker.py"), "COURSE_DYNAMIC_ROOT");
            Path python = requireFile(setting("python", "COURSE_DYNAMIC_PYTHON", root.resolve(".venv/Scripts/python.exe")),
                    "COURSE_DYNAMIC_PYTHON");
            Path index = requireFile(setting("index", "COURSE_DYNAMIC_INDEX", root.resolve("runs/course-dynamic/build/dataset/public-samples.json")),
                    "COURSE_DYNAMIC_INDEX (prepare the dataset with prepare_course_dynamic.py)");
            Path records = setting("records", "COURSE_DYNAMIC_RECORDS", backend.resolve("core-starter/target/task3-records"));
            Files.createDirectories(records);
            process = new ProcessBuilder(python.toString(), "-B", "-X", "utf8", script.toString(),
                    index.toString(), records.toString())
                    .directory(root.toFile()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
            output = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
            input = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
            deadline = TIMEOUT.schedule(process::destroyForcibly, 5, TimeUnit.MINUTES);
        }

        private static Path setting(String property, String environment, Path fallback) {
            String value = System.getProperty("course.dynamic." + property);
            if (value == null || value.trim().isEmpty()) value = System.getenv(environment);
            return (value == null || value.trim().isEmpty() ? fallback : Paths.get(value)).toAbsolutePath().normalize();
        }

        private static Path requireFile(Path path, String setting) throws IOException {
            if (!Files.isRegularFile(path)) {
                throw new IOException("Missing " + path + ". Check " + setting + ".");
            }
            return path;
        }

        Object request(String action, Object value) throws IOException {
            JSONObject message = new JSONObject();
            message.put("action", action);
            message.put("value", value);
            input.write(message.toJSONString());
            input.newLine();
            input.flush();
            String line = output.readLine();
            if (line == null) throw new IOException("Course worker exited or timed out");
            JSONObject reply = JSON.parseObject(line);
            if (reply.containsKey("error")) throw new IOException(reply.getString("stage") + ": " + reply.getString("error"));
            return reply.get("value");
        }

        @Override public void close() {
            deadline.cancel(false);
            process.destroy();
            try {
                if (!process.waitFor(2, TimeUnit.SECONDS)) process.destroyForcibly();
            } catch (InterruptedException error) {
                process.destroyForcibly();
                Thread.currentThread().interrupt();
            }
            try { input.close(); } catch (IOException ignored) { }
            try { output.close(); } catch (IOException ignored) { }
        }
    }
}
