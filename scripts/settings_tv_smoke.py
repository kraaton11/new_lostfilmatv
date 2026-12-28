"""Проверка настроек LostFilm debug. По умолчанию только сведения о ТВ и пакетах."""

import argparse
import io
import json
import os
import re
import statistics
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from collections import defaultdict
from datetime import datetime
from pathlib import Path

from tv_performance import (APP, ROOT, CheckError, TV, delta, inspect_apk, memory,
                            prepare, require, sdk_paths)

PKG = APP + ".debug"
RAIL = ("settings_section_playback", "settings_torrserve_title", "settings_section_source",
        "settings_section_interface", "settings_section_updates", "settings_section_about")
PANELS = ("playback", "server", "source", "interface", "updates", "about")
MENU = ("home_nav_settings", "resume_filters", "home_nav_expand", "home_nav_collapse",
        "home_nav_search", "home_nav_schedule", "home_mode_new")
QUALITY = ("1080p", "720p", "480p")
HOME = "home_nav_settings"
ADDRESS = "settings_torrserve_address_label"
CHANNEL = "settings_section_channel"
READY = "settings_ready"


def normalize(value):
    return " ".join(value.casefold().split())


def resources():
    labels = defaultdict(set)
    for path in ("app/src/main/res/values/strings.xml", "app/translations/values-en/strings.xml"):
        for item in ET.parse(ROOT / path).findall("string"):
            value = normalize("".join(item.itertext()))
            if value and "%" not in value:
                labels[value].add(item.get("name"))
    for value in QUALITY:
        labels[value].add(value)
    return labels


LABELS = resources()


def names(node):
    result = set()
    for child in node.iter("node"):
        for attr in ("text", "content-desc"):
            for line in child.get(attr, "").splitlines():
                result.update(LABELS.get(normalize(line), ()))
    return result


def bounds(node):
    box = tuple(map(int, re.findall(r"-?\d+", node.get("bounds", ""))))
    require(len(box) == 4 and box[2] > box[0] and box[3] > box[1], "Нет видимых границ")
    return box


class Screen:
    """XML остаётся в памяти. В отчёт попадают только известные имена сценариев."""

    def __init__(self, xml):
        start, end = xml.find("<hierarchy"), xml.rfind("</hierarchy>")
        require(0 <= start < end, "Нет дерева UI Automator")
        try:
            root = ET.fromstring(xml[start:end + len("</hierarchy>")])
        except ET.ParseError:
            raise CheckError("Неполное дерево UI Automator") from None
        self.nodes = list(root.iter("node"))
        require(self.nodes and all(n.get("package") == PKG for n in self.nodes),
                "Другое приложение или системное окно")
        focused = [n for n in self.nodes if n.get("focused") == "true"]
        if not focused:
            from settings_tv_tabs import MissingFocus
            raise MissingFocus("Нет активного элемента")
        require(len(focused) == 1 and focused[0].get("enabled") == "true",
                "Нет однозначного активного элемента")
        self.focus = focused[0]
        self.box = bounds(self.focus)
        self.width = max(bounds(n)[2] for n in root.findall("node"))
        self.height = max(bounds(n)[3] for n in root.findall("node"))
        self.labels = names(root)
        self.active = names(self.focus)
        self.rail = "settings_hint_open_section" in self.labels
        self.settings = self.rail or bool(self.labels.intersection(
            ("settings_hint_to_sections", "settings_hint_hide", "settings_hint_edit")))
        self.tabs = "settings_tabs_dialog" in self.labels
        self.home = not self.settings and not self.tabs and len(self.labels.intersection(MENU)) >= 2
        self.field = self.focus.get("class") == "android.widget.EditText"
        self.section = None
        if self.settings:
            selected = set()
            for node in self.nodes:
                if node.get("selected") == "true" or node.get("checked") == "true":
                    selected.update(names(node).intersection(RAIL))
            if len(selected) == 1:
                self.section = RAIL.index(selected.pop())

    def at(self, index, *targets):
        if index is None:
            return self.home and (not targets or (
                self.box[0] < self.width * .35 and bool(self.active.intersection(targets))))
        if self.section != index:
            return False
        if not targets:
            return self.rail and RAIL[index] in self.active and self.box[0] < self.width * .35
        if self.rail or self.box[0] < self.width * .32:
            return False
        if targets == (ADDRESS,):
            return self.field and ADDRESS in self.labels and not self.active.intersection(
                ("settings_torrserve_login_label", "settings_torrserve_password_label"))
        return "*" in targets or bool(self.active.intersection(targets))

    def buttons(self):
        for node in self.nodes:
            if node.get("clickable") == "true" and node.get("focusable") == "true":
                yield node, names(node), bounds(node)

    def signature(self):
        return self.section, self.rail, self.tabs, self.home, self.box, self.active


