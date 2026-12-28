package jobs;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

public class ApiChecks implements JobApi.Backend {
    String submitted;
    String lookedUp;
    int enqueueCalls;
    int lookupCalls;
    JobApi.Result result;

    public String enqueue(String text) {
        enqueueCalls++;
        submitted = text;
        return "sample-id";
    }

    public JobApi.Result lookup(String id) {
        lookupCalls++;
        lookedUp = id;
        return result;
    }

    void check(Map<String, Object> event, int code, String body) {
        var response = JobApi.route(event, this);
        assert response.get("statusCode").equals(code) : response;
        if (body != null) assert response.get("body").equals(body) : response;
    }

    static Map<String, Object> encodedPost(byte[] bytes) {
        return Map.of("httpMethod", "POST", "body", Base64.getEncoder().encodeToString(bytes),
                "isBase64Encoded", true);
    }

    static Map<String, Object> get(String id) {
        return Map.of("httpMethod", "GET", "pathParameters", Map.of("id", id));
    }

    public static void main(String[] args) {
        var api = new ApiChecks();
        api.check(Map.of("httpMethod", "POST"), 400, "Missing text");
        api.check(Map.of("httpMethod", "POST", "body", 42), 400, "Missing text");
        String invalidText = "Provide nonblank text without unsupported control characters";
        for (String bad : new String[]{"", " ", "\u00a0\u2003\t", "a\0b", "\ud800"}) {
            api.check(Map.of("httpMethod", "POST", "body", bad), 400, invalidText);
        }
        api.check(encodedPost(new byte[0]), 400, invalidText);
        api.check(encodedPost("\u00a0\t".getBytes(StandardCharsets.UTF_8)), 400, invalidText);
        api.check(Map.of("httpMethod", "POST", "body", "é".repeat(32769)), 413, null);
        api.check(Map.of("httpMethod", "POST", "body", "!", "isBase64Encoded", true), 400, null);
        // Valid base64, but invalid UTF-8: the decoder must not insert replacement characters.
        api.check(encodedPost(new byte[]{(byte) 0xc3, 0x28}), 400, "Invalid UTF-8");
        api.check(encodedPost(new byte[]{(byte) 0xf0, (byte) 0x9f}), 400, "Invalid UTF-8");
        assert api.submitted == null;
        assert api.enqueueCalls == 0;

        String boundary = "é".repeat(32768);
        api.check(encodedPost((boundary + "é").getBytes(StandardCharsets.UTF_8)), 413, "Limit is 64 KiB");
        assert api.enqueueCalls == 0;
        api.check(Map.of("httpMethod", "POST", "body", boundary), 202, "sample-id");
        assert api.submitted.equals(boundary);
        api.check(encodedPost(boundary.getBytes(StandardCharsets.UTF_8)), 202, "sample-id");
        assert api.submitted.equals(boundary);
        String unicode = "hi \ud83d\ude00 \ufffd";
        api.check(encodedPost(unicode.getBytes(StandardCharsets.UTF_8)), 202, "sample-id");
        assert api.submitted.equals(unicode);
        api.check(Map.of("httpMethod", "POST", "body", "b25lIHR3bw==", "isBase64Encoded", true), 202, "sample-id");
        assert api.submitted.equals("one two");
        api.check(Map.of("httpMethod", "POST", "body", "one\ttwo\nثلاثة"), 202, "sample-id");
        api.check(Map.of("httpMethod", "DELETE"), 404, "Unknown route");
        api.check(Map.of("httpMethod", "GET"), 404, "Unknown route");
        api.check(Map.of("httpMethod", "GET", "pathParameters", Map.of("id", 42)), 404, "Unknown route");
        for (String badId : new String[]{"", " ", "\u00a0", "é".repeat(1025), "a\0b", "\ud800"}) {
            api.check(get(badId), 400, "Invalid job ID");
        }
        assert api.lookupCalls == 0;

        String maxId = "é".repeat(1024);
        api.check(get(maxId), 404, "No result yet");
        assert api.lookedUp.equals(maxId);
        Map<String, Object> get = get("sample-id");
        api.check(get, 404, "No result yet");
        assert api.lookedUp.equals("sample-id");
        api.result = new JobApi.Result(WordCount.count(api.submitted), WordCount.characters(api.submitted));
        api.check(get, 200, "DONE words=3 chars=13");
        api.result = new JobApi.Result(3, null);
        api.check(get, 200, "DONE words=3");
        System.out.println("API checks passed");
    }
}
