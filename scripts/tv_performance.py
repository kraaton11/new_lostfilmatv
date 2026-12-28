"""Локальное сравнение прогретых сборок LostFilm на Android TV."""

import argparse
import csv
import hashlib
import math
import os
import re
import statistics
import subprocess
import sys
import tempfile
import time
import xml.etree.ElementTree as ET
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
APP = "com.kraat.lostfilmnewtv"
PACKAGES = {"debug": APP + ".debug", "release": APP}
MODES = ("Новые", "Избранное", "Фильмы", "Сериалы")
# Число переходов вниз, целевой шаг в мс, долгое нажатие.
SCENARIOS = {"down": (1, 0, False), "hold": (1, 0, True),
             **{f"triple-{ms}": (3, ms, False) for ms in (150, 250, 350)}}


class CheckError(Exception):
    pass


def require(condition, message):
    if not condition:
        raise CheckError(message)


def command(*args, timeout=40):
    # В выводе ADB могут быть адреса и данные аккаунта. Не копировать его в отчёт.
    result = subprocess.run(args, capture_output=True, timeout=timeout)
    if result.returncode:
        action = args[3] if args[1] == "-s" else args[1]
        raise CheckError(f"Ошибка команды {Path(args[0]).name} {action}, код {result.returncode}")
    return result.stdout.decode(errors="replace")


def field(text, pattern, name):
    match = re.search(pattern, text, re.M)
    require(match, f"Не найдено поле {name}")
    return match.group(1)


@dataclass
class Snapshot:
    identity: tuple
    total: int
    jank: int
    frames: dict
    excluded: int


def snapshot(text, package):
    parts = text.split("---PROFILEDATA---")
    require(len(parts) == 3, "Нужен один блок PROFILEDATA")
    head, data, _ = parts
    owner = field(head, r"Graphics info for pid (\d+ \[[^\]]+\])", "PID")
    require(owner.endswith(f"[{package}]"), "Другой пакет в gfxinfo")
    require(len(re.findall(r"^Window:", head, re.M)) == 1, "Неоднозначное окно")
    process, window = head.split("Window:", 1)
    title = window.strip().splitlines()[0]
    require(title.startswith(f"{package}/{APP}.MainActivity"), "Ожидалось окно MainActivity")
    since = tuple(field(section, r"^Stats since:\s*(\d+)", "Stats since")
                  for section in (process, window))
    total = int(field(window, r"^Total frames rendered:\s*(\d+)", "Total frames"))
    jank = int(field(window, r"^Janky frames:\s*(\d+)", "Janky frames"))
    frames, excluded = {}, 0
    rows = csv.DictReader(data.strip().splitlines())
    for row in rows:
        try:
            flags, start, end = (int(row[key]) for key in ("Flags", "IntendedVsync", "FrameCompleted"))
        except (KeyError, ValueError, TypeError):
            raise CheckError("Некорректные столбцы framestats") from None
        if flags or not 0 < start <= end < 2**63 - 1:
            excluded += 1
        else:
            frames[start] = (end - start) / 1e6
    return Snapshot((int(owner.split()[0]), title, since), total, jank, frames, excluded)


def delta(before, after):
    require(before.identity == after.identity, "Изменились PID, окно или Stats since")
    require(before.frames.keys() & after.frames.keys(), "Нет перекрытия буфера кадров")
    total, jank = after.total - before.total, after.jank - before.jank
    require(total > 0 and 0 <= jank <= total, "Некорректные дельты gfxinfo")
    last = max(before.frames)
    times = [ms for start, ms in after.frames.items() if start > last]
    require(times, "Нет новых завершённых кадров")
    return total, jank, times


def memory(text, package, pid):
    require(f"MEMINFO in pid {pid} [{package}]" in text, "Изменился PID meminfo")
    return int(field(text, r"^\s*TOTAL(?: PSS)?:?\s+(\d+)", "PSS"))