def protected_shot(raw, screen, path):
    # Адреса, карточки главной и сводки слева могут содержать личные данные.
    # Оставляем лишь области статических подписей без полей и динамических значений.
    from PIL import Image
    image = Image.open(io.BytesIO(raw)).convert("RGB")
    if image.size != (screen.width, screen.height):
        require(image.width * screen.height == image.height * screen.width,
                "Пропорции снимка не совпали с UI Automator")
        image = image.resize((screen.width, screen.height))
    masked = Image.new("RGB", image.size, "#14171c")
    if screen.home:
        # В компактном режиме видны только иконки. Ограничиваем область кнопками
        # в той же колонке, что и «Настройки», без захвата контента главной.
        from settings_tv_tabs import ACTIONS
        if screen.at(None, HOME):
            for node, labels, box in screen.buttons():
                if (len(labels & ACTIONS) == 1 and node.get("password") != "true"
                        and box[0] >= screen.box[0] - 4 and box[2] <= screen.box[2] + 4
                        and box[2] <= image.width * .35):
                    masked.paste(image.crop(box), box)
        masked.save(path)
        return
    for node in screen.nodes:
        text = normalize(node.get("text", ""))
        if (node.get("class") != "android.widget.TextView" or len(node)
                or node.get("password") == "true" or text not in LABELS):
            continue
        tags = LABELS[text]
        if not any(t.startswith(("settings_", "home_nav_", "home_mode_", "remote_help_"))
                   or t in QUALITY for t in tags):
            continue
        box = bounds(node)
        masked.paste(image.crop(box), box)
    masked.save(path)


def device(tv):
    tv.check_target()
    sizes = re.findall(r"(?:Physical|Override) size:\s*(\d+)x(\d+)", tv.shell("wm", "size"))
    require(sizes, "Не удалось определить разрешение")
    w, h = map(int, sizes[-1])
    require(w >= 1280 and h >= 720, "Минимум 1280×720 пикселей")
    dpi = re.findall(r"density:\s*(\d+)", tv.shell("wm", "density"))
    info = {"model": tv.shell("getprop", "ro.product.model").strip(),
            "android": tv.shell("getprop", "ro.build.version.release").strip(),
            "api": tv.shell("getprop", "ro.build.version.sdk").strip(),
            "size": f"{w}×{h}", "dpi": int(dpi[-1]) if dpi else None}
    display = tv.shell("dumpsys", "display")
    rate = re.search(r"\b(?:mRefreshRate|refreshRate|renderFrameRate)[ =:]+([\d.]+)", display)
    if not rate:
        # Android 9 указывает частоту внутри списка режимов основного дисплея.
        mode = re.search(r'mBaseDisplayInfo=.*?uniqueId "local:0".*?\bmode (\d+),.*?modes \[([^\]]+)', display)
        if mode:
            rate = re.search(r"\bid=" + mode[1] + r",[^}]*\bfps=([\d.]+)", mode[2])
    info["hz"] = rate[1] if rate else None
    available = re.search(r"MemAvailable:\s*(\d+)", tv.shell("cat", "/proc/meminfo"))
    info["available_MiB"] = int(available[1]) // 1024 if available else None
    for package in (APP, PKG):
        version = re.search(r"\bversionName=([\w.+-]+)", tv.shell("dumpsys", "package", package))
        info[package] = version[1] if version else None
    return info


