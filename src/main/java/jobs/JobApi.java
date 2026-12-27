package jobs;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

public class JobApi {
    /** chars is null for rows saved before character counts were added. */
    record Result(int words, Integer chars) {
        String text() {
            return "DONE words=" + words + (chars == null ? "" : " chars=" + chars);
        }
    }

    interface Backend {
        String enqueue(String text);
        Result lookup(String id);
    }

    static Map<String, Object> reply(int status, String body) {
        return Map.of("statusCode", status, "body", body,
                "headers", Map.of("Content-Type", "text/plain; charset=utf-8", "Cache-Control", "no-store"));
    }

    static Map<String, Object> route(Map<String, Object> event, Backend backend) {
        if ("POST".equals(event.get("httpMethod"))) {
            if (!(event.get("body") instanceof String text)) return reply(400, "Missing text");
            if (Boolean.TRUE.equals(event.get("isBase64Encoded"))) {
                try {
                    text = new String(Base64.getDecoder().decode(text), StandardCharsets.UTF_8);
                } catch (IllegalArgumentException invalid) {
                    return reply(400, "Invalid base64");
                }
            }
            if (text.getBytes(StandardCharsets.UTF_8).length > 65536) return reply(413, "Limit is 64 KiB");
            if (!WordCount.hasWord(text) || !text.codePoints().allMatch(JobApi::allowed)) {
                return reply(400, "Provide nonblank text without unsupported control characters");
            }
            return reply(202, backend.enqueue(text));
        }
        if ("GET".equals(event.get("httpMethod"))
                && event.get("pathParameters") instanceof Map<?, ?> params
                && params.get("id") instanceof String id) {
            Result result = backend.lookup(id);
            return result == null ? reply(404, "No result yet") : reply(200, result.text());
        }
        return reply(404, "Unknown route");
    }

    private static boolean allowed(int c) {
        return c == 9 || c == 10 || c == 13 || (c >= 32 && c <= 0xd7ff)
                || (c >= 0xe000 && c <= 0xfffd) || c >= 0x10000;
    }
}
