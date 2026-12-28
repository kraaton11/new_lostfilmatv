"""Проверка видимости меню через пульт. Вызывается из settings-tv-smoke.sh --run --tabs."""

import hashlib
import json
import re
import time

from tv_performance import APP, CheckError, require

PKG = APP + ".debug"
TABS = "settings_home_title"
SETTINGS = "home_nav_settings"
NEW = "home_mode_new"
SIGN_IN = "action_sign_in"
COMPACT = "home_nav_expand"
EXPANDED = "home_nav_collapse"
SEARCH = "home_nav_search"
UPDATE = "home_update_action"
RESUME = "resume_short"
ITEMS = ("home_mode_favorites", "home_mode_movies", "home_mode_series",
         "home_nav_schedule", "home_nav_history", "resume_filters")
ACTIONS = {*ITEMS, NEW, SIGN_IN, SEARCH, UPDATE, RESUME, SETTINGS, EXPANDED, COMPACT}
ALL = (True,) * 6
THREE = (True,) * 3 + (False,) * 3
NONE = (False,) * 6


class MissingFocus(CheckError):
    """После запуска debug первый кадр может ещё не иметь фокуса."""


def checked(node):
    require(node.get("checkable") == "true" and node.get("checked") in ("true", "false"),
            "Нет достоверного состояния переключателя")
    return node.get("checked") == "true"


def dialog(screen):
    require(screen.tabs, "Не найден диалог вкладок")
    rows = sorted(screen.buttons(), key=lambda row: row[2][1])
    require(len(rows) == 6, "Не видны все шесть вкладок")
    values, focus = [], None
    for i, (node, labels, _) in enumerate(rows):
        require(labels & set(ITEMS) == {ITEMS[i]} and node.get("enabled") == "true",
                "Изменился состав или порядок вкладок")
        values.append(checked(node))
        if node is screen.focus:
            focus = i
    require(focus is not None, "Нет фокуса на переключателе")
    return tuple(values), focus


def counter(screen):
    require(screen.at(3, TABS), "Ожидалась строка «Вкладки»")
    counts = [int(m[1]) for n in screen.focus.iter("node")
              for m in [re.fullmatch(r"([0-6]) (?:из|of) 6", n.get("text", ""))] if m]
    require(len(counts) == 1, "Невозможно прочитать счётчик вкладок")
    return counts[0]


def home_order(screen):
    require(screen.home, "Нет главного меню")
    rows = sorted((box[1], key) for _, labels, box in screen.buttons()
                  if box[0] < screen.width * .2 for key in labels & ACTIONS)
    keys = [key for _, key in rows]
    require(len(keys) == len(set(keys)) and NEW in keys and SEARCH in keys and SETTINGS in keys
            and (COMPACT in keys) != (EXPANDED in keys), "Не удалось определить состав меню")
    return keys


def expected_order(values, authenticated, compact, actual):
    fav, movies, series, schedule, history, filters = ITEMS
    visible = {item for item, enabled in zip(ITEMS, values) if enabled}
    if not authenticated:
        visible.difference_update((fav, history))
        visible.add(SIGN_IN)
    visible.update((NEW, SEARCH, SETTINGS, COMPACT if compact else EXPANDED))
    visible.update({RESUME, UPDATE}.intersection(actual))
    return [key for key in (NEW, fav, movies, series, RESUME, schedule, history, SIGN_IN,
                            SEARCH, UPDATE, filters, SETTINGS, EXPANDED, COMPACT) if key in visible]


