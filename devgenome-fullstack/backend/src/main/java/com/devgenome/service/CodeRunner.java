package com.devgenome.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.*;

/** Runs Java and Python answers on a Judge0 sandbox. Candidate code never runs on this server. */
@Service
public class CodeRunner {

    private final ObjectMapper json;
    @Value("${devgenome.judge0.url:}") private String url;
    @Value("${devgenome.judge0.key:}") private String key;

    public CodeRunner(ObjectMapper json) {
        this.json = json;
    }

    public boolean enabled() {
        return !url.isBlank();
    }

    /** One output per test; a test that crashed or printed nothing yields null or an error string. */
    public List<JsonNode> run(String lang, String code, List<String> argsJson) throws Exception {
        boolean java = "java".equals(lang);
        StringBuilder program = new StringBuilder();
        if (java) {
            // Java requires imports first, so lift the candidate's above the test harness.
            StringBuilder rest = new StringBuilder();
            for (String line : code.split("\n")) (line.startsWith("import ") ? program : rest).append(line).append('\n');
            program.append("public class Main {\n")
                    .append("static String j(int v){return \"\"+v;}\n")
                    .append("static String j(String v){return v==null?\"null\":\"\\\"\"+v.replace(\"\\\\\",\"\\\\\\\\\").replace(\"\\\"\",\"\\\\\\\"\")+\"\\\"\";}\n")
                    .append("static String j(int[] v){return java.util.Arrays.toString(v).replace(\" \",\"\");}\n")
                    .append("static String j(int[][] v){return java.util.Arrays.deepToString(v).replace(\" \",\"\");}\n")
                    .append("public static void main(String[] a){\n");
            for (String raw : argsJson) {
                JsonNode args = json.readTree(raw);
                List<String> literals = new ArrayList<>();
                // "[[]]" is empty for both int[] and int[][]; the task's starter signature decides.
                for (JsonNode arg : args) literals.add(literal(arg, raw.startsWith("[[[") || (raw.equals("[[]]") && code.contains("int[][] solve"))));
                program.append("try{System.out.println(\"@@\"+j(Solution.solve(").append(String.join(",", literals))
                        .append(")));}catch(Throwable e){System.out.println(\"@@null\");}\n");
            }
            program.append("}}\n").append(rest);
        } else {
            program.append(code).append("\nimport json\nfor raw in [");
            for (String raw : argsJson) program.append(json.writeValueAsString(raw)).append(',');
            program.append("]:\n    try:\n        print('@@' + json.dumps(solve(*json.loads(raw))))\n")
                    .append("    except Exception:\n        print('@@null')\n");
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (!key.isBlank()) headers.set("X-Auth-Token", key);
        JsonNode result = new RestTemplate().postForObject(url + "/submissions?base64_encoded=false&wait=true",
                new HttpEntity<>(Map.of("source_code", program.toString(), "language_id", java ? 62 : 71), headers), JsonNode.class);
        if (result == null || result.path("status").path("id").asInt() < 3 || result.path("status").path("id").asInt() == 13) {
            throw new IllegalStateException("Code runner did not finish");
        }
        List<JsonNode> outputs = new ArrayList<>();
        for (String line : result.path("stdout").asText("").split("\n")) {
            if (line.startsWith("@@")) outputs.add(json.readTree(line.substring(2)));
        }
        return outputs;
    }

    private static String literal(JsonNode v, boolean nested) {
        if (!v.isArray()) return v.toString();
        boolean matrix = nested || (v.size() > 0 && v.get(0).isArray());
        List<String> items = new ArrayList<>();
        for (JsonNode item : v) items.add(matrix ? braces(item) : item.toString());
        return (matrix ? "new int[][]{" : "new int[]{") + String.join(",", items) + "}";
    }

    private static String braces(JsonNode row) {
        return row.toString().replace('[', '{').replace(']', '}');
    }
}