def frame(tv):
    try:
        return tv.frame(PKG)
    except CheckError:
        return None  # На части прошивок недоступны оконные счётчики.


def pss(tv, pid):
    try:
        return memory(tv.shell("dumpsys", "meminfo", PKG), PKG, pid)
    except CheckError:
        return None


class Smoke:
    def __init__(self, tv, folder, shots):
        self.tv, self.folder, self.shots = tv, folder, shots
        self.rows = []
        self.notes = []
        self.pid = self.process()
        self.current = None
        self.interrupted = False
        self.last_key = time.monotonic()

    def process(self):
        pid = self.tv.shell("pidof", PKG).strip()
        require(pid.isdigit(), "Ожидался один процесс debug")
        return int(pid)

    def guard(self):
        require(self.process() == self.pid, "Процесс приложения сменился")
        self.tv.foreground(PKG)

    def read(self):
        self.guard()
        xml = self.tv.call("shell", "-tt", "uiautomator", "dump", "/dev/tty")
        self.guard()
        return Screen(xml)

    def shot(self, name):
        if not self.shots:
            return
        self.guard()
        data = subprocess.run([self.tv.adb, "-s", self.tv.serial, "exec-out", "screencap", "-p"],
                              capture_output=True, timeout=20)
        require(data.returncode == 0, "Не удалось получить кадр")
        require(self.read().signature() == self.current.signature(), "Во время снимка сменился фокус")
        protected_shot(data.stdout, self.current, self.folder / f"{name}.png")

    def check_input(self):
        # Android 9 обычно отдаёт возраст последних событий, но не источник.
        # События после завершения собственного input означают посторонний ввод.
        dump = self.tv.shell("dumpsys", "input")
        queue = dump.partition("RecentQueue:")[2].splitlines()[1:11]
        ages = [float(m[1]) for line in queue if "KeyEvent(" in line
                for m in [re.search(r"age=([0-9.]+)ms", line)] if m]
        if ages:
            if min(ages) + 150 < (time.monotonic() - self.last_key) * 1000:
                self.interrupted = True
                raise CheckError("Обнаружено постороннее нажатие пульта")
        # При отсутствии очереди остаются проверка окна и сверка фокуса.

    def send(self, *codes):
        self.check_input()
        self.guard()
        self.sent = time.monotonic()
        self.tv.shell("input", "keyevent", *codes)
        self.last_key = time.monotonic()

    def press(self, key):
        verified = self.read()
        require(verified.signature() == self.current.signature(), "Фокус сменился до команды")
        if key == "OK":
            require(verified.at(None, HOME) or verified.at(0) or
                    (verified.at(1, ADDRESS) and "settings_hint_edit" in verified.labels),
                    "Потеряно подтверждение цели OK")
        if key in ("DOWN5", "UP5", "HOLD_UP", "HOLD_DOWN"):
            require(self.current.rail, "Быстрая навигация допустима только в меню разделов")
            if key.startswith("HOLD_"):
                self.send("--longpress", "KEYCODE_DPAD_" + key[5:])
            else:
                self.send(*(["KEYCODE_DPAD_" + key[:-1]] * 5))
            return
        code = {"OK": "DPAD_CENTER", "BACK": "BACK"}.get(key, "DPAD_" + key)
        self.send("KEYCODE_" + code)

    def step(self, name, key, index, *targets):
        before = frame(self.tv)
        self.press(key)
        result = self.read()
        if not result.at(index, *targets):
            # UI Automator может вернуть старый экран во время перехода.
            result = self.read()
        require(result.at(index, *targets), f"{name} — неожиданный экран или фокус")
        elapsed = round((time.monotonic() - self.sent) * 1000)
        self.current = result
        row = {"step": name, "observed_ms": elapsed}
        after = frame(self.tv)
        if before and after:
            try:
                total, jank, times = delta(before, after)
                row.update(frames=total, janky=jank, draw_ms=[round(t, 2) for t in times])
            except CheckError:
                pass
        self.rows.append(row)
        with (self.folder / "steps.jsonl").open("a") as out:
            print(json.dumps(row, ensure_ascii=False), file=out)
        print(f"{len(self.rows):3}  {name}", flush=True)

    def home(self):
        require(self.current.home, "Откройте главную debug-приложения и выберите «Настройки»")
        if not self.current.at(None, *MENU):
            self.step("В боковое меню", "LEFT", None)
        for _ in range(14):
            if self.current.at(None, HOME):
                return
            require(self.current.box[0] < self.current.width * .35, "Фокус вне меню главной")
            self.step("К настройкам", "DOWN", None)
        raise CheckError("Кнопка настроек не найдена")

    def scroll(self, index, target):
        for _ in range(10):
            if self.current.at(index, target):
                return
            old = self.current.signature()
            self.step("Прокрутка " + PANELS[index], "DOWN", index, "*")
            require(old != self.current.signature(), "Прокрутка остановилась до целевой строки")
        raise CheckError("Не достигнут конец панели")

    def keyboard(self):
        require(self.current.at(1, ADDRESS) and "settings_hint_edit" in self.current.labels,
                "Не подтверждено поле адреса")
        self.press("OK")
        self.wait_ime(True)
        self.send("KEYCODE_BACK")
        self.wait_ime(False)
        self.current = self.read()
        require(self.current.at(1, ADDRESS), "После закрытия клавиатуры потерян адрес")
        self.notes.append("Клавиатура открылась и закрылась без ввода")

    def wait_ime(self, expected):
        for _ in range(12):
            self.guard()
            flag = re.search(r"\bmInputShown=(true|false)", self.tv.shell("dumpsys", "input_method"))
            if flag and (flag[1] == "true") == expected:
                return
            time.sleep(.2)
        raise CheckError("Не подтверждено состояние клавиатуры")

    def tour(self, keyboard):
        self.home()
        self.shot("home")
        self.step("Первый вход", "OK", 0)
        self.shot("playback")
        self.step("Вход через OK", "OK", 0, *QUALITY)
        direction = "LEFT" if "480p" in self.current.active else "RIGHT"
        original = self.current.active.intersection(QUALITY)
        self.step("Качество", direction, 0, *(set(QUALITY) - original))
        self.step("Возврат к качеству", "RIGHT" if direction == "LEFT" else "LEFT", 0, *original)
        self.scroll(0, READY)
        self.shot("vimu")
        self.step("Назад к разделам", "BACK", 0)
        for index in range(1, 6):
            self.step("Раздел " + PANELS[index], "DOWN", index)
            self.shot(PANELS[index])
            self.step("Вход " + PANELS[index], "RIGHT", index, "*")
            if index == 1:
                require(self.current.at(1, "settings_torrserve_from_phone"), "Ожидался ввод с телефона")
                self.step("Проверить", "RIGHT", 1, "settings_torrserve_check_title")
                self.step("Поиск", "RIGHT", 1, "torr_search")
                self.step("Адрес", "DOWN", 1, ADDRESS)
                if keyboard:
                    self.keyboard()
                self.step("Возврат к поиску", "UP", 1, "torr_search")
            if index == 3:
                self.scroll(3, CHANNEL)
                self.shot("channel")
            self.step("В меню " + PANELS[index], "BACK", index)
        self.step("Вверх", "UP", 4)
        self.step("Вверх", "UP", 3)
        self.step("Восстановление строки", "RIGHT", 3, CHANNEL)
        self.step("Выход влево", "LEFT", 3)
        for index in (2, 1, 0):
            self.step("Вверх", "UP", index)

    def repeat(self, count):
        self.step("Возврат на главную", "BACK", None)
        for _ in range(count):
            self.home()
            self.step("Повторный вход", "OK", 0)
            self.step("Первая ↓", "DOWN", 1)
            self.step("Первая ↑", "UP", 0)
            self.step("Быстро вниз", "DOWN5", 5)
            self.step("Нижняя граница", "HOLD_DOWN", 5)
            self.step("Быстро вверх", "UP5", 0)
            self.step("Верхняя граница", "HOLD_UP", 0)
            self.step("Возврат на главную", "BACK", None)

    def report(self, status):
        lines = [f"# Настройки Android TV — {status}", "", *self.notes, "",
                 "Время от отправки команды до подтверждения в UI Automator.",
                 "Включает ADB, проверку окна и ожидание стабилизации. Это не задержка отрисовки.",
                 "", "| Шаг | N | Медиана, мс | Макс., мс | Janky / кадров |",
                 "|---|---:|---:|---:|---:|"]
        groups = defaultdict(list)
        for row in self.rows:
            groups[row["step"]].append(row)
        for name, steps in groups.items():
            times = [s["observed_ms"] for s in steps]
            jank = sum(s.get("janky", 0) for s in steps)
            total = sum(s.get("frames", 0) for s in steps)
            ratio = f"{jank}/{total} ({100*jank/total:.1f}%)" if total else "—"
            lines.append(f"| {name} | {len(times)} | {statistics.median(times)} | {max(times)} | {ratio} |")
        draws = sorted(t for row in self.rows for t in row.get("draw_ms", []))
        if draws:
            lines.extend(["", f"FrameStats, {len(draws)} кадров. Медиана {statistics.median(draws):.2f} мс, "
                          f"P95 {draws[(95*len(draws)-1)//100]} мс, максимум {max(draws)} мс."])
        lines.extend(["", "Учтены только интервалы с сопоставимыми счётчиками gfxinfo.",
                      "Прочерк означает отсутствие достоверной дельты. Снимки требуют визуальной проверки."])
        (self.folder / "report.md").write_text("\n".join(lines) + "\n")