class Tabs:
    def __init__(self, smoke):
        self.s = smoke
        self.tv = smoke.tv
        self.device = hashlib.sha256(self.tv.serial.encode()).hexdigest()
        self.backup = smoke.folder / "tabs-original.json"
        self.changed = False

    @property
    def screen(self):
        return self.s.current

    def note(self, text):
        print(text, flush=True)
        self.s.notes.append(text)
        with (self.s.folder / "tabs.log").open("a") as out:
            print(text, file=out)

    def key(self, key):
        self.s.send("KEYCODE_BACK" if key == "BACK" else "KEYCODE_DPAD_" + key)
        self.s.current = self.s.read()

    def ok(self, permitted, *, changes=False):
        # Никакого OK по координатам или после неподтверждённого нажатия.
        live = self.s.read()
        require(live.signature() == self.screen.signature() and permitted(live),
                "Цель OK изменилась, ввод прекращён")
        if changes:
            self.changed = True
        self.key("CENTER")

    def open_dialog(self):
        self.s.home()
        self.ok(lambda ui: ui.at(None, SETTINGS))
        for i in range(3):
            require(self.screen.at(i), "Неожиданный раздел настроек")
            self.key("DOWN")
        require(self.screen.at(3), "Не выбран «Интерфейс»")
        self.key("RIGHT")
        require(self.screen.at(3, "settings_theme_pick_title"), "Не подтверждена строка темы")
        self.key("DOWN")
        total = counter(self.screen)
        self.ok(lambda ui: counter(ui) == total)
        values, index = dialog(self.screen)
        require(index == 0 and sum(values) == total, "Счётчик или начальный фокус не совпал")
        return values

    def close_dialog(self, values):
        require(dialog(self.screen)[0] == values, "Изменились переключатели")
        self.key("BACK")
        require(counter(self.screen) == sum(values), "Счётчик или возврат фокуса не совпал")
        self.key("BACK")
        require(self.screen.at(3), "Не удалось вернуться к разделам")
        self.key("BACK")
        require(self.screen.at(None, SETTINGS), "Нет возврата к настройкам на главной")

    def apply(self, wanted, compact):
        values, index = dialog(self.screen)
        for i, enabled in enumerate(wanted):
            if enabled == values[i]:
                continue
            while index != i:
                direction = 1 if i > index else -1
                self.key("DOWN" if direction == 1 else "UP")
                index += direction
                require(dialog(self.screen) == (values, index), "Сбой перемещения по вкладкам")
            self.ok(lambda ui: dialog(ui) == (values, i), changes=True)
            values = values[:i] + (enabled,) + values[i+1:]
            require(dialog(self.screen) == (values, i), "Переключатель или фокус не сохранился")
        self.close_dialog(wanted)
        if (COMPACT in home_order(self.screen)) != compact:
            self.key("DOWN")
            button = EXPANDED if compact else COMPACT
            self.ok(lambda ui: ui.at(None, button), changes=True)
            require(self.screen.at(None, COMPACT if compact else EXPANDED),
                    "Не подтверждён режим компактности")
            self.key("UP")
            require(self.screen.at(None, SETTINGS), "Не удалось вернуться к настройкам")

    def verify(self, name, values, compact, reverse):
        actual = home_order(self.screen)
        require(actual == expected_order(values, self.authenticated, compact, actual),
                "Состав или порядок кнопок главного меню не совпадает")
        self.s.shot(name)
        # Проверяем реальное кольцо по фокусу, включая необязательные кнопки.
        start = actual.index(SETTINGS)
        for step in range(1, len(actual) + 1):
            self.key("UP" if reverse else "DOWN")
            expected = actual[(start + (-step if reverse else step)) % len(actual)]
            require(self.screen.at(None, expected), f"Фокус не перешёл на {expected}")
        self.note(f"{name} — состав и обход проверены, вкладок включено {sum(values)}/6")

    def restart(self):
        require(self.screen.at(None, SETTINGS), "Перезапуск разрешён только с главной")
        self.s.check_input()
        self.s.guard()
        self.tv.check_target()
        old = self.s.pid
        self.tv.shell("am", "start", "-W", "-S", "-n", f"{PKG}/{APP}.MainActivity")
        self.s.pid = self.s.process()
        require(self.s.pid != old, "PID после перезапуска не изменился")
        for attempt in range(3):
            try:
                self.s.current = self.s.read()
            except MissingFocus:
                if attempt == 2:
                    raise
            else:
                if self.screen.home:
                    self.s.home()
                    return
            time.sleep(.5)
        raise CheckError("После перезапуска нет главного меню")

    def restore(self, saved):
        values, compact = saved
        if self.screen.home:
            self.open_dialog()
        self.apply(values, compact)
        require(self.open_dialog() == values, "Исходные вкладки не восстановлены")
        self.close_dialog(values)
        require((COMPACT in home_order(self.screen)) == compact, "Не восстановлена компактность")
        self.changed = False
        self.note("Исходные шесть переключателей и компактность восстановлены и проверены")

    def run(self, restart, recover):
        if recover:
            try:
                data = json.loads(recover.read_text())
                values, compact = tuple(data["tabs"]), data["compact"]
                require(data["target"] == self.device and len(values) == 6
                        and all(type(v) is bool for v in (*values, compact)),
                        "Файл не принадлежит этому ТВ или повреждён")
            except (ValueError, TypeError, KeyError):
                raise CheckError("Некорректный файл восстановления") from None
            self.restore((values, compact))
            return

        self.s.home()
        initial = home_order(self.screen)
        require(any(NEW in labels and checked(node) for node, labels, box in self.screen.buttons()
                    if box[0] < self.screen.width * .2),
                "Перед проверкой выберите «Новые», затем наведите фокус на «Настройки»")
        self.authenticated = SIGN_IN not in initial
        self.note("Режим меню: " + ("аккаунт" if self.authenticated else "гость"))
        compact = COMPACT in initial
        values = self.open_dialog()
        require(initial == expected_order(values, self.authenticated, compact, initial),
                "Начальное меню не соответствует настройкам")
        self.backup.write_text(json.dumps(dict(target=self.device, tabs=values, compact=compact)))
        self.note("Исходные параметры сохранены в tabs-original.json")
        scenarios = [("all", ALL, False), ("three", THREE, False),
                     ("none", NONE, False), ("compact", THREE, True)]
        try:
            for i, (name, target, mode) in enumerate(scenarios):
                if i:
                    self.open_dialog()
                self.apply(target, mode)
                self.verify(name, target, mode, reverse=bool(i % 2))
            if restart:
                self.restart()
                require(COMPACT in home_order(self.screen), "Сброс компактности при перезапуске")
                require(self.open_dialog() == THREE, "Сброс вкладок при перезапуске")
                self.close_dialog(THREE)
                self.verify("restart", THREE, True, reverse=False)
            else:
                self.note("Перезапуск debug пропущен")
        except CheckError:
            if self.changed and not self.s.interrupted:
                live = self.s.read()
                if live.signature() == self.screen.signature() and (live.home or live.tabs):
                    self.restore((values, compact))
            raise
        else:
            self.restore((values, compact))
        finally:
            if self.changed:
                self.note(f"Восстановление не подтверждено. С главной: --restore-tabs {self.backup}")
