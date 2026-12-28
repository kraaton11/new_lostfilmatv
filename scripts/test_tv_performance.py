"""Запуск из корня проекта — python3 -B scripts/test_tv_performance.py."""

import csv
import tempfile
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

import tv_performance as tv

DEBUG = tv.PACKAGES["debug"]


def gfx(package=DEBUG, count=1):
    data = "".join(f"0,{i * 100000000},{i * 100000000 + 25000000},\n" for i in range(1, count + 1))
    return f"""** Graphics info for pid 123 [{package}] **
Stats since: 100ns
Total frames rendered: 75
Janky frames: 50
Window: {package}/{tv.APP}.MainActivity
Stats since: 200ns
Total frames rendered: {count}
Janky frames: {count - 1} (50%)
---PROFILEDATA---
Flags,IntendedVsync,FrameCompleted,
{data}1,900000000,910000000,
0,950000000,9223372036854775807,
---PROFILEDATA---
"""


def builds():
    return {variant: tv.Apk(Path("unused"), package, 2, {"key"}, variant)
            for variant, package in tv.PACKAGES.items()}


class TestMetrics(unittest.TestCase):
    def test_delta_uses_window_and_skips_flags_and_sentinels(self):
        before = tv.snapshot(gfx(), DEBUG)
        after = tv.snapshot(gfx(count=3), DEBUG)
        self.assertEqual(after.excluded, 2)
        self.assertEqual(tv.delta(before, after), (2, 2, [25, 25]))

    def test_reject_incomparable_snapshots(self):
        before = tv.snapshot(gfx(), DEBUG)
        after = gfx(count=2)
        for bad in (after.replace("123", "321"), after.replace("200ns", "201ns"),
                    after.replace("100000000,", "100000001,"), after + after, gfx()):
            with self.subTest(bad=bad), self.assertRaises(tv.CheckError):
                tv.delta(before, tv.snapshot(bad, DEBUG))

    def test_nearest_rank_and_pss(self):
        self.assertEqual(tv.metrics([701, 20, 10, 700], 50),
                         dict(n=4, p50_ms=20, p95_ms=701, p99_ms=701, max_ms=701,
                              over_budget=2, over_700=1))
        for field in ("TOTAL   12345    456", "TOTAL PSS: 12345"):
            dump = f"** MEMINFO in pid 1 [{DEBUG}] **\n  {field}"
            self.assertEqual(tv.memory(dump, DEBUG, 1), 12345)
            with self.assertRaises(tv.CheckError):
                tv.memory(dump, DEBUG, 2)

    def test_unpaired_repetitions_are_excluded(self):
        rows = [dict(variant=v, scenario="down", repeat=i, tempo_ok=(v == "debug" or i == 1),
                     frames_ms=[10 * i], pss_kb=123, total=10, jank=i)
                for v in tv.PACKAGES for i in (1, 2)]
        with tempfile.TemporaryDirectory() as tmp:
            self.assertFalse(tv.report(Path(tmp), builds(), rows, 50, 2))
            report = (Path(tmp) / "report.md").read_text()
            self.assertEqual(report.count("| 1 | 1/10 |"), 2)
            self.assertIn("Неполный", report)


