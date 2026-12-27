# AWS deployment record

The `word-queue` stack was deployed in US East (Ohio), `us-east-2`, on 27 December 2026. The following checks were recorded from the live stack after adding character counting.

## Smoke test

The signed test client submitted a sample job and polled the API for its result:

```text
$ python scripts/smoke.py word-queue
Accepted [job ID omitted]
DONE words=3 chars=13
```

![Smoke test output showing three words and thirteen characters](evidence/smoke-test.webp)

The client submits `one two three` and checks the HTTP status and response against the expected result. In the DynamoDB console, the job's result row contained these values:

| Attribute | Value |
| --- | --- |
| words | 3 |
| chars | 13 |

![DynamoDB result row showing three words and thirteen characters](evidence/dynamodb-result.webp)

## Infrastructure

The CloudFormation console showed `CREATE_COMPLETE` for the API Gateway deployment and stage, API and worker Lambda functions, SQS job and failed-job queues, DynamoDB results table, event source mapping, IAM roles and permissions, and the CloudWatch dead-letter alarm.

![CloudFormation API resources, IAM roles, failed-job queue and alarm](evidence/cloudformation-api.webp)

![CloudFormation job queue, DynamoDB table and worker resources](evidence/cloudformation-worker.webp)

Account and resource identifiers, the job ID, and the local terminal prompt have been removed from the screenshots.

This confirms the deployed stack completed a single end-to-end job. It is not a load test or a live failure/retry test. Those behaviors are covered separately by the project design and local tests.

To run the same check on your own stack, see [the deployment guide](deploy.md). The screenshots and output are historical evidence, not a guarantee that the stack is still running.
