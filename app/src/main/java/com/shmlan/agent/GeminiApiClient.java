package com.shmlan.agent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Direct Gemini API client. It never launches or automates the Gemini consumer app. */
public final class GeminiApiClient {
    public interface Callback {
        void onSuccess(JSONObject action);
        void onError(String message);
    }

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final String ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/interactions";
    private static final String MODEL = "gemini-3.8-flash";

    private GeminiApiClient() { }

    public static String defaultModel() { return MODEL; }

    public static void requestPlan(
            String apiKey,
            String task,
            String lastResult,
            String screenText,
            String screenshotBase64,
            Callback callback) {

        EXECUTOR.execute(() -> {
            HttpURLConnection connection = null;
            try {
                JSONObject body = new JSONObject();
                body.put("model", MODEL);

                String prompt =
                        "You are AL ZAEEM AI, an Android visual task agent. Decide the next single safe action for the user's task. " +
                        "The Android accessibility service performs actions and reports what actually happened. Never claim an action succeeded unless the latest screen proves it. " +
                        "TASK: " + task + "\n" +
                        "LAST EXECUTION REPORT: " + (lastResult == null ? "This is the first step." : lastResult) + "\n" +
                        "ACCESSIBILITY SCREEN TEXT:\n" + (screenText == null ? "" : screenText) + "\n\n" +
                        "Return exactly one JSON object. type must be action, done, or ask_user. " +
                        "For action, choose exactly one action from: open_app, open_url, tap_text, tap_screen, type_text, scroll_down, scroll_up, back, home, read_screen, wait. " +
                        "Use tap_text when a visible label identifies the control. Use tap_screen only when necessary; x and y are normalized integers from 0 to 1000 relative to the screen. " +
                        "Use type_text only for ordinary non-secret text in the currently focused field. Never enter passwords, OTPs, recovery codes, payment details, or biometric data. " +
                        "Do not bypass CAPTCHA, MFA, app security, Android permission prompts, or access restrictions. Ask the user to handle these. " +
                        "Set requires_confirmation=true before sending/posting/sharing, deleting, purchasing, paying, transferring money, submitting legally binding forms, or other irreversible/high-impact actions. " +
                        "If the user must choose an account or provide a secret, return ask_user. " +
                        "If the screen is ambiguous, read_screen or wait rather than guessing. Do not repeat an action whose result is already visible. " +
                        "Fields: type(string), action(string), target(string), text(string), x(integer), y(integer), requires_confirmation(boolean), reason(string), summary(string).";

                JSONArray input = new JSONArray();
                input.put(new JSONObject().put("type", "text").put("text", prompt));
                if (screenshotBase64 != null && !screenshotBase64.isEmpty()) {
                    input.put(new JSONObject()
                            .put("type", "image")
                            .put("data", screenshotBase64)
                            .put("mime_type", "image/jpeg"));
                }
                body.put("input", input);

                JSONObject schemaProperties = new JSONObject();
                schemaProperties.put("type", new JSONObject()
                        .put("type", "string")
                        .put("enum", new JSONArray().put("action").put("done").put("ask_user")));
                schemaProperties.put("action", new JSONObject().put("type", "string"));
                schemaProperties.put("target", new JSONObject().put("type", "string"));
                schemaProperties.put("text", new JSONObject().put("type", "string"));
                schemaProperties.put("x", new JSONObject().put("type", "integer"));
                schemaProperties.put("y", new JSONObject().put("type", "integer"));
                schemaProperties.put("requires_confirmation", new JSONObject().put("type", "boolean"));
                schemaProperties.put("reason", new JSONObject().put("type", "string"));
                schemaProperties.put("summary", new JSONObject().put("type", "string"));

                JSONObject schema = new JSONObject()
                        .put("type", "object")
                        .put("properties", schemaProperties)
                        .put("required", new JSONArray().put("type").put("summary"));
                body.put("response_format", new JSONObject()
                        .put("type", "text")
                        .put("mime_type", "application/json")
                        .put("schema", schema));

                URL url = new URL(ENDPOINT);
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(25000);
                connection.setReadTimeout(65000);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                connection.setRequestProperty("x-goog-api-key", apiKey);
                connection.setRequestProperty("Api-Revision", "2026-05-20");

                byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(payload);
                }

                int status = connection.getResponseCode();
                InputStream stream = status >= 200 && status < 300
                        ? connection.getInputStream() : connection.getErrorStream();
                String responseText = readAll(stream);
                if (status < 200 || status >= 300) {
                    callback.onError("Gemini API HTTP " + status + ": " + shorten(responseText, 900));
                    return;
                }

                JSONObject response = new JSONObject(responseText);
                String modelText = extractText(response);
                if (modelText == null || modelText.trim().isEmpty()) {
                    callback.onError("Gemini returned no action text.");
                    return;
                }
                JSONObject action = new JSONObject(stripJsonFence(modelText));
                callback.onSuccess(action);
            } catch (Exception e) {
                callback.onError("Gemini connection/response error: " + e.getClass().getSimpleName()
                        + (e.getMessage() == null ? "" : " — " + e.getMessage()));
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private static String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        StringBuilder out = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) out.append(line);
        }
        return out.toString();
    }

    private static String extractText(JSONObject response) {
        String direct = response.optString("output_text", "");
        if (!direct.isEmpty()) return direct;
        JSONArray steps = response.optJSONArray("steps");
        if (steps != null) {
            for (int i = steps.length() - 1; i >= 0; i--) {
                JSONObject step = steps.optJSONObject(i);
                if (step == null || !"model_output".equals(step.optString("type"))) continue;
                JSONArray content = step.optJSONArray("content");
                if (content == null) continue;
                for (int j = 0; j < content.length(); j++) {
                    JSONObject part = content.optJSONObject(j);
                    if (part != null && "text".equals(part.optString("type"))) {
                        String text = part.optString("text", "");
                        if (!text.isEmpty()) return text;
                    }
                }
            }
        }
        return "";
    }

    private static String stripJsonFence(String value) {
        String s = value.trim();
        if (s.startsWith("```")) {
            int firstNewline = s.indexOf('\n');
            if (firstNewline >= 0) s = s.substring(firstNewline + 1);
            int lastFence = s.lastIndexOf("```");
            if (lastFence >= 0) s = s.substring(0, lastFence);
        }
        int start = s.indexOf('{');
        int end = s.lastIndexOf('}');
        if (start >= 0 && end > start) s = s.substring(start, end + 1);
        return s.trim();
    }

    private static String shorten(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }
}