def log_counts(tv, pid, since):
    if not re.fullmatch(r"\d\d-\d\d \d\d:\d\d:\d\d\.\d{3}", since):
        return "Журнал недоступен"
    try:
        log = tv.shell("logcat", "-d", "--pid=" + str(pid), "-T", "'" + since + "'", "-v", "brief")
    except CheckError:
        return "Журнал недоступен"
    patterns = ("FATAL EXCEPTION", "ANR in", "IllegalStateException", "FocusRequester",
                "Skipped [0-9]+ frames")
    return "Совпадения в logcat процесса (не исключают системные ANR): " + ", ".join(
        f"{p} — {len(re.findall(p, log))}" for p in patterns)


def run(tv, args, info):
    if args.shots:
        try:
            import PIL.Image  # noqa: F401
        except ImportError:
            raise CheckError("Для --shots нужен Pillow") from None
    if args.launch:
        audio = tv.shell("dumpsys", "audio")
        require(audio.strip() and "Permission Denial" not in audio and
                not re.search(r"\bstate[:=]\s*started\b", audio, re.I),
                "Возможно активное воспроизведение. Автозапуск отменён")
        tv.shell("am", "start", "-W", "-n", f"{PKG}/{APP}.MainActivity")
    tv.foreground(PKG)
    folder = ROOT / "tv-results/settings-physical" / datetime.now().strftime("%Y%m%d-%H%M%S-%f")
    folder.mkdir(parents=True)
    print(f"Материалы: {folder}", flush=True)
    (folder / "device.json").write_text(json.dumps(info, ensure_ascii=False, indent=2))
    smoke = Smoke(tv, folder, args.shots)
    status = "прервано"
    try:
        since = tv.shell("date", "'+%m-%d %H:%M:%S.000'").strip()
        smoke.notes.append(f"PSS до, КиБ: {pss(tv, smoke.pid)}")
        smoke.current = smoke.read()
        if args.tabs or args.restore_tabs:
            from settings_tv_tabs import Tabs
            Tabs(smoke).run(args.restart_debug, args.restore_tabs)
        else:
            smoke.notes.append("Проверка клавиатуры " + ("включена" if args.keyboard else "пропущена"))
            smoke.tour(args.keyboard)
            smoke.repeat(args.repeats)
        smoke.guard()
        smoke.notes.append(f"PSS после, КиБ: {pss(tv, smoke.pid)}")
        smoke.notes.append(log_counts(tv, smoke.pid, since))
        status = "маршрут пройден"
    except CheckError as error:
        smoke.notes.append(str(error))
        raise
    finally:
        smoke.report(status)
    print(status, "— отчёт в report.md")


