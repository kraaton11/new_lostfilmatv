"""Офлайн-проверки маршрутов и остановки. Эмулятор и устройство не нужны."""

import contextlib
import io
import json
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path
from unittest.mock import Mock, patch

import settings_tv_smoke as s
import settings_tv_tabs as tabs


def xml(label, section=None, panel=False, field=False):
    def node(text, focused=False, selected=False, left=20, kind="android.widget.TextView"):
        return (f'<node package="{s.PKG}" class="{kind}" text="{text}" enabled="true" '
                f'focused="{str(focused).lower()}" selected="{str(selected).lower()}" '
                f'bounds="[{left},10][{left+200},55]"/>')
    headings = ["Воспроизведение", "TorrServe", "Аккаунт и зеркала",
                "Интерфейс", "Обновления", "О приложении"]
    if section is None:
        body = node("Фильтры") + node(label, True)
    else:
        body = "".join(node(name, not panel and section == i, section == i)
                       for i, name in enumerate(headings))
        body += node("Открыть раздел" if not panel else "К разделам")
        if field:
            body += node("Адрес сервера") + node("Изменить")
        if panel:
            body += node(label, True, left=500,
                         kind="android.widget.EditText" if field else "android.widget.TextView")
    return f'<hierarchy><node package="{s.PKG}" bounds="[0,0][1280,720]">{body}</node></hierarchy>'


class FakeTV:
    """Упрощённый пульт. Нажатие OK за пределами разрешённых действий ломает тест."""

    def __init__(self):
        self.section = None
        self.focus = None
        self.ime = False
        self.restored = False
        self.keys = []

    def foreground(self, package):
        assert package == s.PKG

    def frame(self, package):
        raise s.CheckError("Нет счётчиков")

    def call(self, *args):
        assert args == ("shell", "-tt", "uiautomator", "dump", "/dev/tty")
        if self.section is None:
            return xml("Настройки")
        return xml(self.focus, self.section, self.focus is not None, self.focus == "private.example")

    def shell(self, *args):
        if args == ("pidof", s.PKG):
            return "123"
        if args == ("dumpsys", "input"):
            return ""
        if args == ("dumpsys", "input_method"):
            return "mInputShown=" + str(self.ime).lower()
        assert args[:2] == ("input", "keyevent"), args
        for key in args[2:]:
            if key != "--longpress":
                self.send(key.removeprefix("KEYCODE_").removeprefix("DPAD_"))

    def send(self, key):
        self.keys.append(key)
        if key == "BACK":
            if self.ime:
                self.ime = False
            elif self.focus:
                self.focus = None
            else:
                self.section = None
        elif self.section is None:
            assert key == "CENTER"
            self.section = 0
        elif self.focus is None:
            if key in ("UP", "DOWN"):
                self.section = max(0, min(5, self.section + (1 if key == "DOWN" else -1)))
            else:
                assert key == "RIGHT" or (key == "CENTER" and self.section == 0)
                self.focus = ["1080p", "Ввести с телефона", "Войти",
                              "Канал Android TV" if self.restored else "Выбрать тему",
                              "Ручная проверка", "Управление пультом"][self.section]
        elif key == "CENTER":
            assert self.focus == "private.example"
            self.ime = True
        else:
            self.focus = {
                ("1080p", "RIGHT"): "720p", ("720p", "LEFT"): "1080p",
                ("1080p", "DOWN"): "Автопереход на следующую серию",
                ("Автопереход на следующую серию", "DOWN"): "Готовность к воспроизведению",
                ("Ввести с телефона", "RIGHT"): "Проверить",
                ("Проверить", "RIGHT"): "Найти в сети",
                ("Найти в сети", "DOWN"): "private.example",
                ("private.example", "UP"): "Найти в сети",
                ("Выбрать тему", "DOWN"): "Канал Android TV",
                ("Канал Android TV", "LEFT"): None,
            }[self.focus, key]
            self.restored |= self.focus == "Канал Android TV"


