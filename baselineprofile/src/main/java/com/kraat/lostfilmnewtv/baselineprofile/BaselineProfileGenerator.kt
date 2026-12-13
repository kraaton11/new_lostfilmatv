package com.kraat.lostfilmnewtv.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Генерирует baseline-профиль приложения: холодный старт до главной ленты,
 * прокрутка карточек D-pad и открытие деталей первого релиза (без сети —
 * по уже загруженному кешу устройства).
 *
 * Запуск на реальном Android TV устройстве:
 * `./gradlew :app:generateBaselineProfile`
 *
 * Результат пишется плагином в `app/src/main/generated/baselineProfiles/baseline-prof.txt`.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun generate() {
        baselineProfileRule.collect(
            packageName = APP_PACKAGE,
            includeInStartupProfile = true,
            filterPredicate = { rule ->
                "\$r8\$" !in rule && "\$\$ExternalSynthetic" !in rule && "\$\$Lambda" !in rule
            },
        ) {
            val device = UiDevice.getInstance()

            // Холодный старт: пропускаем экран инициализации темы и настроек.
            pressHome()
            startActivityAndWait()

            // Главная лента грузится из кеша/пустой: ждём хотя бы заголовок режима.
            device.waitForWindowUpdate(null, TIMEOUT_MS)
            device.wait(Until.hasObject(By.text("Новинки")), TIMEOUT_MS)

            // Прокрутка карточек вправо — горячий путь HomeRail и подсветки Hero.
            val rail = device.findObject(By.descContains("poster:"))
                ?: device.findObject(By.res(APP_PACKAGE, "poster"))
            if (rail != null) {
                repeat(SCROLL_JUMPS) {
                    rail.scroll(Direction.RIGHT, SCROLL_PERCENT)
                    device.waitForWindowUpdate(null, TIMEOUT_MS)
                }
            }

            // Открытие деталей первого сфокусированного релиза и возврат.
            device.pressDPadCenter()
            device.waitForWindowUpdate(null, TIMEOUT_MS)
            device.pressBack()
            device.waitForWindowUpdate(null, TIMEOUT_MS)
        }
    }

    private fun pressHome() {
        UiDevice.getInstance().pressHome()
    }

    private companion object {
        const val APP_PACKAGE = "com.kraat.lostfilmnewtv"
        const val TIMEOUT_MS = 5_000L
        const val SCROLL_JUMPS = 3
        const val SCROLL_PERCENT = 0.5f
    }
}
