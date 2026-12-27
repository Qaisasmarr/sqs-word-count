"""Sign a request to the endpoint belonging to this AWS stack."""
import re
import sys
import time
from urllib.error import HTTPError
from urllib.request import Request, urlopen

import boto3
from botocore.auth import SigV4Auth
from botocore.awsrequest import AWSRequest

session = boto3.Session()
stack = session.client("cloudformation").describe_stacks(StackName=sys.argv[1])["Stacks"][0]
endpoint = next(o["OutputValue"] for o in stack["Outputs"] if o["OutputKey"] == "Endpoint")
if not re.fullmatch(r"https://[a-z0-9]+\.execute-api\." + re.escape(session.region_name)
                    + r"\.amazonaws\.com/v1/jobs", endpoint):
    raise ValueError("Expected a regional commercial AWS API Gateway endpoint")


def call(method, suffix="", data=None):
    req = AWSRequest(method=method, url=endpoint + suffix, data=data,
                     headers={"Content-Type": "text/plain"})
    creds = session.get_credentials().get_frozen_credentials()
    SigV4Auth(creds, "execute-api", session.region_name).add_auth(req)
    with urlopen(Request(req.url, data, dict(req.headers), method=method), timeout=35) as response:
        return response.status, response.read().decode()


code, job = call("POST", data=b"one two three")
if code != 202 or not re.fullmatch("[a-zA-Z0-9-]+", job):
    raise RuntimeError((code, job))
print("Accepted", job)
for _ in range(60):
    try:
        code, body = call("GET", "/" + job)
    except HTTPError as error:
        if error.code != 404:
            raise
        time.sleep(1)
        continue
    if (code, body) != (200, "DONE words=3 chars=13"):
        raise RuntimeError((code, body))
    print(body)
    break
else:
    raise TimeoutError("Check Worker logs and the failed queue for " + job)
