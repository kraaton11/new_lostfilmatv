import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import artwork_stats as stats


def fixture(n, process=1):
    # Three cumulative snapshots of reads, plus the initial zero snapshot.
    mib = stats.MIB
    poster = [20*n, 10*n, 10*n - min(n, 1), min(n, 1), 0, 0, 0, min(n, 1),
              min(n, 1)*mib, 0, 0, 0, 0, 0, 0]
    backdrop = [4*n, 2*n, n, n, 0, 0, 0, n, n*mib, 0, 0, 0, 0, 0, 0]
    rows = " ".join(",".join(map(str, row)) for row in (poster, backdrop, [0]*15))
    return (f'Broadcast completed: result=0, data="LF1 {stats.UUID(int=process)} '
            f'{(n+2)*mib} {10*mib} 0 {rows}"')


class ReportTest(unittest.TestCase):
    def test_three_passes(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "report.md"
            with patch("sys.argv", ["script", "-s", "device", "-o", str(path)]), \
                    patch("builtins.input", return_value=""), patch("builtins.print"), \
                    patch.object(stats.subprocess, "check_output",
                                 side_effect=[fixture(n) for n in (0, 1, 1, 2, 2, 3)]) as command:
                stats.main()
            self.assertEqual(command.call_count, 6)
            self.assertEqual(command.call_args.args[0][:3], ["adb", "-s", "device"])
            report = path.read_text()
            self.assertEqual(report.count("## Проход"), 3)
            self.assertIn("| Всего | 24 | 12 | 10 | 2 | 0 | 91.7% | 2 | 2097152 | 2.000 |", report)
            self.assertEqual(report.count("(-50.0%)"), 2)
            self.assertNotIn("device", report)

    def test_incomplete(self):
        for raw in ("", fixture(0)[:-3], fixture(0).replace("0,0,", "")):
            with self.assertRaises(ValueError):
                stats.parse(raw)
        first, second = map(stats.parse, [fixture(0), fixture(1)])
        with self.assertRaises(ValueError):
            stats.delta(second, first)
        second.calls = 1
        self.assertIn("Неполные данные", stats.report([(first, second)]))
        second.calls = 0
        second.rows[0][0] += 1
        self.assertIn("Неполные данные", stats.report([(first, second)]))

    def test_process_change(self):
        a, b = (stats.parse(fixture(i)) for i in range(2))
        c, d = (stats.parse(fixture(i, 2)) for i in range(2))
        self.assertIn("Сменился процесс", stats.report([(a, d)]))
        report = stats.report([(a, b), (c, d)])
        self.assertIn("Между проходами", report)
        self.assertNotIn("К проходу", report)


if __name__ == "__main__":
    unittest.main()
