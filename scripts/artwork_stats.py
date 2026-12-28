"""Interactive Android TV artwork measurements. Python 3.10+, standard library only."""

import argparse
import re
import subprocess
from dataclasses import dataclass
from pathlib import Path
from uuid import UUID

PACKAGE = "com.kraat.lostfilmnewtv.debug"
ROUTE = "Новинки → 20 карточек вправо → каталог → избранное → Новинки → исходная карточка"
KINDS = ("Постеры", "Фоны", "Прочие")
FIELDS = "start ram disk network local error cancel http bytes missing repeat failure fallback partial unread".split()
MIB = 1024**2


@dataclass
class Snapshot:
    process: UUID
    size: int
    limit: int
    calls: int
    rows: list[list[int]]

    def busy(self):
        return self.calls or any(row[0] != sum(row[1:7]) for row in self.rows)


def parse(output):
    try:
        payload, = re.findall(r'Broadcast completed: result=0, data="LF1 ([0-9a-f ,\-]+)"', output)
        process, size, limit, calls, *groups = payload.split()
        rows = [list(map(int, group.split(","))) for group in groups]
        if len(rows) != len(KINDS) or any(len(row) != len(FIELDS) or min(row) < 0 for row in rows):
            raise ValueError
        if int(size) < 0 or int(limit) <= 0 or int(calls) < 0:
            raise ValueError
        return Snapshot(UUID(process), int(size), int(limit), int(calls), rows)
    except ValueError:
        raise ValueError("Нет полного снимка LF1. Проверьте запуск debug-приложения.") from None


def capture(serial):
    command = ["adb", "-s", serial, "shell", "am", "broadcast", "--receiver-registered-only",
               "-a", PACKAGE + ".ARTWORK", "-p", PACKAGE]
    try:
        return parse(subprocess.check_output(command, timeout=20, text=True, stderr=subprocess.DEVNULL))
    except (OSError, subprocess.SubprocessError):
        raise ValueError("Сбой ADB или таймаут.") from None


def delta(start, end):
    if start.process != end.process:
        raise ValueError("Сменился процесс во время прохода.")
    if start.busy() or end.busy():
        raise ValueError("На границе прохода есть незавершённые запросы.")
    rows = [[b - a for a, b in zip(before, after)] for before, after in zip(start.rows, end.rows)]
    if start.limit != end.limit or any(min(row) < 0 or row[9] > row[7] or row[10] > row[9] for row in rows):
        raise ValueError("Нарушена согласованность счётчиков.")
    if not sum(row[0] for row in rows):
        raise ValueError("Нет запросов Coil.")
    return rows


def line(name, row):
    start, ram, disk, network, local, error, cancel, http, size, missing, repeat, failure, fallback, partial, unread = row
    total = ram + disk + network
    hit = f"{100 * (ram + disk) / total:.1f}%" if total else "—"
    return (f"| {name} | {start} | {ram} | {disk} | {network} | {local} | {hit} | {http} | "
            f"{size} | {size / MIB:.3f} | {missing} | {repeat} | {failure} | {cancel} | "
            f"{fallback} | {error} | {partial} | {unread} |")


def report(passes):
    lines = ["# Кеш изображений LostFilm", "", ROUTE, "",
             "Попадания = (RAM + диск) / (RAM + диск + сеть). Повторы 404 считаются с запуска процесса.",
             "HTTP учитывает каждый обмен. Байты относятся к завершённым телам OkHttp до распаковки.",
             "При сбое чтения объём может быть занижен. Ошибки Coil и HTTP могут пересекаться.", ""]
    baseline = previous = None
    for number, item in enumerate(passes, 1):
        lines += [f"## Проход {number}", ""]
        if isinstance(item, str):
            lines += ["**Неполные данные.** " + item, ""]
            continue
        start, end = item
        if previous and previous != start.process:
            lines += ["**Между проходами сменился процесс. Сравнение начато заново.**", ""]
            baseline = None
        previous = end.process
        try:
            rows = delta(start, end)
        except ValueError as exc:
            lines += [f"**Неполные данные.** {exc}", ""]
            baseline = None
            continue
        total = list(map(sum, zip(*rows)))
        lines += [f"Общий диск, МиБ {start.size/MIB:.3f} → {end.size/MIB:.3f} из {end.limit/MIB:.3f} "
                  f"({start.size} → {end.size} из {end.limit} байт).", "",
                  "| Тип | Coil | RAM | Диск | Сеть | Лок. | Попадания | HTTP | Байт | МиБ | 404 | "
                  "Повтор 404 | Прочие сетевые | Отмена | Резерв | Ошибки Coil | Сбои чтения | Не дочитано |",
                  "|" + "---|" * 18]
        lines.extend(line(name, row) for name, row in zip(KINDS, rows))
        lines += [line("Всего", total), ""]
        if total[-1]:
            lines += ["**Часть тел не дочитана.** Сравниваются только прочитанные байты.", ""]
        if total[-2]:
            lines += ["**Неполные данные о байтах.** Сравнение пропущено.", ""]
        elif baseline:
            first, http, size = baseline
            change = f" ({100*(total[8]-size)/size:+.1f}%)" if size else ""
            lines += [f"К проходу {first} HTTP {total[7]-http:+d}, "
                      f"трафик {(total[8]-size)/MIB:+.3f} МиБ{change}.", ""]
        else:
            baseline = number, total[7], total[8]
    return "\n".join(lines)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("-s", "--serial", required=True)
    parser.add_argument("-n", "--passes", type=int, default=3)
    parser.add_argument("-o", "--output", type=Path, default=Path("artwork-report.md"))
    args = parser.parse_args()
    if args.passes < 1:
        parser.error("Нужен хотя бы один проход")
    if args.output.exists():
        parser.error("Выберите новое имя отчёта")
    passes = []
    print(ROUTE)
    for number in range(1, args.passes + 1):
        try:
            input(f"Проход {number}. Дождитесь загрузки на исходной карточке. Enter для старта ")
            start = capture(args.serial)
            if start.busy():
                raise ValueError("На старте есть незавершённые запросы.")
            input("Пройдите маршрут и дождитесь загрузки. Enter для завершения ")
            end = capture(args.serial)
            passes.append((start, end))
        except ValueError as exc:
            passes.append(str(exc))
        except (EOFError, KeyboardInterrupt):
            passes.append("Замер прерван.")
            args.output.write_text(report(passes), encoding="utf-8")
            return
        result = report(passes)
        args.output.write_text(result, encoding="utf-8")
        print(result.split("## Проход ")[-1])
    print(args.output)


if __name__ == "__main__":
    main()
