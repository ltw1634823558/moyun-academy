import unittest
from unittest.mock import patch

import verify_all as verify


class RunnerTests(unittest.TestCase):
    def test_partitions_cover_every_lesson_once(self):
        files = sorted(verify.LESSON_DIR.glob("*.json"))
        actual = []
        for group, count in (("docker", 3), ("windows", 8), ("linux", 1)):
            for index in range(count):
                part = verify.partition(files, group, index, count)
                self.assertTrue(part)
                actual.extend(part)
        self.assertCountEqual(files, actual)

    def test_docker_examples_use_linux_daemon(self):
        for path in verify.LESSON_DIR.glob("*.json"):
            for section in verify.json.loads(path.read_text("utf8"))["sections"]:
                if verify.re.search(r"""['"]docker['"]""", section.get("code") or ""):
                    self.assertEqual("docker", verify.runner_group(path.stem), path.stem)

    def test_timeout_fails_even_for_expected_error(self):
        with patch("verify_all.subprocess.run", side_effect=verify.subprocess.TimeoutExpired("python", 1)):
            self.assertFalse(verify.run_code("python", "pass", allow_fail=True)[0])


if __name__ == "__main__":
    unittest.main()
