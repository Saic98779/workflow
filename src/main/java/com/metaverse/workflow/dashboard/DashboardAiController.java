package com.metaverse.workflow.dashboard;

/*
 * AI chart endpoint for the RAMP dashboard ("AI insights" tab).
 *
 *   POST /dashboard/ai/chart   body: { "query": "...", "context": { ...field names and allowed values... } }
 *   -> WorkflowResponse { status: 200, message: "AI chart spec", data: <ChartSpec> }
 *
 * The OpenAI key stays on the server (property openai.api-key); the browser never sees it.
 * The model only receives the question and the field names/values, never program records, and only returns a
 * chart spec. The Angular app validates the spec and aggregates its own data (see ai-chart.models.ts).
 *
 * Setup (application.properties maps these env vars to openai.api-key / openai.model):
 *   export OPENAI_API_KEY=sk-...           (required)
 *   export OPENAI_MODEL=gpt-4o-mini        (optional; any model that supports Structured Outputs)
 *
 *   POST /dashboard/ai/speech  body: { "text": "..." }  -> audio/mpeg (the answer read aloud)
 * Uses OpenAI text-to-speech with a natural female voice, so the browser never needs the key either.
 * The browser sends the narration in sentence chunks; generated audio is cached in memory (LRU) so a repeated
 * answer, from any user, plays without another OpenAI call.
 * Optional: OPENAI_TTS_MODEL (default gpt-4o-mini-tts), OPENAI_TTS_VOICE (default coral; also nova, shimmer, sage).
 * Uses only the JDK HttpClient and Jackson (already on a Spring Boot classpath), so no new dependencies.
 * Keep this endpoint behind the same authentication as the other /dashboard endpoints.
 */

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.metaverse.workflow.common.response.WorkflowResponse;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/dashboard/ai")
public class DashboardAiController {

    private static final Logger log = LogManager.getLogger(DashboardAiController.class);
    private static final String OPENAI_URL = "https://api.openai.com/v1/chat/completions";
    private static final int MAX_QUERY_CHARS = 500;
    private static final int MAX_CONTEXT_CHARS = 120_000;
    private static final String OPENAI_SPEECH_URL = "https://api.openai.com/v1/audio/speech";
    private static final int MAX_SPEECH_CHARS = 4000;
    private static final int SPEECH_CACHE_ENTRIES = 300;
    private static final String SPEECH_INSTRUCTIONS = """
        Voice: a warm, confident woman presenting a government programme review, with a light Indian English accent.
        Tone: professional, clear and engaging, like a news anchor briefing senior officials; never flat or robotic.
        Pacing: measured, with natural pauses between sentences; slow down slightly for numbers and agency names.
        Pronunciation: read "crore" and "lakh" the Indian way; read percentages and rupee amounts in full.
        """;