class TestSmoke(unittest.TestCase):
    def test_android9_active_display_mode(self):
        tv = Mock()
        display = ('mBaseDisplayInfo=DisplayInfo{uniqueId "local:0", mode 4, defaultMode 1, '
                   'modes [{id=1, width=1920, height=1080, fps=60.000004}, '
                   '{id=4, width=3840, height=2160, fps=50.0}]}')
        tv.shell.side_effect = lambda *args: {
            ("wm", "size"): "Physical size: 1920x1080",
            ("dumpsys", "display"): display,
        }.get(args, "")
        self.assertEqual(s.device(tv)["hz"], "50.0")

    def test_tour_and_report(self):
        tv = FakeTV()
        with tempfile.TemporaryDirectory() as tmp, contextlib.redirect_stdout(io.StringIO()):
            smoke = s.Smoke(tv, Path(tmp), False)
            smoke.current = smoke.read()
            smoke.tour(True)
            smoke.repeat(10)
            smoke.report("готово")
            report = (Path(tmp) / "report.md").read_text()
            self.assertIn("Повторный вход | 10", report)
            self.assertNotIn("private.example", report + (Path(tmp) / "steps.jsonl").read_text())
            self.assertFalse(tv.ime)
            self.assertIsNone(tv.section)

    def test_bad_focus_or_package(self):
        valid = xml("Настройки")
        for invalid in ["", valid.replace(s.PKG, s.APP), valid.replace('focused="true"', 'focused="false"'),
                        valid.replace('focused="false"', 'focused="true"')]:
            with self.assertRaises(s.CheckError):
                s.Screen(invalid)

    def test_remote_interrupt(self):
        tv = FakeTV()
        smoke = s.Smoke(tv, None, False)
        smoke.current = smoke.read()
        smoke.last_key -= 2
        shell = tv.shell
        tv.shell = lambda *a: ("RecentQueue: length=1\n KeyEvent(action=UP), age=30ms"
                               if a == ("dumpsys", "input") else shell(*a))
        with self.assertRaisesRegex(s.CheckError, "пульта"):
            smoke.press("OK")
        self.assertEqual([], tv.keys)

    def test_wrong_activity(self):
        tv = FakeTV()
        smoke = s.Smoke(tv, None, False)
        smoke.current = smoke.read()
        tv.foreground = Mock(side_effect=s.CheckError("Вне приложения"))
        with self.assertRaises(s.CheckError):
            smoke.press("OK")
        self.assertEqual([], tv.keys)

    def test_no_activation_on_changed_focus(self):
        tv = FakeTV()
        smoke = s.Smoke(tv, None, False)
        smoke.current = smoke.read()
        tv.section, tv.focus = 5, "Удалить все данные"
        with self.assertRaises(s.CheckError):
            smoke.press("OK")
        smoke.current = smoke.read()
        with self.assertRaises(s.CheckError):
            smoke.press("OK")
        self.assertEqual([], tv.keys)

    def test_below_720p(self):
        tv = Mock()
        tv.shell.return_value = "Physical size: 1920x1080\nOverride size: 960x540"
        with self.assertRaises(s.CheckError):
            s.device(tv)
        tv.shell.assert_called_once_with("wm", "size")

    def test_no_writes_by_default(self):
        with patch.object(s, "TV") as tv, patch.object(s, "device", return_value={}), \
                patch.object(s.sys, "argv", ["smoke", "--serial", "test"]), \
                contextlib.redirect_stdout(io.StringIO()):
            s.main()
            self.assertFalse(tv.return_value.mock_calls)

    def test_mask_scales_physical_capture_to_logical_screen(self):
        from PIL import Image
        raw = io.BytesIO()
        Image.new("RGB", (1920, 1080), "white").save(raw, "PNG")
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "masked.png"
            s.protected_shot(raw.getvalue(), s.Screen(xml("private.example", 1, True, True)), path)
            with Image.open(path) as result:
                self.assertEqual((1280, 720), result.size)
                self.assertEqual((255, 255, 255), result.getpixel((50, 25)))
                self.assertEqual((20, 23, 28), result.getpixel((550, 25)))

    def test_mask(self):
        from PIL import Image
        raw = io.BytesIO()
        Image.new("RGB", (1280, 720), "white").save(raw, "PNG")
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "masked.png"
            s.protected_shot(raw.getvalue(), s.Screen(xml("private.example", 1, True, True)), path)
            with Image.open(path) as result:
                self.assertEqual((255, 255, 255), result.getpixel((50, 25)))
                self.assertEqual((20, 23, 28), result.getpixel((550, 25)))


