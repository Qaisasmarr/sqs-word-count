# Deploy a test stack

Run these commands from the repository root.
Use JDK 21, Maven, AWS CLI, AWS SAM CLI and Python 3. Configure a sandbox AWS profile with permission to deploy the stack and invoke its API. AWS resources, requests and logs can incur charges. Review the change set before deploying.

```sh
export AWS_PROFILE=your-profile
export AWS_DEFAULT_REGION=us-east-1
aws sts get-caller-identity
sh scripts/check.sh
mvn -B verify
sam validate --lint --region "$AWS_DEFAULT_REGION"
sam build
sam deploy --guided --stack-name word-queue --region "$AWS_DEFAULT_REGION"
```

Allow SAM to create IAM roles if appropriate for your sandbox. Keep the stack name word-queue for the commands below. Both API routes require IAM-signed requests. The test client needs cloudformation:DescribeStacks and execute-api:Invoke on this stack and API.

```sh
python3 -m venv .venv
. .venv/bin/activate
python -m pip install boto3 awscrt
python scripts/smoke.py word-queue
```

The smoke test uses a standard commercial AWS region. It discovers the endpoint, signs requests with the current AWS credentials, submits “one two three” and expects `DONE words=3 chars=13`. Inspect Lambda logs and the failed queue if polling times out.

## Clean up

```sh
sam delete --stack-name word-queue --region "$AWS_DEFAULT_REGION"
```

This deletes the stack and its results. Check for remaining Lambda log groups and SAM deployment artifacts. Never commit credentials or local configuration.
