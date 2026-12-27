package jobs;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;
import software.amazon.awssdk.services.dynamodb.model.PutItemResponse;

class WorkerTest {
    private final DynamoDbClient db = mock(DynamoDbClient.class);
    private final Worker worker = new Worker(db, "results");
    private final Map<String, List<Map<String, Object>>> event = Map.of(
            "Records", List.of(Map.of("messageId", "a42", "body", "one two three")));

    @Test
    void repeatedDeliveryKeepsTheFirstResult() {
        when(db.putItem(any(PutItemRequest.class)))
                .thenReturn(PutItemResponse.builder().build())
                .thenThrow(ConditionalCheckFailedException.builder().build());

        worker.handle(event);
        assertDoesNotThrow(() -> worker.handle(event));

        var writes = ArgumentCaptor.forClass(PutItemRequest.class);
        verify(db, times(2)).putItem(writes.capture());
        for (var write : writes.getAllValues()) {
            assertEquals("results", write.tableName());
            assertEquals("a42", write.item().get("jobId").s());
            assertEquals("3", write.item().get("words").n());
            assertEquals("13", write.item().get("chars").n());
            assertEquals("attribute_not_exists(jobId)", write.conditionExpression());
        }
    }

    @Test
    void otherErrorsReachLambdaForRetry() {
        var failure = new RuntimeException("write timed out");
        when(db.putItem(any(PutItemRequest.class))).thenThrow(failure);
        assertSame(failure, assertThrows(RuntimeException.class, () -> worker.handle(event)));
    }
}
