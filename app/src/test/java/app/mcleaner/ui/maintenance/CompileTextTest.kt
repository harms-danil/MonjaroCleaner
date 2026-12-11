package app.mcleaner.ui.maintenance

import org.junit.Assert.assertEquals
import org.junit.Test

class CompileTextTest {
    @Test
    fun `profile to full gives a small gain`() {
        assertEquals(
            "по профилю → полностью: прирост небольшой, по профилю уже было скомпилировано то, чем вы пользуетесь",
            CompileText.outcome("speed-profile", "speed", ok = true),
        )
    }

    @Test
    fun `not compiled before gives the biggest gain`() {
        assertEquals(
            "не скомпилировано → по профилю: обычно самый заметный прирост, раньше код переводился на ходу при каждом запуске",
            CompileText.outcome("run-from-apk", "speed-profile", ok = true),
        )
    }

    @Test
    fun `light before gives a noticeable gain`() {
        assertEquals(
            "облегчённо → полностью: обычно запуск и работа заметно быстрее",
            CompileText.outcome("quicken", "speed", ok = true),
        )
    }

    @Test
    fun `unchanged state`() {
        assertEquals("по профилю: без изменений", CompileText.outcome("speed-profile", "speed-profile", ok = true))
    }

    @Test
    fun `refused by Android`() {
        assertEquals(
            "Android отказался компилировать — пропущу, пока приложение не обновится",
            CompileText.outcome("run-from-apk", "run-from-apk", ok = false, refused = true),
        )
    }

    /** A dead Shizuku or a timeout is not Android's refusal: the app stays in the plan. */
    @Test
    fun `other errors are retried next time`() {
        assertEquals(
            "не удалось скомпилировать — попробую в следующий раз",
            CompileText.outcome("quicken", "quicken", ok = false, refused = false),
        )
    }

    @Test
    fun `launch times`() {
        assertEquals("запуск 800 → 600 мс, быстрее на 25 %", CompileText.launch(800, 600))
        assertEquals("запуск 800 → 780 мс, без заметной разницы", CompileText.launch(800, 780))
        assertEquals("запуск 500 → 600 мс, медленнее на 20 % (разброс замера)", CompileText.launch(500, 600))
        assertEquals("запуск до: 800 мс, после: не замерен", CompileText.launch(800, null))
    }
}
