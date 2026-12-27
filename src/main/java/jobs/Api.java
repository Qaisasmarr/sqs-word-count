package jobs;

import java.util.Map;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

public class Api implements JobApi.Backend {
    private final SqsClient queue = SqsClient.create();
    private final DynamoDbClient db = DynamoDbClient.create();

    public Map<String, Object> handle(Map<String, Object> event) {
        return JobApi.route(event, this);
    }

    public String enqueue(String text) {
        return queue.sendMessage(r -> r.queueUrl(System.getenv("QUEUE_URL"))
                .messageBody(text)).messageId();
    }

    public JobApi.Result lookup(String id) {
        var item = db.getItem(r -> r.tableName(System.getenv("TABLE"))
                .key(Map.of("jobId", AttributeValue.fromS(id))).consistentRead(true)).item();
        if (item.isEmpty()) return null;
        var chars = item.get("chars");
        return new JobApi.Result(Integer.parseInt(item.get("words").n()),
                chars == null ? null : Integer.valueOf(chars.n()));
    }
}