def metrics(times, hz):
    values = sorted(times)
    n = len(values)
    return {"n": n, **{f"p{p}_ms": round(values[math.ceil(p * n / 100) - 1], 3)
                      for p in (50, 95, 99)}, "max_ms": round(values[-1], 3),
            "over_budget": sum(t > 1000 / hz for t in values),
            "over_700": sum(t > 700 for t in values)}


def check_mode(xml, package, mode):
    start, end = xml.find("<hierarchy"), xml.rfind("</hierarchy>")
    require(0 <= start < end, "Нет дерева UI Automator")
    try:
        nodes = ET.fromstring(xml[start:end + len("</hierarchy>")])
    except ET.ParseError:
        raise CheckError("Неполное дерево UI Automator") from None
    selected = [node for node in nodes.iter("node") if node.get("package") == package
                and (node.get("selected") == "true" or
                     (node.get("checkable") == "true" and node.get("checked") == "true"))
                and any(label.get("package") == package and
                        mode in (label.get("content-desc"), label.get("text"))
                        for label in node.iter("node"))]
    require(len(selected) == 1, f"Не подтверждён раздел «{mode}». Проверьте меню и фокус")


@dataclass
class Apk:
    path: Path
    package: str
    version: int
    signers: set
    sha: str


def inspect_apk(path, build_tools, expected):
    require(path.is_file(), f"Отсутствует {path.name}")
    info = command(build_tools / "aapt", "dump", "badging", path)
    package = field(info, r"^package: name='([^']+)'", "пакет APK")
    require(package == expected, f"Неверный пакет APK, ожидался {expected}")
    version = int(field(info, r"versionCode='(\d+)'", "versionCode"))
    certs = command(build_tools / "apksigner", "verify", "--print-certs", path)
    signers = set(re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([a-fA-F0-9]{64})$", certs, re.M))
    require(signers, "Не удалось проверить сертификат APK")
    return Apk(path, package, version, signers, hashlib.sha256(path.read_bytes()).hexdigest())


def sdk_paths():
    local = ROOT / "local.properties"
    config = local.read_text() if local.is_file() else ""
    sdk = os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT")
    sdk = Path(sdk or field(config, r"^sdk.dir=(.+)$", "sdk.dir"))
    versions = [p for p in (sdk / "build-tools").glob("*")
                if re.fullmatch(r"\d+\.\d+\.\d+", p.name)
                and all((p / tool).is_file() for tool in ("aapt", "apksigner"))]
    require(versions, "Нужны Android SDK Build Tools с aapt и apksigner")
    return sdk / "platform-tools/adb", max(versions, key=lambda p: tuple(map(int, p.name.split("."))))


class TV:
    def __init__(self, adb, serial):
        self.adb, self.serial = adb, serial

    def call(self, *args):
        return command(self.adb, "-s", self.serial, *args, timeout=120)

    def shell(self, *args):
        return self.call("shell", *args)

    def check_target(self):
        devices = command(self.adb, "devices", "-l").splitlines()
        targets = [line.split() for line in devices if line.startswith(self.serial + " ")
                   or line.startswith(self.serial + "\t")]
        require(len(targets) == 1 and targets[0][1:2] == ["device"], "Целевой ADB недоступен")
        features = self.shell("pm", "list", "features")
        require("feature:android.software.leanback" in features or
                "feature:android.hardware.type.television" in features, "Цель не распознана как Android TV")

    def installed(self, package, tools):
        packages = self.shell("pm", "list", "packages").splitlines()
        require("package:android" in packages, "Нет достоверного списка пакетов")
        if f"package:{package}" not in packages:
            return None
        paths = self.shell("pm", "path", package).splitlines()
        require(len(paths) == 1 and paths[0].startswith("package:/"),
                f"{package} имеет несколько APK или путь недоступен")
        with tempfile.TemporaryDirectory() as folder:
            copy = Path(folder) / "installed.apk"
            self.call("pull", paths[0][8:], copy)
            return inspect_apk(copy, tools, package)

    def foreground(self, package):
        focus = field(self.shell("dumpsys", "window", "windows"),
                      r"mCurrentFocus=(.*)$", "mCurrentFocus")
        activity = re.escape(f"{package}/{APP}.MainActivity")
        require(re.search(rf" {activity}(?:[ }}]|$)", focus), "Фокус вне целевого приложения")

    def mode(self, package, index):
        self.foreground(package)
        # Терминал позволяет прочитать XML без сохранения файла на ТВ.
        xml = self.call("shell", "-tt", "uiautomator", "dump", "/dev/tty")
        check_mode(xml, package, MODES[index])
        self.foreground(package)

    def frame(self, package):
        return snapshot(self.shell("dumpsys", "gfxinfo", package, "framestats"), package)

    def key(self, package, direction, hold=False, deadline=None):
        self.foreground(package)
        if deadline is not None:
            time.sleep(max(0, deadline - time.monotonic()))
        sent = time.monotonic()
        self.shell("input", "keyevent", *(["--longpress"] if hold else []), "KEYCODE_DPAD_" + direction)
        return sent


def prepare(tv, apks, tools, install, run):
    tv.check_target()
    pending = []
    # Проверить обе подписи до первой установки, включая конфликт релизного ключа.
    for apk in apks.values():
        old = tv.installed(apk.package, tools)
        if old:
            require(old.signers == apk.signers, f"{apk.package}: конфликт подписей")
            require(old.version <= apk.version, f"{apk.package}: на ТВ более новая версия")
            if old.sha == apk.sha:
                print(f"{apk.package} совпадает")
                continue
        print(f"{apk.package} требует {'обновления' if old else 'установки'}")
        pending.append(apk)
    if not install:
        require(not run or not pending, "APK на ТВ не совпадают. Запуск отменён")
        return
    for apk in pending:
        tv.check_target()
        require(hashlib.sha256(apk.path.read_bytes()).hexdigest() == apk.sha,
                "Локальный APK изменился во время проверки")
        result = tv.call("install", "-r", apk.path)
        require("Success" in result.splitlines(), f"Не установлено {apk.package}")
        actual = tv.installed(apk.package, tools)
        require(actual and actual.sha == apk.sha, "APK после установки не совпадает")


def device_steps(text):
    queue = text.split("RecentQueue:")[-1].splitlines()[1:11]
    events = [line for line in queue if "Event(" in line][-6:]
    require(len(events) == 6, "Нет трёх нажатий в RecentQueue")
    ages = []
    for i, line in enumerate(events):
        action = "UP" if i % 2 else "DOWN"
        require(f"action={action}," in line and "keyCode=20," in line and "repeatCount=0)" in line,
                "Неожиданное событие RecentQueue")
        if not i % 2:
            ages.append(float(field(line, r"age=([\d.]+)ms", "age")))
    require(ages[0] < 10000, "Устаревшая очередь ввода")
    return [round(a - b) for a, b in zip(ages, ages[1:])]


def traverse(tv, package, scenario):
    count, step, hold = SCENARIOS[scenario]
    if step and getattr(tv, "dex", None):
        tv.foreground(package)
        tv.shell(f"CLASSPATH={tv.dex}", "app_process", "/", "TvTriple", str(step))
        time.sleep(3)
        return device_steps(tv.shell("dumpsys", "input"))
    sent = []
    for _ in range(count):
        deadline = sent[-1] + step / 1000 if sent else None
        sent.append(tv.key(package, "DOWN", hold, deadline))
    time.sleep(3)
    return [round((b - a) * 1000) for a, b in zip(sent, sent[1:])]


def rewind(tv, package, scenario):
    count = SCENARIOS[scenario][0]
    tv.mode(package, count)
    for _ in range(count):
        tv.key(package, "UP")
        time.sleep(1.5)
    tv.mode(package, 0)


def measure(tv, variant, package, scenario, repeat, hz):
    time.sleep(1)
    before = tv.frame(package)
    pid = before.identity[0]
    start = datetime.now(timezone.utc).isoformat(timespec="milliseconds")
    steps = traverse(tv, package, scenario)
    after = tv.frame(package)
    total, jank, times = delta(before, after)
    pss = memory(tv.shell("dumpsys", "meminfo", str(pid)), package, pid)
    rewind(tv, package, scenario)
    return {"variant": variant, "scenario": scenario, "repeat": repeat, "utc": start,
            "pid": pid, "hz": hz, "steps_ms": "/".join(map(str, steps)),
            "tempo_ok": all(abs(ms - SCENARIOS[scenario][1]) <= 30 for ms in steps),
            "jank": jank, "total": total, "excluded_after": after.excluded,
            **metrics(times, hz), "pss_kb": pss, "frames_ms": times}


def report(folder, apks, rows, hz, repeats, device=False):
    lines = ["# Переключение разделов на Android TV", "",
             f"Частота по данным оператора {hz:g} Гц. План по {repeats} повторов. "
             "В таблице только парные повторы с отклонением шага отправки до 30 мс.",
             "P50/P95/P99 рассчитаны по объединённым кадрам каждого сценария. "
             "PSS — медиана после перехода. Jank взят из дельт счётчиков окна.",
             "Шаг по RecentQueue ТВ, время обработки в UI неизвестно." if device else
             "Интервалы команд на компьютере не измеряют время обработки клавиш на ТВ.", ""]
    for variant, apk in apks.items():
        lines.append(f"- {variant} · {apk.package} · versionCode {apk.version} · SHA-256 `{apk.sha}`")
    lines.extend(["", "| Сценарий | APK | Повторы | Jank / всего | % | N | P50 / P95 / P99, мс | "
                  "Макс., мс | Сверх бюджета | >700 мс | PSS, КБ |",
                  "|---|---|---|---|---|---|---|---|---|---|---|"])
    complete = True
    for scenario in SCENARIOS:
        groups = {variant: {r["repeat"]: r for r in rows if r["scenario"] == scenario
                            and r["variant"] == variant and r["tempo_ok"]} for variant in apks}
        pairs = set.intersection(*(set(group) for group in groups.values()))
        if len(pairs) < repeats:
            complete = False
        for variant, group in groups.items():
            if not pairs:
                lines.append(f"| {scenario} | {variant} | 0 | — | — | — | — | — | — | — | — |")
                continue
            samples = [group[i] for i in pairs]
            stats = metrics([t for r in samples for t in r["frames_ms"]], hz)
            jank = sum(r["jank"] for r in samples)
            total = sum(r["total"] for r in samples)
            pss = statistics.median(r["pss_kb"] for r in samples)
            lines.append(f"| {scenario} | {variant} | {len(pairs)} | {jank}/{total} | "
                         f"{100*jank/total:.1f} | {stats['n']} | {stats['p50_ms']} / "
                         f"{stats['p95_ms']} / {stats['p99_ms']} | {stats['max_ms']} | "
                         f"{stats['over_budget']} | {stats['over_700']} | {pss:g} |")
    if not complete:
        lines.extend(["", "**Неполный прогон.** Проверьте количество пар и интервалы в samples.csv."])
    (folder / "report.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    return complete


def benchmark(tv, apks, hz, repeats, auto=False):
    out = ROOT / "tv-results"
    out.mkdir(exist_ok=True)
    folder = Path(tempfile.mkdtemp(prefix="comparison-", dir=out))
    print(f"Отчёт в {folder}")
    rows = []
    with (folder / "samples.csv").open("w", newline="", encoding="utf-8") as stream:
        try:
            for variant, apk in apks.items():
                tv.check_target()
                package = apk.package
                tv.shell("am", "start", "-W", "-n", f"{package}/{APP}.MainActivity")
                if auto:
                    time.sleep(10)
                else:
                    input(f"{variant} — поставьте фокус на первый постер в разделе «Новые» "
                          "и нажмите Enter на компьютере. ")
                tv.mode(package, 0)
                for scenario in SCENARIOS:
                    print(f"{variant} · {scenario} · прогрев и {repeats} повторов", flush=True)
                    traverse(tv, package, scenario)
                    rewind(tv, package, scenario)
                    for i in range(1, repeats + 1):
                        row = measure(tv, variant, package, scenario, i, hz)
                        if not rows:
                            writer = csv.DictWriter(stream, fieldnames=list(row))
                            writer.writeheader()
                        writer.writerow(row)
                        stream.flush()
                        rows.append(row)
        finally:
            complete = report(folder, apks, rows, hz, repeats, bool(getattr(tv, "dex", None)))
    require(complete, "Часть повторов вне допуска ADB, см. report.md и samples.csv")


def main():
    parser = argparse.ArgumentParser(prog="scripts/tv-performance-check.sh", description=__doc__)
    parser.add_argument("--build", action="store_true", help="собрать оба APK через ./gradlew")
    parser.add_argument("--serial", help="точный serial Android TV для проверки установленных APK")
    parser.add_argument("--install", action="store_true", help="установить или обновить несовпадающие APK")
    parser.add_argument("--run", action="store_true", help="запустить обе сборки и отправлять команды пульта")
    parser.add_argument("--auto", action="store_true", help="обе сборки уже открываются на первом постере, без Enter")
    parser.add_argument("--device-steps", action="store_true",
                        help="тройки через временный DEX и RecentQueue на API 28")
    parser.add_argument("--hz", type=float, help="текущая частота дисплея, Гц")
    parser.add_argument("--repeats", type=int, default=10, help="число повторов, по умолчанию 10")
    args = parser.parse_args()
    if args.auto and not args.run:
        parser.error("--auto используется вместе с --run")
    if (args.install or args.run) and not args.serial:
        parser.error("--install и --run требуют --serial")
    if args.run and not (args.hz and 0 < args.hz <= 500 and args.repeats >= 1):
        parser.error("укажите положительную частоту --hz и число повторов --repeats")
    if args.build:
        command("./gradlew", "-q", "--console=plain", "assembleDebug", "assembleRelease", timeout=1800)
    adb, tools = sdk_paths()
    apks = {}
    for variant, package in PACKAGES.items():
        path = ROOT / f"app/build/outputs/apk/{variant}/app-{variant}.apk"
        apks[variant] = inspect_apk(path, tools, package)
        print(f"{variant} · {package} · SHA-256 {apks[variant].sha}")
    if args.serial:
        tv = TV(adb, args.serial)
        prepare(tv, apks, tools, args.install, args.run)
        if args.run:
            if not args.device_steps:
                return benchmark(tv, apks, args.hz, args.repeats, args.auto)
            require(tv.shell("getprop", "ro.build.version.sdk").strip() == "28", "Нужен API 28")
            jar = tools.parent.parent / "platforms/android-28/android.jar"
            with tempfile.TemporaryDirectory() as tmp:
                command("javac", "--release", "8", "-cp", jar, "-d", tmp, ROOT / "scripts/TvTriple.java")
                command(tools / "d8", "--min-api", "28", "--output", tmp, Path(tmp) / "TvTriple.class")
                tv.dex = tv.shell("mktemp", "/data/local/tmp/triple.XXXXXX").strip()
                require(re.fullmatch(r"/data/local/tmp/triple\.[a-zA-Z0-9]+", tv.dex), "Путь DEX")
                try:
                    tv.call("push", Path(tmp) / "classes.dex", tv.dex)
                    benchmark(tv, apks, args.hz, args.repeats, args.auto)
                finally:
                    tv.shell("rm", tv.dex)


if __name__ == "__main__":
    try:
        main()
    except (CheckError, OSError, subprocess.TimeoutExpired, EOFError, KeyboardInterrupt) as exc:
        sys.exit(f"Проверка прервана. {exc or 'Нет подтверждения'}")
