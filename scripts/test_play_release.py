import unittest

from play_release import decide, finished, new_problem_count, running, started

LIVE = {"name": "1.6.2", "versionCodes": ["37"], "status": "completed"}
ROLLING = {"name": "1.6.3", "versionCodes": ["38"], "status": "inProgress", "userFraction": 0.2}


class PlayReleaseTest(unittest.TestCase):
    def test_start_replaces_a_running_rollout_and_keeps_the_full_release(self):
        releases = started([ROLLING, LIVE], 39, "1.7.0", "notes")
        self.assertEqual([("39", "inProgress", 0.2), ("37", "completed", None)],
                         [(r["versionCodes"][0], r["status"], r.get("userFraction")) for r in releases])

    def test_start_never_repeats_or_goes_back(self):
        self.assertIsNone(started([ROLLING, LIVE], 38, "1.6.3", ""))
        self.assertIsNone(started([ROLLING, LIVE], 36, "1.6.1", ""))
        halted = {**ROLLING, "status": "halted"}
        self.assertIsNone(started([halted, LIVE], 38, "1.6.3", ""))

    def test_finish_keeps_the_notes_and_drops_the_fraction(self):
        done, = finished({**ROLLING, "releaseNotes": [{"language": "en-GB", "text": "x"}]})
        self.assertEqual("completed", done["status"])
        self.assertNotIn("userFraction", done)
        self.assertIn("releaseNotes", done)

    def test_a_halted_rollout_is_left_alone(self):
        self.assertIsNone(running([{**ROLLING, "status": "halted"}, LIVE]))

    def test_decisions(self):
        self.assertEqual("wait", decide(2.9, True, 0))
        self.assertEqual("raise", decide(3, True, 0))
        self.assertEqual("wait", decide(7.9, False, 0))
        self.assertEqual("raise", decide(8, False, 0))
        self.assertEqual("hold", decide(30, True, 1))

    def test_only_problems_that_start_in_this_version_count(self):
        issue = lambda code: {"firstAppVersion": {"versionCode": code}}
        self.assertEqual(0, new_problem_count([issue("30"), issue("38")], 39))
        self.assertEqual(2, new_problem_count([issue("39"), {}], 39))


if __name__ == "__main__":
    unittest.main()
