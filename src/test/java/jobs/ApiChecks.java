package jobs;

import java.util.Map;

public class ApiChecks implements JobApi.Backend {
    String submitted;
    JobApi.Result result;

    public String enqueue(String text) {
        submitted = text;
        return "sample-id";
    }

    public JobApi.Result lookup(String id) {
        assert id.equals("sample-id");
        return result;
    }

    void check(Map<String, Object> event, int code, String body) {
        var response = JobApi.route(event, this);
        assert response.get("statusCode").equals(code) : response;
        if (body != null) assert response.get("body").equals(body) : response;
    }

    public static void main(String[] args) {
        var api = new ApiChecks();
        assert WordCount.count("\u00a0hello\u00a0world") == 2;
        assert WordCount.count("\u00a0") == 0;
        assert WordCount.characters("one two three") == 13;
        assert WordCount.characters("hi \ud83d\ude00") == 4;
        api.check(Map.of("httpMethod", "POST"), 400, null);
        for (String bad : new String[]{" ", "a\0b"}) {
            api.check(Map.of("httpMethod", "POST", "body",bad), 400, null);
        }
        api.check(Map.of("httpMethod", "POST", "body", "é".repeat(32769)), 413, null);
        api.check(Map.of("httpMethod", "POST", "body", "!", "isBase64Encoded", true), 400, null);
        assert api.submitted == null;
        api.check(Map.of("httpMethod", "POST", "body", "b25lIHR3bw==", "isBase64Encoded", true), 202, "sample-id");
        assert api.submitted.equals("one two");
        api.check(Map.of("httpMethod", "POST", "body", "one\ttwo\nثلاثة"), 202, "sample-id");
        Map<String, Object> get = Map.of("httpMethod", "GET", "pathParameters",Map.of("id", "sample-id"));
        api.check(get, 404, "No result yet");
        api.result = new JobApi.Result(WordCount.count(api.submitted), WordCount.characters(api.submitted));
        api.check(get, 200, "DONE words=3 chars=13");
        api.result = new JobApi.Result(3, null);
        api.check(get, 200, "DONE words=3");
        System.out.println("API checks passed");
    }
}
