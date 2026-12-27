package jobs;

import java.util.List;
import java.util.Map;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;

public class Worker {
    private final DynamoDbClient db;
    private final String table;

    public Worker() {
        this(DynamoDbClient.create(), System.getenv("TABLE"));
    }

    Worker(DynamoDbClient db, String table) {
        this.db = db;
        this.table = table;
    }

    public void handle(Map<String, List<Map<String, Object>>> event) {
        for (var record : event.get("Records")) {
            String id = (String) record.get("messageId");
            String text = (String) record.get("body");
            save(id, WordCount.count(text), WordCount.characters(text));
        }
    }

    private void save(String id, int words, int chars) {
        var request = PutItemRequest.builder()
                .tableName(table)
                .item(Map.of("jobId", AttributeValue.fromS(id),
                             "words", AttributeValue.fromN(Integer.toString(words)),
                             "chars", AttributeValue.fromN(Integer.toString(chars))))
                .conditionExpression("attribute_not_exists(jobId)")
                .build();
        try {
            db.putItem(request);
        } catch (ConditionalCheckFailedException duplicate) {
            // A previous delivery already wrote this result.
            System.out.println("Already processed " + id);
        }
    }
}
