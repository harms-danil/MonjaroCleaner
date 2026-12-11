package app.mcleaner.ui.maintenance

import app.mcleaner.core.i18n.tr
import app.mcleaner.core.maintenance.Dexopt
import app.mcleaner.core.maintenance.LaunchTime
import kotlin.math.abs

/** A compile result in plain words: what changed and what to expect from it. */
object CompileText {
    /** Changes within this many percent are measurement noise. */
    private const val NOISE_PERCENT = 5

    fun status(s: String?): String = when {
        s == null -> "—"
        s == "speed" || s == "everything" -> tr("полностью", "fully")
        s == "speed-profile" -> tr("по профилю", "by profile")
        Dexopt.rank(s) >= Dexopt.rank("quicken") -> tr("облегчённо", "light")
        else -> tr("не скомпилировано", "not compiled")
    }

    fun outcome(before: String?, after: String?, ok: Boolean, refused: Boolean = false): String {
        if (!ok && refused) return tr("Android отказался компилировать — пропущу, пока приложение не обновится", "Android refused to compile it — skipped until the app updates")
        if (!ok) return tr("не удалось скомпилировать — попробую в следующий раз", "could not compile — will try next time")
        if (before == null || after == null || Dexopt.rank(after) <= Dexopt.rank(before)) {
            return status(after ?: before) + tr(": без изменений", ": no change")
        }
        val gain = when {
            Dexopt.rank(before) >= Dexopt.rank(Dexopt.PROFILE) ->
                tr("прирост небольшой, по профилю уже было скомпилировано то, чем вы пользуетесь", "a small gain, the profile already covered what you use")
            Dexopt.rank(before) >= Dexopt.rank("verify") ->
                tr("обычно запуск и работа заметно быстрее", "start-up and use are usually noticeably faster")
            else ->
                tr("обычно самый заметный прирост, раньше код переводился на ходу при каждом запуске", "usually the biggest gain, the code used to be translated on every start")
        }
        return status(before) + " → " + status(after) + ": " + gain
    }

    fun launch(beforeMs: Int?, afterMs: Int?): String {
        if (beforeMs == null || afterMs == null) {
            val b = beforeMs?.let { tr("$it мс", "$it ms") } ?: tr("не замерен", "not measured")
            val a = afterMs?.let { tr("$it мс", "$it ms") } ?: tr("не замерен", "not measured")
            return tr("запуск до: $b, после: $a", "start-up before: $b, after: $a")
        }
        val head = tr("запуск $beforeMs → $afterMs мс, ", "start-up $beforeMs → $afterMs ms, ")
        val p = LaunchTime.changePercent(beforeMs, afterMs) ?: return head.trimEnd(',', ' ')
        return head + when {
            abs(p) <= NOISE_PERCENT -> tr("без заметной разницы", "no noticeable difference")
            p < 0 -> tr("быстрее на ${-p} %", "${-p} % faster")
            else -> tr("медленнее на $p % (разброс замера)", "$p % slower (measurement spread)")
        }
    }
}