@patch("builtins.print", lambda *args: None)
class TestSafety(unittest.TestCase):
    def test_release_conflict_stops_before_debug_install(self):
        for key, version in [("other", 1), ("key", 3)]:
            device = Mock()
            old = tv.Apk(None, tv.APP, version, {key}, "old")
            device.installed.side_effect = [None, old]
            with self.assertRaises(tv.CheckError):
                tv.prepare(device, builds(), None, install=True, run=True)
            device.call.assert_not_called()

    def test_read_only_and_missing_install_permission(self):
        device = Mock()
        device.installed.return_value = None
        tv.prepare(device, builds(), None, install=False, run=False)
        with self.assertRaises(tv.CheckError):
            tv.prepare(device, builds(), None, install=False, run=True)
        device.call.assert_not_called()

    def test_wrong_focus_stops_before_keyevent(self):
        with patch.object(tv, "command", return_value="mCurrentFocus=Window{other}") as call:
            with self.assertRaises(tv.CheckError):
                tv.TV("adb", "tv").key(DEBUG, "DOWN")
            call.assert_called_once_with("adb", "-s", "tv", "shell", "dumpsys",
                                         "window", "windows", timeout=120)

    def test_update_only_different_apk_and_verify_result(self):
        with tempfile.TemporaryDirectory() as tmp:
            apks = builds()
            apk = apks["debug"]
            apk.path = Path(tmp) / "test.apk"
            apk.path.write_bytes(b"test")
            apk.sha = tv.hashlib.sha256(b"test").hexdigest()
            device = Mock()
            device.installed.side_effect = [None, apks["release"], apk]
            device.call.return_value = "Success\n"
            tv.prepare(device, apks, None, install=True, run=False)
            device.call.assert_called_once_with("install", "-r", apk.path)
            self.assertEqual(device.installed.call_count, 3)

    def test_reject_phone(self):
        with patch.object(tv, "command", side_effect=["phone device usb:1", "feature:android.hardware.touchscreen"]):
            with self.assertRaises(tv.CheckError):
                tv.TV("adb", "phone").check_target()

    def test_device_steps(self):
        def queue(keys):
            return "RecentQueue: length=6\n" + "".join(
                f" KeyEvent(action=DOWN, keyCode={key}, repeatCount=0), age={age}ms\n"
                f" KeyEvent(action=UP, keyCode={key}, repeatCount=0), age={age}ms\n"
                for key, age in zip(keys, (801.2, 651.2, 500.2)))
        self.assertEqual(tv.device_steps(queue([20]*3)), [150, 151])
        with self.assertRaises(tv.CheckError):
            tv.device_steps(queue([20, 19, 20]))

    def test_expanded_tv_button(self):
        tv.check_mode(f'<hierarchy><node package="{DEBUG}" checkable="true" checked="true">'
                      f'<node package="{DEBUG}" text="Новые"/></node></hierarchy>', DEBUG, "Новые")

    def test_checked_tv_button(self):
        tv.check_mode(f'<hierarchy><node package="{DEBUG}" selected="false" checked="true" '
                      'checkable="true" content-desc="Новые"/></hierarchy>', DEBUG, "Новые")

    def test_reject_wrong_section(self):
        xml = f'<hierarchy><node package="{DEBUG}" selected="true" text="Фильмы"/></hierarchy>'
        tv.check_mode(xml, DEBUG, "Фильмы")
        with self.assertRaises(tv.CheckError):
            tv.check_mode(xml, DEBUG, "Сериалы")


class TestBenchmark(unittest.TestCase):
    def test_both_variants_with_simulated_adb(self):
        active, position, count = None, 0, 1
        clock = [0.0]

        def adb(*args, **kwargs):
            nonlocal active, position, count
            if args[1:] == ("devices", "-l"):
                return "List of devices attached\ntv device model:Model_X3\nphone device\n"
            self.assertEqual(args[:4], ("adb", "-s", "tv", "shell"))
            cmd = args[4:]
            if cmd == ("pm", "list", "features"):
                return "feature:android.software.leanback"
            if cmd[:2] == ("am", "start"):
                active = cmd[-1].split("/")[0]
                return "Status: ok"
            if cmd[0] == "-tt":
                return (f'<hierarchy><node package="{active}" selected="true" '
                        f'content-desc="{tv.MODES[position]}"/></hierarchy>')
            if cmd[:2] == ("dumpsys", "window"):
                return f"mCurrentFocus=Window{{x u0 {active}/{tv.APP}.MainActivity}}"
            if cmd[:2] == ("input", "keyevent"):
                position += 1 if cmd[-1].endswith("DOWN") else -1
                count += 1
                return ""
            if cmd[:2] == ("dumpsys", "gfxinfo"):
                return gfx(active, count)
            if cmd[:2] == ("dumpsys", "meminfo"):
                return f"** MEMINFO in pid 123 [{active}] **\n TOTAL 100000"
            self.fail(str(cmd))

        def sleep(seconds):
            clock[0] += seconds

        with tempfile.TemporaryDirectory() as tmp, patch.object(tv, "ROOT", Path(tmp)), \
                patch.object(tv, "command", adb), patch("builtins.input"), patch("builtins.print"), \
                patch.object(tv.time, "sleep", sleep), patch.object(tv.time, "monotonic", lambda: clock[0]):
            tv.benchmark(tv.TV("adb", "tv"), builds(), 50, 10, auto=True)
            folder = next((Path(tmp) / "tv-results").iterdir())
            with (folder / "samples.csv").open() as source:
                rows = list(csv.DictReader(source))
            self.assertEqual(len(rows), 2 * len(tv.SCENARIOS) * 10)
            self.assertEqual({row["steps_ms"] for row in rows}, {"", "150/150", "250/250", "350/350"})
            self.assertNotIn("Неполный", (folder / "report.md").read_text())
            self.assertEqual(position, 0)


if __name__ == "__main__":
    unittest.main()
