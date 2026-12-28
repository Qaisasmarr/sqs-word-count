"""Check the queue and alarm wiring without AWS credentials or a deployment."""
from pathlib import Path
import unittest

import yaml


class SamLoader(yaml.SafeLoader):
    """Read the short forms of CloudFormation intrinsic functions."""


SamLoader.add_constructor("!Ref", lambda loader, node: {"Ref": loader.construct_scalar(node)})
SamLoader.add_constructor("!GetAtt", lambda loader, node: {
    "Fn::GetAtt": loader.construct_scalar(node).split(".", 1)
})
SamLoader.add_constructor("!Sub", lambda loader, node: {"Fn::Sub": loader.construct_scalar(node)})


class QueueChecks(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        path = Path(__file__).resolve().parents[1] / "template.yaml"
        with path.open(encoding="utf-8") as file:
            cls.template = yaml.load(file, Loader=SamLoader)
        cls.jobs = cls.template["Resources"]["Jobs"]["Properties"]
        cls.failed = cls.template["Resources"]["FailedJobs"]["Properties"]
        cls.worker = cls.template["Resources"]["Worker"]["Properties"]
        cls.incoming = cls.worker["Events"]["Incoming"]["Properties"]
        cls.alarm = cls.template["Resources"]["DeadLetterAlarm"]["Properties"]

    def test_worker_receives_one_message_per_batch(self):
        self.assertEqual(self.worker["Events"]["Incoming"]["Type"], "SQS")
        self.assertEqual(self.incoming["Queue"], {"Fn::GetAtt": ["Jobs", "Arn"]})
        # Worker.handle throws on failure; it does not report per-record failures.
        self.assertEqual(self.incoming["BatchSize"], 1)
        self.assertNotIn("ReportBatchItemFailures", self.incoming.get("FunctionResponseTypes", []))

    def test_visibility_leaves_time_for_retry(self):
        # AWS recommends six function timeouts plus the batching window.
        minimum = 6 * self.worker["Timeout"] + self.incoming.get("MaximumBatchingWindowInSeconds", 0)
        self.assertGreaterEqual(self.jobs["VisibilityTimeout"], minimum)

    def test_dead_letter_queue_keeps_failed_messages(self):
        policy = self.jobs["RedrivePolicy"]
        self.assertEqual(policy["deadLetterTargetArn"], {"Fn::GetAtt": ["FailedJobs", "Arn"]})
        self.assertEqual(policy["maxReceiveCount"], 5)
        source_retention = self.jobs.get("MessageRetentionPeriod", 4 * 24 * 60 * 60)
        self.assertGreater(self.failed["MessageRetentionPeriod"], source_retention)

    def test_alarm_detects_visible_failed_messages(self):
        self.assertEqual(self.alarm["Namespace"], "AWS/SQS")
        self.assertEqual(self.alarm["MetricName"], "ApproximateNumberOfMessagesVisible")
        self.assertEqual(self.alarm["Dimensions"], [
            {"Name": "QueueName", "Value": {"Fn::GetAtt": ["FailedJobs", "QueueName"]}}
        ])
        self.assertEqual(self.alarm["Statistic"], "Maximum")
        self.assertEqual(self.alarm["Period"], 60)
        self.assertEqual(self.alarm["ComparisonOperator"], "GreaterThanOrEqualToThreshold")
        self.assertEqual(self.alarm["Threshold"], 1)
        self.assertEqual(self.alarm["EvaluationPeriods"], 1)
        self.assertEqual(self.alarm["TreatMissingData"], "notBreaching")

    def test_alarm_can_be_found_from_stack_outputs(self):
        self.assertTrue(self.alarm["AlarmDescription"].strip())
        output = self.template["Outputs"]["DeadLetterAlarmName"]
        self.assertEqual(output["Value"], {"Ref": "DeadLetterAlarm"})


if __name__ == "__main__":
    unittest.main(verbosity=2)
