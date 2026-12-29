# SQS word and character counter

What happens if a worker saves a result and crashes before SQS knows it finished?

This Java 21 project counts words and characters as a small job you can check by hand. An API Lambda puts the text on SQS. A second Lambda counts the words and characters and writes the result to DynamoDB.

## Try a job

Both routes require IAM authentication. Here's an example exchange with the message ID shortened.

```http
POST /v1/jobs
Content-Type: text/plain

one two three
```

The API returns `202` and a message ID, say `a42`. Once the worker finishes, `GET /v1/jobs/a42` returns `200` with `DONE words=3 chars=13`. Characters are Unicode code points and include spaces.

Only finished jobs have a row in DynamoDB. A lookup returns `404` while the worker is busy, for an unknown ID, or if the job failed. A blank or invalid ID (including a key longer than 2048 UTF-8 bytes) returns `400` before querying DynamoDB. The [test client](scripts/smoke.py) polls with a limit so it won't wait forever.

## AWS deployment

Deployed to `us-east-2` (Ohio) on 27 December 2026. The signed smoke test passed for both word and character counts, and the result was confirmed in DynamoDB.

![Successful AWS smoke test showing DONE words=3 chars=13](docs/evidence/smoke-test.webp)

See the [deployment record](docs/aws-deployment.md) for the DynamoDB result and CloudFormation screenshots.

## If the same message arrives twice

The [worker](src/main/java/jobs/Worker.java) uses the SQS message ID as the table key. Each write has one condition:

```
attribute_not_exists(jobId)
```

A retry can do the counting again. If the first write succeeded, DynamoDB rejects the second write and the worker treats the job as complete. Other database errors propagate so the job can be retried. After five unsuccessful receives, SQS can move the message to a dead-letter queue.

Submitting the same text twice is different. Each POST gets its own message ID, so both results are saved.

## Retry settings

The worker handles one message per invocation, so a failed write retries only that job. Its timeout is 30 seconds and the queue visibility timeout is 180 seconds ([six times the worker timeout](https://docs.aws.amazon.com/lambda/latest/dg/services-sqs-configure.html), to leave time for retries). The failed-job queue retains messages for 14 days, longer than the job queue's default four days, because the original enqueue time is preserved.

The CloudWatch alarm watches for visible messages in the failed-job queue. On the next deployment, the `DeadLetterAlarmName` stack output will make it easier to find the alarm. It changes alarm state but does not send an email or other notification. Check the worker logs and the failed-job queue, and fix the failure before redriving a message. A failed job still returns `404` on lookup.

One limitation: [SQS assigns a new message ID when redriving from a dead-letter queue](https://docs.aws.amazon.com/AWSSimpleQueueService/latest/SQSDeveloperGuide/sqs-configure-dead-letter-queue-redrive.html). Since the job's key is its SQS message ID, a successful redrive writes under a new ID rather than recovering the original lookup. An application-generated job ID carried in each message would be needed to preserve the original ID across a redrive.

## Run it

- `sh scripts/check.sh` checks the API, word counter and concurrent jobs with JDK 21.
- `mvn test` checks the worker against a mocked DynamoDB client. Neither command needs AWS credentials.
- `python scripts/check_queue.py` checks the retry, dead-letter queue and alarm configuration locally. Install PyYAML in a Python virtual environment first (`python -m pip install PyYAML==6.0.3`).
- [Deploy and run the smoke test](docs/deploy.md) to check the full path on AWS. The guide includes cleanup commands.

The API accepts up to 64 KiB of UTF-8 text (`413` above the limit). Invalid base64 and malformed UTF-8 are rejected with `400`, rather than silently changing submitted text. All authorized readers share the same table. Use sample data.

### Local concurrency check

The Java check submits 128 jobs with eight client threads while four workers process them from an in-memory queue. It mixes plain and base64-encoded Unicode text, including repeated submissions of the same text. Every submission must get a distinct ID; lookups must report either a pending job or its own exact word and character counts, and all jobs must finish.

It exercises the real `JobApi` and `WordCount` code with an in-memory backend. It does not run the AWS SDK handlers, test live SQS/DynamoDB behavior or measure AWS throughput. The mocked worker tests and the historical deployment smoke test cover separate parts of the system.