class TabsTest(unittest.TestCase):
    def dialog(self, values, focus):
        def row(i, label):
            return (f'<node package="{s.PKG}" clickable="true" focusable="true" enabled="true" '
                    f'focused="{str(i == focus).lower()}" bounds="[350,{90+i*80}][930,{150+i*80}]" '
                    f'checkable="true" checked="{str(values[i]).lower()}">'
                    f'<node package="{s.PKG}" text="{label}"/></node>')
        rows = "".join(row(i, label) for i, label in enumerate(
            ("Избранное", "Фильмы", "Сериалы", "Расписание", "История", "Фильтры")))
        return s.Screen(f'<hierarchy><node package="{s.PKG}" bounds="[0,0][1280,720]" '
                        f'text="Вкладки главного меню">{rows}</node></hierarchy>')

    def test_dialog_not_home_and_each_toggle_is_read(self):
        for mask in range(64):
            values = tuple(bool(mask & (1 << i)) for i in range(6))
            screen = self.dialog(values, mask % 6)
            self.assertFalse(screen.home)
            self.assertEqual((values, mask % 6), tabs.dialog(screen))

    def test_unreadable_toggle_stops_before_ok(self):
        screen = self.dialog(tabs.THREE, 3)
        screen.focus.attrib["checkable"] = "false"
        with self.assertRaises(s.CheckError):
            tabs.dialog(screen)

    def test_guest_history_and_optional_actions(self):
        actual = [tabs.UPDATE, tabs.RESUME]
        self.assertEqual(tabs.expected_order(tabs.ALL, False, True, actual), [
            tabs.NEW, "home_mode_movies", "home_mode_series", tabs.RESUME, "home_nav_schedule",
            tabs.SIGN_IN, tabs.SEARCH, tabs.UPDATE, "resume_filters", tabs.SETTINGS, tabs.COMPACT])
        self.assertEqual(tabs.expected_order(tabs.NONE, True, False, []),
                         [tabs.NEW, tabs.SEARCH, tabs.SETTINGS, tabs.EXPANDED])
        self.assertEqual(tabs.expected_order(tabs.ALL, True, False, []),
                         [tabs.NEW, *tabs.ITEMS[:5], tabs.SEARCH, tabs.ITEMS[5], tabs.SETTINGS, tabs.EXPANDED])

    def test_restore_rejects_different_tv_and_invalid_backup(self):
        with tempfile.TemporaryDirectory() as tmp:
            smoke = Mock(folder=Path(tmp))
            smoke.tv.serial = "test"
            task = tabs.Tabs(smoke)
            for target, flags in [("other", list(tabs.ALL)), (task.device, [0] * 6),
                                  (task.device, [True] * 5)]:
                task.backup.write_text(json.dumps(dict(target=target, tabs=flags, compact=False)))
                with self.assertRaises(s.CheckError):
                    task.run(False, task.backup)
            smoke.send.assert_not_called()

    def test_change_only_different_values(self):
        with tempfile.TemporaryDirectory() as tmp:
            smoke = Mock(folder=Path(tmp))
            smoke.tv.serial = "test"
            task = tabs.Tabs(smoke)
            original = (False, True, False, True, False, True)
            smoke.current = self.dialog(original, 0)
            smoke.read.side_effect = lambda: smoke.current

            def press(key):
                values, index = tabs.dialog(smoke.current)
                if key == "CENTER":
                    values = values[:index] + (not values[index],) + values[index+1:]
                else:
                    index += 1 if key == "DOWN" else -1
                smoke.current = self.dialog(values, index)

            with patch.object(task, "key", side_effect=press) as send, \
                    patch.object(task, "close_dialog"), patch.object(tabs, "home_order", return_value=[]):
                task.apply(tabs.ALL, False)
                self.assertEqual(tabs.dialog(smoke.current)[0], tabs.ALL)
                self.assertEqual(sum(call.args == ("CENTER",) for call in send.call_args_list), 3)
                task.apply(original, False)
                self.assertEqual(tabs.dialog(smoke.current)[0], original)

    def test_restore_only_with_stable_focus_and_no_user_input(self):
        for interrupted in (False, True):
            with tempfile.TemporaryDirectory() as tmp:
                smoke = Mock(folder=Path(tmp), interrupted=interrupted)
                smoke.tv.serial = "local"
                smoke.read.return_value = smoke.current
                task = tabs.Tabs(smoke)
                task.open_dialog = Mock(return_value=tabs.NONE)
                task.restore = Mock()

                def apply(*_):
                    self.assertTrue(task.backup.is_file())
                    task.changed = True
                    raise s.CheckError("стоп")

                task.apply = apply
                button = ET.Element("node", checkable="true", checked="true")
                smoke.current.width = 1280
                smoke.current.buttons.return_value = [(button, {tabs.NEW}, (20, 20, 80, 80))]
                order = [tabs.NEW, tabs.SEARCH, tabs.SETTINGS, tabs.COMPACT]
                with patch.object(tabs, "home_order", return_value=order), \
                        contextlib.redirect_stdout(io.StringIO()), self.assertRaises(s.CheckError):
                    task.run(False, None)
                if interrupted:
                    task.restore.assert_not_called()
                else:
                    task.restore.assert_called_once_with((tabs.NONE, True))

    def test_compact_menu_icons_are_visible_without_poster(self):
        from PIL import Image
        raw = io.BytesIO()
        Image.new("RGB", (1280, 720), "white").save(raw, "PNG")
        body = xml("Настройки").replace('class="android.widget.TextView"',
                                         'class="android.view.View" clickable="true" focusable="true"')
        body = body.replace('text="Настройки"', 'content-desc="Настройки"')
        screen = s.Screen(body)
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "masked.png"
            s.protected_shot(raw.getvalue(), screen, path)
            with Image.open(path) as result:
                self.assertEqual((255, 255, 255), result.getpixel((50, 25)))
                self.assertEqual((20, 23, 28), result.getpixel((550, 25)))

    @patch("settings_tv_tabs.time.sleep")
    def test_restart_waits_only_for_missing_focus(self, sleep):
        smoke = Mock(folder=Path("."), pid=1)
        smoke.tv.serial = "test"
        smoke.process.return_value = 2
        task = tabs.Tabs(smoke)
        with self.assertRaises(s.CheckError) as missing:
            self.dialog(tabs.ALL, -1)
        smoke.read.side_effect = [missing.exception, Mock(home=True)]
        task.restart()
        smoke.home.assert_called_once()
        sleep.assert_called_once()
        smoke.process.return_value = 3
        smoke.read.side_effect = s.CheckError("Другое приложение")
        with self.assertRaisesRegex(s.CheckError, "Другое приложение"):
            task.restart()
        sleep.assert_called_once()

    def test_restart_only_in_explicit_tab_run(self):
        for flags in [["--tabs"], ["--run", "--restart-debug"], ["--tabs", "--restart-debug"]]:
            with patch.object(s.sys, "argv", ["smoke", "--serial", "fake", *flags]), \
                    contextlib.redirect_stderr(io.StringIO()), patch.object(s, "TV") as tv:
                with self.assertRaises(SystemExit):
                    s.main()
                tv.assert_not_called()


if __name__ == "__main__":
    unittest.main()
