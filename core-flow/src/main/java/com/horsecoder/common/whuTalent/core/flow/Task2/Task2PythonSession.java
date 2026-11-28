package com.horsecoder.common.whuTalent.core.flow.Task2;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class Task2PythonSession implements AutoCloseable {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final ConcurrentMap<String, Task2PythonSession> ACTIVE = new ConcurrentHashMap<>();
    private static final ScheduledThreadPoolExecutor TIMEOUT = new ScheduledThreadPoolExecutor(1, task -> {
        Thread thread = new Thread(task, "task2-python-timeout");
        thread.setDaemon(true);
        return thread;
    });
    static { TIMEOUT.setRemoveOnCancelPolicy(true); }

    private final Process process;
    private final BufferedReader output;
    private final BufferedWriter input;
    private final ScheduledFuture<?> deadline;
    private final JsonNode flow;
    private String runId;

    private Task2PythonSession(Process process, JsonNode flow) {
        this.process = process;
        this.flow = flow;
        output = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        input = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        deadline = TIMEOUT.schedule(process::destroyForcibly, 8, TimeUnit.MINUTES);
    }

    public static Task2PythonSession start(String structure) throws IOException {
        JsonNode view = JSON.readTree(structure);
        String caseId = view.path("id").asText();
        if (!caseId.matches("case(?:[1-9]|10)")) throw new IllegalArgumentException("请选择十题验收中的案例。");
        JsonNode flow;
        try (InputStream file = Task2PythonSession.class.getResourceAsStream("/flow/Task2/Cases/" + caseId + ".json")) {
            if (file == null) throw new IOException("未找到案例编排 " + caseId);
            flow = JSON.readTree(file);
        }
        String analysisSetting = System.getenv("TASK2_ANALYSIS_ROOT");
        Path root = Paths.get(System.getProperty("task2.analysis.root",
                analysisSetting == null ? "../dr-spider-baseline" : analysisSetting)).toAbsolutePath().normalize();
        Path script = root.resolve("task2-rsi-data/experiment/stdio_canvas.py");
        String configuredPython = System.getenv("TASK2_PYTHON");
        Path python = configuredPython == null ? root.resolve(".venv/Scripts/python.exe") : Paths.get(configuredPython).toAbsolutePath();
        if (!Files.isRegularFile(script) || !Files.isRegularFile(python)) {
            throw new IOException("请准备分析仓库、Python 环境并核对 TASK2_ANALYSIS_ROOT 和 TASK2_PYTHON。");
        }
        Process process = new ProcessBuilder(python.toString(), "-B", "-X", "utf8", script.toString())
                .directory(root.toFile()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        Task2PythonSession session = new Task2PythonSession(process, flow);
        try {
            ObjectNode request = JSON.createObjectNode().put("acceptance_case", caseId)
                    .put("sample_id", view.path("sample_id").asText());
            request.set("graph", graph(view));
            JsonNode initialized = session.request("begin", request);
            session.runId = initialized.path("run_id").asText();
            session.verifySequence(initialized);
            ACTIVE.put(session.runId, session);
            return session;
        } catch (IOException | RuntimeException error) {
            session.close();
            throw error;
        }
    }

    private static ObjectNode graph(JsonNode view) {
        ObjectNode graph = JSON.createObjectNode();
        ArrayNode nodes = graph.putArray("nodes");
        for (JsonNode element : view.path("elements")) {
            JsonNode detail = element.path("pendant").path("data").path("detail");
            ObjectNode node = nodes.addObject().put("id", element.path("id").asText())
                    .put("kind", detail.path("kind").asText());
            if (detail.has("hint")) node.set("hint", detail.get("hint"));
            if (detail.has("probe")) node.set("probe", detail.get("probe"));
        }
        ArrayNode links = graph.putArray("links");
        for (JsonNode link : view.path("links")) {
            links.addObject().put("source", link.path("fromElementId").asText())
                    .put("target", link.path("toElementId").asText());
        }
        return graph;
    }

    private void verifySequence(JsonNode initialized) {
        JsonNode sequence = initialized.path("sequence");
        JsonNode kinds = initialized.path("kinds");
        JsonNode nodes = flow.path("nodes");
        if (nodes.size() != sequence.size() + 1) throw new IllegalArgumentException("画布节点数与案例编排不一致。");
        for (int i = 0; i < sequence.size(); i++) {
            if (!sequence.get(i).asText().equals(nodes.get(i).path("id").asText())
                    || !nodes.get(i).path("reference").asText().endsWith("/TASK2_ATOM_" + kinds.get(i).asText().toUpperCase(Locale.ROOT))) {
                throw new IllegalArgumentException("画布节点与案例编排不一致。");
            }
        }
    }

    public String runId() { return runId; }
    public String flowId() { return flow.path("id").asText(); }

    private synchronized JsonNode request(String action, ObjectNode body) throws IOException {
        ObjectNode message = JSON.createObjectNode().put("action", action);
        message.set("body", body);
        input.write(JSON.writeValueAsString(message));
        input.newLine();
        input.flush();
        String line = output.readLine();
        if (line == null) throw new IOException("Python 节点进程结束或达到执行时间上限。");
        JsonNode reply = JSON.readTree(line);
        if (reply.has("error")) throw new IOException(reply.get("error").asText());
        return reply.get("result");
    }

    private static Task2PythonSession active(String id) {
        Task2PythonSession session = ACTIVE.get(id);
        if (session == null) throw new IllegalStateException("找不到该案例的运行上下文。");
        return session;
    }

    static String step(String id, String kind) throws IOException {
        return active(id).request("step", JSON.createObjectNode().put("run_id", id).put("kind", kind))
                .path("output").toString();
    }

    static String finish(String id) throws IOException {
        Task2PythonSession session = active(id);
        ObjectNode result = (ObjectNode) session.request("finish", JSON.createObjectNode().put("run_id", id));
        result.put("course_flow_id", session.flowId());
        result.set("course_flow", session.flow);
        return result.toString();
    }

    @Override
    public void close() {
        if (runId != null) ACTIVE.remove(runId, this);
        deadline.cancel(false);
        process.destroyForcibly();
        try { input.close(); } catch (IOException ignored) { }
        try { output.close(); } catch (IOException ignored) { }
    }
}