    private static final String SYSTEM_PROMPT = """
        You turn a user's question about the RAMP (MSME programs) dashboard into a chart specification.
        You never invent numbers: you only choose what to aggregate; the application computes the values.

        The user message contains a JSON "context" describing the available datasets:
          - each dataset has "dimensions" (field -> label and the exact allowed values) and "metrics" (field -> label);
          - "today" is the current date and "monthRange" the months present in the data (yyyy-MM).

        Rules:
          - dataset: "programs" for programs, activities, districts, statuses, months, participants per program or expenditure;
            "participants" for demographics (gender, social category, disability, organization type, aspirants).
          - metric must be one of that dataset's metric fields. groupBy / seriesBy must be dimension fields of that dataset or null.
          - filters: only dimension fields of that dataset, and values copied exactly from the allowed values.
            "Women" means gender = Female. Use filters rather than groupBy when the user restricts to specific values.
          - Time: only the programs dataset has months. For trends use groupBy "month" and chart "line".
            Turn phrases like "in 2025" or "last 6 months" into monthFrom / monthTo (yyyy-MM, using "today"), else null.
          - chart: "bar" (default for comparisons), "horizontalBar" (many or long labels, rankings), "stackedBar" (when seriesBy is set),
            "line" (over months), "pie" (share of a whole, at most ~10 slices), "kpi" (a single total, groupBy null),
            "table" (when the user asks for a table or list).
          - sort: "valueDesc" for rankings/top N (set limit), "labelAsc" for alphabetical, otherwise "valueDesc". limit null unless asked or > 25 categories.
          - title: short chart title. explanation: one sentence on what is shown, including any assumption you made.
          - If the question cannot be answered from these datasets, set chart "unsupported" and explain why in explanation
            (fill other fields with any valid placeholder: dataset "programs", metric "programs", the rest null/empty).
        """;

    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    /** Generated speech by model, voice and text; least recently used entries are dropped first. */
    private final Map<String, byte[]> speechCache = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, byte[]> eldest) {
            return size() > SPEECH_CACHE_ENTRIES;
        }
    };

    @Value("${openai.api-key:}")
    private String apiKey;

    @Value("${openai.model:gpt-4o-mini}")
    private String model;

    @Value("${openai.tts-model:gpt-4o-mini-tts}")
    private String speechModel;

    @Value("${openai.tts-voice:coral}")
    private String speechVoice;

    @PostMapping("/speech")
    public ResponseEntity<?> speech(@RequestBody Map<String, Object> body) {
        if (apiKey == null || apiKey.isBlank()) {
            return error(HttpStatus.SERVICE_UNAVAILABLE, "AI is not configured on the server (OPENAI_API_KEY is missing).");
        }
        Object rawText = body == null ? null : body.get("text");
        String text = rawText == null ? "" : rawText.toString().trim();
        if (text.isEmpty()) return error(HttpStatus.BAD_REQUEST, "Nothing to read aloud.");
        if (text.length() > MAX_SPEECH_CHARS) text = text.substring(0, MAX_SPEECH_CHARS);

        String cacheKey = speechModel + '|' + speechVoice + '|' + text;
        byte[] cached;
        synchronized (speechCache) { cached = speechCache.get(cacheKey); }
        if (cached != null) return audio(cached);

        try {
            ObjectNode request = mapper.createObjectNode();
            request.put("model", speechModel);
            request.put("voice", speechVoice);
            request.put("input", text);
            request.put("instructions", SPEECH_INSTRUCTIONS);
            request.put("response_format", "mp3");

            HttpRequest httpRequest = HttpRequest.newBuilder(URI.create(OPENAI_SPEECH_URL))
                .timeout(Duration.ofSeconds(60))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(request)))
                .build();
            HttpResponse<byte[]> response = http.send(httpRequest, HttpResponse.BodyHandlers.ofByteArray());

            if (response.statusCode() != 200) {
                log.warn("OpenAI speech returned {}: {}", response.statusCode(), new String(response.body()));
                return error(HttpStatus.BAD_GATEWAY, "The voice service returned an error (" + response.statusCode() + ").");
            }
            synchronized (speechCache) { speechCache.put(cacheKey, response.body()); }
            return audio(response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return error(HttpStatus.GATEWAY_TIMEOUT, "The voice request was interrupted.");
        } catch (Exception e) {
            log.error("AI speech request failed", e);
            return error(HttpStatus.BAD_GATEWAY, "Could not reach the voice service.");
        }
    }

    @PostMapping("/chart")
    public ResponseEntity<WorkflowResponse> chart(@RequestBody Map<String, Object> body) {
        if (apiKey == null || apiKey.isBlank()) {
            return error(HttpStatus.SERVICE_UNAVAILABLE, "AI is not configured on the server (OPENAI_API_KEY is missing).");
        }
        Object rawQuery = body == null ? null : body.get("query");
        String query = rawQuery == null ? "" : rawQuery.toString().trim();
        if (query.isEmpty()) return error(HttpStatus.BAD_REQUEST, "Please type a question.");
        if (query.length() > MAX_QUERY_CHARS) return error(HttpStatus.BAD_REQUEST, "The question is too long (max " + MAX_QUERY_CHARS + " characters).");

        try {
            String context = mapper.writeValueAsString(body.get("context"));
            if (context.length() > MAX_CONTEXT_CHARS) return error(HttpStatus.BAD_REQUEST, "Too much context data for the AI request.");

            ObjectNode request = mapper.createObjectNode();
            request.put("model", model);
            request.put("temperature", 0);
            ArrayNode messages = request.putArray("messages");
            messages.addObject().put("role", "system").put("content", SYSTEM_PROMPT);
            messages.addObject().put("role", "user").put("content", "Context:\n" + context + "\n\nQuestion: " + query);
            ObjectNode format = request.putObject("response_format");
            format.put("type", "json_schema");
            ObjectNode jsonSchema = format.putObject("json_schema");
            jsonSchema.put("name", "chart_spec");
            jsonSchema.put("strict", true);
            jsonSchema.set("schema", chartSpecSchema());

            HttpRequest httpRequest = HttpRequest.newBuilder(URI.create(OPENAI_URL))
                .timeout(Duration.ofSeconds(45))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(request)))
                .build();
            HttpResponse<String> response = http.send(httpRequest, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                log.warn("OpenAI returned {}: {}", response.statusCode(), response.body());
                String message = response.statusCode() == 429
                    ? "The AI service is busy or out of quota. Please try again shortly."
                    : "The AI service returned an error (" + response.statusCode() + ").";
                return error(HttpStatus.BAD_GATEWAY, message);
            }

            JsonNode messageNode = mapper.readTree(response.body()).path("choices").path(0).path("message");
            if (messageNode.hasNonNull("refusal")) return error(HttpStatus.UNPROCESSABLE_ENTITY, messageNode.get("refusal").asText());
            JsonNode spec = mapper.readTree(messageNode.path("content").asText("{}"));

            log.info("AI chart query=\"{}\" -> chart={}", query, spec.path("chart").asText());
            return ResponseEntity.ok(WorkflowResponse.success("AI chart spec", spec));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return error(HttpStatus.GATEWAY_TIMEOUT, "The AI request was interrupted.");
        } catch (Exception e) {
            log.error("AI chart request failed", e);
            return error(HttpStatus.BAD_GATEWAY, "Could not reach the AI service.");
        }
    }

    /** JSON schema for Structured Outputs (strict: every property required, nullable via ["type","null"]). */
    private ObjectNode chartSpecSchema() {
        ObjectNode schema = mapper.createObjectNode();
        schema.put("type", "object");
        schema.put("additionalProperties", false);
        ObjectNode p = schema.putObject("properties");
        p.putObject("title").put("type", "string");
        p.putObject("explanation").put("type", "string");
        enumProp(p, "dataset", List.of("programs", "participants"));
        enumProp(p, "chart", List.of("bar", "horizontalBar", "stackedBar", "line", "pie", "kpi", "table", "unsupported"));
        nullableString(p, "groupBy");
        nullableString(p, "seriesBy");
        p.putObject("metric").put("type", "string");
        ObjectNode filters = p.putObject("filters");
        filters.put("type", "array");
        ObjectNode filter = filters.putObject("items");
        filter.put("type", "object");
        filter.put("additionalProperties", false);
        ObjectNode fp = filter.putObject("properties");
        fp.putObject("field").put("type", "string");
        ObjectNode values = fp.putObject("values");
        values.put("type", "array");
        values.putObject("items").put("type", "string");
        filter.putArray("required").add("field").add("values");
        nullableString(p, "monthFrom");
        nullableString(p, "monthTo");
        enumProp(p, "sort", List.of("valueDesc", "valueAsc", "labelAsc"));
        ArrayNode limitType = p.putObject("limit").putArray("type");
        limitType.add("integer").add("null");
        ArrayNode required = schema.putArray("required");
        p.fieldNames().forEachRemaining(required::add);
        return schema;
    }

    private void enumProp(ObjectNode props, String name, List<String> values) {
        ObjectNode node = props.putObject(name);
        node.put("type", "string");
        ArrayNode e = node.putArray("enum");
        values.forEach(e::add);
    }

    private void nullableString(ObjectNode props, String name) {
        props.putObject(name).putArray("type").add("string").add("null");
    }

    private static ResponseEntity<byte[]> audio(byte[] mp3) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("audio/mpeg")).body(mp3);
    }

    private static ResponseEntity<WorkflowResponse> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(WorkflowResponse.builder().status(status.value()).message(message).build());
    }
}
