import os
import unittest
from unittest.mock import call, patch

import issue_labels as workflow


def issue(*names, **fields):
    return {
        "state": "open",
        "user": {"id": 1},
        "assignees": [],
        "labels": [{"name": name} for name in names],
        **fields,
    }


class IssueLabelsTest(unittest.TestCase):
    def test_assignment_starts_planned_work_and_keeps_other_stages(self):
        event = {"action": "assigned"}
        planned = issue("enhancement", "Planned", assignees=[{"id": 2}])
        self.assertEqual(workflow.next_labels(planned, event), {"enhancement", "In Progress"})
        for stage in ("Investigating", "Needs Testing", "Needs Info", "Pending"):
            with self.subTest(stage=stage):
                self.assertEqual(workflow.next_labels(issue(stage, assignees=[{"id": 2}]), event), {stage})

    def test_only_last_unassignment_clears_in_progress(self):
        current = issue("bug", "In Progress", assignees=[{"id": 2}])
        event = {"action": "unassigned"}
        self.assertEqual(workflow.next_labels(current, event), {"bug", "In Progress"})
        current["assignees"] = []
        self.assertEqual(workflow.next_labels(current, event), {"bug"})

    def test_manual_stage_keeps_release_marker_and_respects_newer_choices(self):
        original = issue("bug", "Investigating", "Needs Info", workflow.DEV)
        event = {"action": "labeled", "label": {"name": "Needs Info"}, "issue": original}
        self.assertEqual(workflow.next_labels(original, event), {"bug", "Needs Info", workflow.DEV})
        newer = issue("Needs Info", "In Progress")
        self.assertEqual(workflow.next_labels(newer, event), {"Needs Info", "In Progress"})
        self.assertEqual(workflow.next_labels(issue("In Progress"), event), {"In Progress"})

    def test_only_reporter_reply_clears_needs_info(self):
        current = issue("Needs Info", "bug")
        event = {"action": "created", "comment": {"user": {"id": 2}}}
        self.assertEqual(workflow.next_labels(current, event), {"Needs Info", "bug"})
        event["comment"]["user"]["id"] = 1
        self.assertEqual(workflow.next_labels(current, event), {"bug"})
        self.assertEqual(workflow.next_labels(issue("Needs Testing"), event), {"Needs Testing"})

    def test_close_clears_only_workflow_labels_and_skips_reopened_issue(self):
        current = issue("enhancement", "Needs Testing", workflow.DEV, "help wanted", state="closed")
        event = {"action": "closed"}
        self.assertEqual(workflow.next_labels(current, event), {"enhancement", "help wanted"})
        current["state"] = "open"
        self.assertEqual(workflow.next_labels(current, event), workflow.labels(current))

    def test_release_only_matches_unique_local_issue_links(self):
        link = "[#93](https://github.com/Nich87/nich87-patches/issues/93)"
        notes = (
            f"{link} {link} #1 [#2](https://github.com/other/repo/issues/2) "
            "[#3](https://github.com/Nich87/nich87-patches/pull/3)"
        )
        self.assertEqual(workflow.release_issues("Nich87/nich87-patches", notes), [93])

    def test_release_skips_closed_issues_and_pull_requests(self):
        for item in (issue("bug", state="closed"), issue("bug", pull_request={})):
            self.assertEqual(workflow.next_labels(item, {}, "dev"), {"bug"})

    def test_release_preserves_manual_holds_and_stable_keeps_testing(self):
        for stage in ("Pending", "Needs Info"):
            self.assertEqual(workflow.next_labels(issue(stage), {}, "dev"), {stage, workflow.DEV})
        current = issue("bug", "Needs Testing", workflow.DEV)
        self.assertEqual(workflow.next_labels(current, {}, "main"), {"bug", "Needs Testing"})

    @patch.dict(os.environ, GITHUB_REF_NAME="dev", RELEASE_TAG="v1.16.0-dev.3")
    @patch("issue_labels.api")
    def test_draft_or_wrong_release_channel_stops_before_issue_updates(self, api):
        for draft, prerelease in [(True, True), (False, False)]:
            with self.subTest(draft=draft, prerelease=prerelease):
                api.reset_mock()
                api.return_value = {"draft": draft, "prerelease": prerelease}
                with self.assertRaises(ValueError):
                    workflow.main()
                api.assert_called_once_with("releases/tags/v1.16.0-dev.3")

    @patch.dict(os.environ, GITHUB_REPOSITORY="Nich87/nich87-patches",
                GITHUB_REF_NAME="dev", RELEASE_TAG="v1.16.0-dev.3")
    @patch("issue_labels.api")
    def test_published_tag_updates_only_changed_labels(self, api):
        release = {"prerelease": True, "draft": False,
                   "body": "closes [#93](https://github.com/Nich87/nich87-patches/issues/93)"}
        api.side_effect = [release, issue("bug", "In Progress"), None, None]
        workflow.main()
        self.assertEqual(api.call_args_list, [
            call("releases/tags/v1.16.0-dev.3"),
            call("issues/93"),
            call("issues/93/labels", "POST", {"labels": ["Needs Testing", "Released in Dev"]}),
            call("issues/93/labels/In%20Progress", "DELETE"),
        ])
        api.reset_mock()
        api.side_effect = [release, issue("bug", "Needs Testing", workflow.DEV)]
        workflow.main()
        self.assertEqual(api.call_count, 2)


if __name__ == "__main__":
    unittest.main()