def main():
    parser = argparse.ArgumentParser(prog="scripts/settings-tv-smoke.sh", description=__doc__,
        epilog="Для запуска подтвердите у владельца, что ТВ свободен. Без --launch начните на главной "
               "debug с видимым меню. Ctrl+C останавливает сценарий. Требуется Python 3.9+ и adb.")
    parser.add_argument("--serial", required=True, help="точный serial из adb devices -l")
    parser.add_argument("--install-debug", action="store_true",
                        help="с разрешения владельца установить готовый app-debug.apk через adb install -r")
    parser.add_argument("--run", action="store_true", help="с разрешения владельца отправлять команды пульта")
    parser.add_argument("--launch", action="store_true", help="открыть debug перед --run")
    parser.add_argument("--keyboard", action="store_true", help="открыть и закрыть клавиатуру без ввода")
    parser.add_argument("--shots", action="store_true", help="сохранить маскированные PNG с подписями (Pillow)")
    parser.add_argument("--repeats", type=int, choices=range(11), default=10, help="повторные обходы, по умолчанию 10")
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument("--tabs", action="store_true",
                       help="временно менять 6 вкладок и компактность, затем восстановить. Начать с «Новые»")
    modes.add_argument("--restore-tabs", type=Path, metavar="JSON",
                       help="восстановить вкладки и компактность по tabs-original.json этого ТВ")
    parser.add_argument("--restart-debug", action="store_true",
                        help="только с --tabs и отдельным разрешением на перезапуск debug")
    args = parser.parse_args()
    if args.restart_debug and not args.tabs:
        parser.error("--restart-debug требует --tabs")
    if args.tabs or args.restore_tabs:
        if not args.run or args.keyboard or args.repeats != 10:
            parser.error("Проверка вкладок требует --run без --keyboard и --repeats")
        if args.restore_tabs and (args.install_debug or not args.restore_tabs.is_file()):
            parser.error("Для восстановления нужен файл и уже установленный debug")
    if (args.launch or args.shots or args.keyboard) and not args.run:
        parser.error("--launch, --shots и --keyboard требуют --run")
    os.umask(0o077)
    adb = os.getenv("ADB", "adb")
    if args.install_debug:
        adb, tools = sdk_paths()
    tv = TV(adb, args.serial)
    info = device(tv)
    print(json.dumps(info, ensure_ascii=False, indent=2))
    if args.install_debug:
        apk = inspect_apk(ROOT / "app/build/outputs/apk/debug/app-debug.apk", tools, PKG)
        prepare(tv, {"debug": apk}, tools, install=True, run=False)
        info = device(tv)
    if args.run:
        require(info[PKG], "Нет установленного debug APK")
        run(tv, args, info)


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        sys.exit("Остановлено пользователем")
    except (OSError, subprocess.TimeoutExpired) as error:
        sys.exit("Ошибка ADB или локального файла: " + type(error).__name__)
    except CheckError as error:
        sys.exit("Остановлено: " + str(error))
