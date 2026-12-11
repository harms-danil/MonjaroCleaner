# «Диагностика»: процессор, ядра, трафик, сбои — план работ

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** В «Диагностике» появляются вкладки «Процессор» (с ядрами), «Трафик» и «Сбои», и из каждой можно открыть отчёт приложения или остановить его.

**Architecture:** Разбор вывода команд и расчёты — чистые объекты в `core/cpu`, `core/net`, `core/diag` с модульными тестами на образцах с эмулятора. Обращения к Shizuku — тонкие классы в `domain/` (`CpuMeter`, `TrafficReader`, `CrashReader`), проверяемые через `FakePrivileged`. История процессора пишет `WakeWatchService` раз в 5 мин в `cpu_history.jsonl`. Экран — новый `DiagTabsViewModel` и четыре вкладки; кнопки «Отчёт»/«Остановить» ведут в существующий `AppsViewModel`.

**Tech Stack:** Kotlin, Jetpack Compose (Material 3), coroutines, JUnit 4 + `kotlinx-coroutines-test`, org.json (в тестах — настоящая), Shizuku (`Privileged.exec`).

**Spec:** `docs/superpowers/specs/2026-12-11-diagnostics-tabs-design.md`

## Global Constraints

- Android 9 (API 28), arm64, 8 ядер; только права shell через Shizuku, без root.
- Шкала процессора — доля всего процессора (как `CpuInfoParser`), порог «долго грузит» — **5 %** всего процессора.
- «Сейчас» — снимок раз в **4 с**, пока вкладка на экране; фоновый снимок — раз в **5 мин**; история — **7 дней** (2 016 интервалов).
- Интервалы в истории хранятся по `SystemClock.elapsedRealtime` и номеру включения (`StartupStore.bootCount()`), не по настенным часам; порядок — по поступлению.
- Вывод одной команды через Shizuku — меньше 200 000 символов (ограничение службы оболочки): каждая команда либо мала по устройству, либо обрезается `tail -c 190000` / `head -c`.
- Весь текст интерфейса — через `tr("рус", "eng")`.
- Тач-цели ≥ 48 dp, строки списков ≥ 56 dp, карточки 16 dp — как в нынешнем `DiagnosticsScreen`.
- Никаких уведомлений о нагрузке; никакой автоматической остановки.
- «Остановить» подчиняется `BoostPolicy.canStopManually`; у GMC (`com.logstas.myregion`) кнопки нет, подпись «Остановка отключает кнопки на руле»; белый список — с подтверждением.
- Без Shizuku во всех трёх новых вкладках подсказка «Диагностике нужен Shizuku.»
- Git: работа в ветке `feature/diag-tabs`, коммиты по задачам только локально, без push; в `git add` только явные пути; без строки Co-Authored-By; без `rm -rf`/`rm -f`.
- Тесты: `./gradlew :app:testDebugUnitTest` из `~/Repo/github/MonjaroCleaner`.

## Review Focus

1. **Обрезанный вывод.** Если вывод дошёл до 200 000 символов и последняя строка оборвана, разбор не падает и не выдаёт мусорных строк; отсутствующие разделы дают пустой результат. Тест — Task 1 (`parse ignores truncated last line`), Task 7, Task 8.
2. **Процесс умер или pid выдан заново между снимками.** Отрицательной загрузки нет; новый процесс с тем же pid считается новым. Тест — Task 2 (`reused pid counts as new process`).
3. **Часы магнитолы прыгнули.** История строит окна по длительностям и номеру включения, «Сегодня» в трафике при часах 2001 года даёт пустой, а не отрицательный результат. Тест — Task 5 (`hour window ignores wall clock`), Task 7 (`clock before buckets gives zeros`).
4. **Shizuku пропал посреди живого замера.** `CpuMeter.sample` возвращает null и сбрасывает прошлый снимок; следующий удачный снимок не даёт пика за всё время простоя. Тест — Task 4 (`unavailable resets previous snapshot`).
5. **Приложение удалено или нет в списке.** У строки нет кнопок, экран не падает; UID удалённых приложений (−4) и раздачи (−5) получают понятные подписи. Тест — Task 7 (`special uids get labels`), Task 9 (`unknown app has no buttons`).

---

### Task 1: Разбор `/proc/*/stat`, ядер и имён процессов

**Files:**
- Create: `app/src/main/java/app/mcleaner/core/cpu/ProcStatParser.kt`
- Modify: `app/src/main/java/app/mcleaner/core/parse/CpuStatParser.kt`
- Test: `app/src/test/java/app/mcleaner/core/cpu/ProcStatParserTest.kt`, `app/src/test/java/app/mcleaner/core/parse/CpuStatParserTest.kt`

**Interfaces:**
- Consumes: `app.mcleaner.core.model.CpuTimes(idle: Long, total: Long)`.
- Produces:
  - `data class ProcSample(val id: Int, val comm: String, val ticks: Long, val startTime: Long, val processor: Int)` — `ticks = utime + stime`; `id` — pid или tid.
  - `object ProcStatParser { fun parse(text: String): List<ProcSample> }` — строки `/proc/<pid>/stat` и `/proc/<pid>/task/<tid>/stat`.
  - `object PsNames { fun parse(text: String): Map<Int, String> }` — вывод `ps -A -o PID,NAME`.
  - `object CpuFreq { fun parseMhz(text: String): List<Int?> }` — по строке на ядро, кГц → МГц, `-` → null.
  - `CpuStatParser.perCore(text: String): List<CpuTimes>` — строки `cpu0`…`cpuN` по порядку.

Поля stat: имя в скобках может содержать пробелы и `)`, поэтому делить по **последней** `)`. После `") "` индекс 0 — поле 3 (state); utime = [11], stime = [12], starttime = [19], processor = [36].

- [ ] **Step 1: Write the failing tests**

```kotlin
// ProcStatParserTest
private val sys = "1600 (system_server) S 1461 1461 0 0 -1 1077936448 13511 1878 689 0 39 15 0 5 18 -2 106 0 256 4680896512 57571 18446744073709551615 1 1 0 0 0 0 4612 1 1073775864 0 0 0 17 3 0 0 32 0 0 0 0 0 0 0 0 0 0"
@Test fun `parses ticks start and core`() =
    assertEquals(listOf(ProcSample(1600, "system_server", 54, 256, 3)), ProcStatParser.parse(sys))
@Test fun `name with spaces and parens`() =
    assertEquals("Signal (x) y", ProcStatParser.parse(sys.replace("(system_server)", "(Signal (x) y)")).single().comm)
@Test fun `parse ignores truncated last line`() =
    assertEquals(1, ProcStatParser.parse(sys + "\n1601 (binder:1600_1) S 1461 1461 0").size)
@Test fun `ps names keep full name`() =
    assertEquals(mapOf(1 to "init", 2 to "[kthreadd]", 4051 to "com.logstas.myregion:service"),
        PsNames.parse("  PID NAME\n    1 init\n    2 [kthreadd]\n 4051 com.logstas.myregion:service\n"))
@Test fun `max freq in MHz`() = assertEquals(listOf(1785, null, 2419), CpuFreq.parseMhz("1785600\n-\n2419200\n"))

// CpuStatParserTest (добавить)
@Test fun `per core lines in order`() = assertEquals(
    listOf(CpuTimes(idle = 297911, total = 302695), CpuTimes(idle = 298306, total = 303035)),
    CpuStatParser.perCore("cpu  4199 440 4704 596113 104 0 170 0 0 0\ncpu0 2102 216 2371 297876 35 0 95 0 0 0\ncpu1 2097 224 2333 298237 69 0 75 0 0 0\nintr 1\n"))
```

- [ ] **Step 2: Run, expect FAIL** — `./gradlew :app:testDebugUnitTest --tests 'app.mcleaner.core.cpu.*' --tests 'app.mcleaner.core.parse.CpuStatParserTest'` → компиляция падает: `ProcStatParser`, `PsNames`, `CpuFreq`, `perCore` не определены.
- [ ] **Step 3: Implement** парсеры по сигнатурам выше; `perCore` считает idle/total так же, как `parse` (8 полей, idle = idle + iowait). Строки, где не хватает полей или числа не читаются, пропускаются.
- [ ] **Step 4: Run, expect PASS** — та же команда.
- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/app/mcleaner/core/cpu/ProcStatParser.kt app/src/main/java/app/mcleaner/core/parse/CpuStatParser.kt app/src/test/java/app/mcleaner/core/cpu/ProcStatParserTest.kt app/src/test/java/app/mcleaner/core/parse/CpuStatParserTest.kt
git commit -m "Diag: parse /proc stat, per-core times, ps names"
```

### Task 2: Загрузка процессов, ядер и строки по имени процесса

**Files:**
- Create: `app/src/main/java/app/mcleaner/core/cpu/CpuLoad.kt`, `app/src/main/java/app/mcleaner/core/cpu/CpuRows.kt`
- Test: `app/src/test/java/app/mcleaner/core/cpu/CpuLoadTest.kt`, `app/src/test/java/app/mcleaner/core/cpu/CpuRowsTest.kt`

**Interfaces:**
- Consumes: Task 1 `ProcSample`, `CpuTimes`.
- Produces:
  - `data class CpuSnapshot(val total: CpuTimes, val cores: List<CpuTimes>, val procs: List<ProcSample>, val names: Map<Int, String>, val threads: List<ProcSample> = emptyList())`
  - `object CpuLoad { fun perProcess(prev: CpuSnapshot, cur: CpuSnapshot): Map<Int, Double>; fun perCore(prev: CpuSnapshot, cur: CpuSnapshot): List<Double> }` — проценты всего процессора / каждого ядра, 0..100.
  - `sealed interface RowKey { val code: String }` с `data class App(val pkg: String)` (`"a:$pkg"`), `data class Proc(val name: String)` (`"p:$name"`), `data object Kernel` (`"k"`), `data object AndroidSystem` (`"s"`); `RowKey.decode(code: String): RowKey?` в companion.
  - `data class CpuRow(val key: RowKey, val percent: Double, val pids: List<Int>)`
  - `object CpuRows { fun keyOf(name: String, packages: Set<String>): RowKey; fun group(loads: Map<Int, Double>, names: Map<Int, String>, packages: Set<String>): List<CpuRow> }` — по убыванию, строки < 0,05 % отбрасываются.

Правила: процесс узнаётся по (pid, startTime); нет в прошлом снимке или startTime другой → вся его `ticks` относится к интервалу; разница < 0 → 0. `percent = Δticks × 100 / Δtotal` (общая строка `cpu`). Имя для pid: `names[pid]`, иначе `comm`. `keyOf`: `[...]` → `Kernel`; `system_server` → `AndroidSystem`; ведущий путь `/system/bin/x` → `x`; `pkg:что-то` или `pkg` из `packages` → `App(pkg)`; иначе `Proc(name)`.

- [ ] **Step 1: Write the failing tests**

```kotlin
// CpuLoadTest
private fun snap(total: Long, vararg p: ProcSample) = CpuSnapshot(CpuTimes(idle = 0, total = total), emptyList(), p.toList(), emptyMap())
@Test fun `share of whole cpu`() =
    assertEquals(mapOf(10 to 25.0), CpuLoad.perProcess(snap(1000, ProcSample(10, "a", 100, 5, 0)), snap(1400, ProcSample(10, "a", 200, 5, 0))))
@Test fun `reused pid counts as new process`() =
    assertEquals(mapOf(10 to 7.5), CpuLoad.perProcess(snap(1000, ProcSample(10, "a", 900, 5, 0)), snap(1400, ProcSample(10, "b", 30, 77, 0))))
@Test fun `per core busy percent`() = assertEquals(listOf(50.0, 0.0), CpuLoad.perCore(
    CpuSnapshot(CpuTimes(0, 0), listOf(CpuTimes(100, 200), CpuTimes(100, 200)), emptyList(), emptyMap()),
    CpuSnapshot(CpuTimes(0, 0), listOf(CpuTimes(150, 300), CpuTimes(200, 300)), emptyList(), emptyMap())))

// CpuRowsTest
private val pk = setOf("com.logstas.myregion", "ru.yandex.disk")
@Test fun `subprocesses sum into package`() = assertEquals(
    listOf(CpuRow(RowKey.App("ru.yandex.disk"), 7.0, listOf(1, 2))),
    CpuRows.group(mapOf(1 to 4.0, 2 to 3.0), mapOf(1 to "ru.yandex.disk", 2 to "ru.yandex.disk:sync"), pk))
@Test fun `kernel system and native keys`() {
    assertEquals(RowKey.Kernel, CpuRows.keyOf("[kworker/0:1]", pk))
    assertEquals(RowKey.AndroidSystem, CpuRows.keyOf("system_server", pk))
    assertEquals(RowKey.Proc("surfaceflinger"), CpuRows.keyOf("/system/bin/surfaceflinger", pk))
    assertEquals(RowKey.App("com.logstas.myregion"), CpuRows.keyOf("com.logstas.myregion", pk))
}
@Test fun `codes round trip`() = listOf(RowKey.App("a.b"), RowKey.Proc("x:y"), RowKey.Kernel, RowKey.AndroidSystem)
    .forEach { assertEquals(it, RowKey.decode(it.code)) }
```

- [ ] **Step 2: Run, expect FAIL** — `./gradlew :app:testDebugUnitTest --tests 'app.mcleaner.core.cpu.*'` → не компилируется (`CpuLoad`, `CpuRows`, `RowKey`).
- [ ] **Step 3: Implement** `CpuLoad.perProcess`, `CpuLoad.perCore` (busy = Δtotal − Δidle по ядру, ядро без пары или Δtotal ≤ 0 → 0.0), `RowKey`, `CpuRows`.
- [ ] **Step 4: Run, expect PASS**.
- [ ] **Step 5: Commit** — `git add` обоих файлов и обоих тестов; сообщение `Diag: CPU load per process and core, rows by process name`.

### Task 3: Потоки выбранного приложения и его загрузка по ядрам

**Files:**
- Modify: `app/src/main/java/app/mcleaner/core/cpu/CpuLoad.kt`
- Test: `app/src/test/java/app/mcleaner/core/cpu/CpuLoadTest.kt`

**Interfaces:**
- Produces:
  - `data class ThreadLoad(val tid: Int, val name: String, val percent: Double, val core: Int)`
  - `CpuLoad.threads(prev: CpuSnapshot, cur: CpuSnapshot): List<ThreadLoad>` — по `threads` снимков, по убыванию, те же правила (tid, startTime).
  - `CpuLoad.appCores(threads: List<ThreadLoad>, coreCount: Int): List<Double>` — для ядра c: Σ `percent × coreCount` потоков с `core == c`, не больше 100.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun `threads sorted with core`() {
    val a = CpuSnapshot(CpuTimes(0, 1000), emptyList(), emptyList(), emptyMap(), listOf(ProcSample(7, "Map", 10, 1, 2), ProcSample(8, "Net", 10, 1, 0)))
    val b = a.copy(total = CpuTimes(0, 1800), threads = listOf(ProcSample(7, "Map", 90, 1, 5), ProcSample(8, "Net", 18, 1, 0)))
    assertEquals(listOf(ThreadLoad(7, "Map", 10.0, 5), ThreadLoad(8, "Net", 1.0, 0)), CpuLoad.threads(a, b))
}
@Test fun `app load per core capped`() = assertEquals(listOf(8.0, 0.0, 100.0, 0.0),
    CpuLoad.appCores(listOf(ThreadLoad(1, "a", 2.0, 0), ThreadLoad(2, "b", 20.0, 2), ThreadLoad(3, "c", 15.0, 2)), 4))
```

- [ ] **Step 2: Run, expect FAIL** — `./gradlew :app:testDebugUnitTest --tests 'app.mcleaner.core.cpu.CpuLoadTest'`.
- [ ] **Step 3: Implement** `threads`, `appCores`.
- [ ] **Step 4: Run, expect PASS**.
- [ ] **Step 5: Commit** — `Diag: thread load and per-core share of one app`.

### Task 4: `CpuMeter` — снимок через Shizuku, имена `zygote64`, частоты ядер

**Files:**
- Create: `app/src/main/java/app/mcleaner/domain/CpuMeter.kt`
- Modify: `app/src/main/java/app/mcleaner/AppContainer.kt` (фабрика `fun newCpuMeter(): CpuMeter`)
- Test: `app/src/test/java/app/mcleaner/domain/CpuMeterTest.kt`

**Interfaces:**
- Consumes: Tasks 1–3; `Privileged`; `CpuInfoParser.PIDS_COMMAND`, `CpuInfoParser.pidMappings`.
- Produces:
  - `class CpuMeter(private val privileged: Privileged, private val packages: suspend () -> Set<String>, private val now: () -> Long)`
  - `data class CpuMeter.Sample(val rows: List<CpuRow>, val cores: List<Double>, val threads: List<ThreadLoad>, val appCores: List<Double>, val durationMs: Long)`
  - `suspend fun sample(threadPids: List<Int> = emptyList()): Sample?` — null при первом вызове, после сбоя и без Shizuku.
  - `fun reset()`
  - `suspend fun maxFreqsMhz(coreCount: Int): List<Int?>` — один раз за жизнь экземпляра, потом из памяти.
  - `companion object { fun command(threadPids: List<Int>): String }`

Команда (один вызов на снимок; разделы разбираются по маркерам):

```
cat /proc/stat; echo '##ps'; ps -A -o PID,NAME; echo '##proc'; cat /proc/[0-9]*/stat 2>/dev/null; echo '##threads'; cat /proc/<pid>/task/*/stat … 2>/dev/null
```

Раздел `##threads` — только если `threadPids` не пуст. Имена `zygote64`/`zygote`: `PIDS_COMMAND` вызывается, только если появился такой pid, которого нет ни в кэше имён, ни в кэше промахов (приём `AppsRepository.pidNames`); кэши чистятся от исчезнувших pid. Частоты: `for i in $(seq 0 N); do cat /sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq 2>/dev/null || echo -; done`. В `AppContainer`: `fun newCpuMeter() = CpuMeter(shizuku, { apps.installedApps().map { it.packageName }.toSet() }, android.os.SystemClock::elapsedRealtime)`; список пакетов кэшировать внутри `CpuMeter` на 60 с.

- [ ] **Step 1: Write the failing tests** (с `FakePrivileged`, `runTest`, часы — `var t = 0L; { t }`):
  - `first sample is null, second has rows` — два ответа на `command(emptyList())` с ростом тиков; второй `sample()` даёт строку `RowKey.App("ru.yandex.disk")` с ожидаемым процентом и `durationMs == 4000`.
  - `zygote pid resolved once` — pid 4051 под именем `zygote64`, ответ `PIDS_COMMAND`: `"  PID #4051: ProcessRecord{1 4051:com.logstas.myregion/1000}"`; три снимка → строка `App("com.logstas.myregion")`, `PIDS_COMMAND` в `fake.calls` ровно 1 раз.
  - `unavailable resets previous snapshot` — снимок, затем `available = false` → null, затем `available = true` → null (нет пары), затем ещё снимок → не null.
  - `thread section only for chosen pids` — `command(listOf(5, 6))` содержит `/proc/5/task/*/stat /proc/6/task/*/stat`, `command(emptyList())` не содержит `##threads`.
- [ ] **Step 2: Run, expect FAIL** — `./gradlew :app:testDebugUnitTest --tests 'app.mcleaner.domain.CpuMeterTest'`.
- [ ] **Step 3: Implement** `CpuMeter` и фабрику в `AppContainer`.
- [ ] **Step 4: Run, expect PASS**.
- [ ] **Step 5: Commit** — `Diag: CpuMeter snapshots through Shizuku`.

### Task 5: История процессора: модель, окна, сводки

**Files:**
- Create: `app/src/main/java/app/mcleaner/core/cpu/CpuHistory.kt`
- Test: `app/src/test/java/app/mcleaner/core/cpu/CpuHistoryTest.kt`

**Interfaces:**
- Consumes: `RowKey.code`, `CpuRow`.
- Produces:
  - `data class CpuInterval(val boot: Int?, val endUptimeMs: Long, val durationMs: Long, val loads: Map<String, Double>, val cores: List<Double>)` — ключи `RowKey.code`.
  - `enum class CpuPeriod { HOUR, SINCE_BOOT, DAY }`
  - `data class CpuSummaryRow(val code: String, val avgPercent: Double, val aboveMs: Long)`, `data class CoreSummary(val avg: Double, val max: Double)`
  - `object CpuHistory { const val THRESHOLD = 5.0; const val KEEP_MIN = 0.5; const val MAX_RECORDS = 2016; fun interval(boot: Int?, endUptimeMs: Long, durationMs: Long, rows: List<CpuRow>, cores: List<Double>): CpuInterval; fun encodeLine(i: CpuInterval): String; fun decodeLine(line: String): CpuInterval?; fun window(list: List<CpuInterval>, period: CpuPeriod, currentBoot: Int?): List<CpuInterval>; fun summary(window: List<CpuInterval>): List<CpuSummaryRow>; fun cores(window: List<CpuInterval>): List<CoreSummary> }`

Правила: `list` — от старых к новым (порядок поступления). HOUR/DAY: от новых назад, пока сумма `durationMs` < 60 мин / 24 ч (интервал, который переходит границу, входит). SINCE_BOOT: `currentBoot != null` → все с `boot == currentBoot`; иначе от новых назад, пока `endUptimeMs` предыдущего меньше текущего. `summary`: среднее = Σ(load × dur) / Σdur окна; `aboveMs` = Σdur, где load ≥ `THRESHOLD`; по убыванию среднего. `interval` оставляет строки с percent > `KEEP_MIN`. JSON-строка: `{"b":3,"u":123,"d":300000,"l":{"a:x":7.1},"c":[50.0]}` (без `b`, если boot null).

- [ ] **Step 1: Write the failing tests**:
  - `interval keeps loads above half percent`.
  - `line round trip` и `broken line is skipped` (`decodeLine("{\"b\":3,\"u\"")` → null).
  - `hour window ignores wall clock` — 15 интервалов по 5 мин → HOUR берёт последние 12.
  - `since boot by boot count` и `since boot without boot count follows uptime` (uptime 900k, 1200k, 300k, 600k → 2 последних).
  - `summary average and time above threshold` — интервалы 5 мин с нагрузкой `a:x` 10.0 и 0 (нет ключа) → avg 5.0, aboveMs 300 000.
  - `cores average and max`.
- [ ] **Step 2: Run, expect FAIL** — `./gradlew :app:testDebugUnitTest --tests 'app.mcleaner.core.cpu.CpuHistoryTest'`.
- [ ] **Step 3: Implement** `CpuHistory` на org.json.
- [ ] **Step 4: Run, expect PASS**.
- [ ] **Step 5: Commit** — `Diag: CPU history model and windows`.

### Task 6: Хранилище истории и фоновый снимок в `WakeWatchService`

**Files:**
- Create: `app/src/main/java/app/mcleaner/data/CpuHistoryStore.kt`
- Modify: `app/src/main/java/app/mcleaner/AppContainer.kt` (`val cpuHistory = CpuHistoryStore(File(appContext.filesDir, "cpu_history.jsonl"))`), `app/src/main/java/app/mcleaner/auto/WakeWatchService.kt`
- Test: `app/src/test/java/app/mcleaner/data/CpuHistoryStoreTest.kt`

**Interfaces:**
- Consumes: Task 4 `CpuMeter`, Task 5 `CpuHistory`.
- Produces: `class CpuHistoryStore(private val file: File) { suspend fun append(i: CpuInterval); suspend fun load(): List<CpuInterval> }` — от старых к новым.

Ruling (формат на выбор строителя по спецификации): файл — строки JSON, дописываются (`FileOutputStream(append = true)`, `fd.sync()`), а не перезапись 400 КБ каждые 5 мин. Оборванная при отключении питания строка пропускается при чтении. Когда строк больше `MAX_RECORDS + 288`, файл переписывается через `DurableFile.write` последними `MAX_RECORDS`. Доступ под `Mutex`.

Служба: в `onCreate` запускается `cpuJob` независимо от настроек (служба и так работает только при `LowMemoryGate.serviceNeeded`): `val meter = c.newCpuMeter()`; цикл — если `!c.shizuku.isAvailable` → `meter.reset()`, иначе `meter.sample()?.let { c.cpuHistory.append(CpuHistory.interval(c.startup.bootCount(), SystemClock.elapsedRealtime(), it.durationMs, it.rows, it.cores)) }`; `delay(5 * 60_000)`. Ошибки — `L.w("CpuHist", …)`; раз в 12 записей — `L.i("CpuHist", "hour: <3 самых нагруженных с %>, cores max <N>%")`.

- [ ] **Step 1: Write the failing tests** (временная папка `TemporaryFolder`):
  - `append then load in order`.
  - `torn last line is skipped` — дописать в файл `{"u":1` вручную → `load()` возвращает прежние записи.
  - `compacts beyond limit` — `MAX_RECORDS + 289` добавлений → `load().size == MAX_RECORDS`, последняя запись — последняя добавленная.
- [ ] **Step 2: Run, expect FAIL** — `./gradlew :app:testDebugUnitTest --tests 'app.mcleaner.data.CpuHistoryStoreTest'`.
- [ ] **Step 3: Implement** `CpuHistoryStore`, поле в `AppContainer`, цикл в `WakeWatchService`.
- [ ] **Step 4: Run, expect PASS**; затем `./gradlew :app:assembleDebug` → BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** — `Diag: CPU history file and 5-minute background snapshot`.

### Task 7: Трафик

**Files:**
- Create: `app/src/main/java/app/mcleaner/core/net/Traffic.kt`, `app/src/main/java/app/mcleaner/domain/TrafficReader.kt`
- Modify: `app/src/main/java/app/mcleaner/AppContainer.kt` (`val traffic by lazy { TrafficReader(shizuku) { uid -> appContext.packageManager.getPackagesForUid(uid)?.toList().orEmpty() } }`)
- Test: `app/src/test/java/app/mcleaner/core/net/TrafficTest.kt`

**Interfaces:**
- Produces:
  - `enum class TrafficPeriod { TODAY, WEEK, MONTH }`
  - `data class TrafficTotals(val uid: Int, val today: Long, val week: Long, val month: Long)`
  - `data class TrafficRow(val uid: Int, val packages: List<String>, val bytes: Long)` с `val shared: Boolean get() = uid < 10000 || packages.size > 1`
  - `object Traffic { const val UID_REMOVED = -4; const val UID_TETHERING = -5; fun sinceSec(nowMs: Long, zone: TimeZone): Triple<Long, Long, Long>; fun command(todaySec: Long, weekSec: Long, monthSec: Long): String; fun parse(out: String): List<TrafficTotals>; fun rows(totals: List<TrafficTotals>, period: TrafficPeriod, packagesForUid: (Int) -> List<String>): List<TrafficRow> }` — `rows` по убыванию, нули убраны.
  - `class TrafficReader(privileged: Privileged, val packagesForUid: (Int) -> List<String>) { suspend fun read(nowMs: Long): List<TrafficTotals>? }` — null без Shizuku или при ошибке; журнал `Diag: traffic N uids in X ms`. Строки для периода VM строит через `Traffic.rows(totals, period, reader.packagesForUid)`.

Команда — суммирование на устройстве (awk уже используется MCleaner в машине, `NetSockets`), чтобы 30 дней корзин не упёрлись в 200 000 символов. Корзина входит в период, если `st + bucketDuration > since`:

```
dumpsys netstats --poll >/dev/null 2>&1; dumpsys netstats --full --uid | awk '
/^UID stats:/ {f=1; next} /^[A-Za-z]/ {f=0} !f {next}
/ uid=/ {match($0, / uid=-?[0-9]+/); u=substr($0, RSTART+5, RLENGTH-5); next}
/bucketDuration=/ {match($0, /bucketDuration=[0-9]+/); b=substr($0, RSTART+15, RLENGTH-15); next}
/st=/ {for (i=1; i<=NF; i++) {split($i, kv, "="); v[kv[1]]=kv[2]}; e=v["st"]+b; n=v["rb"]+v["tb"];
       if (e>D) T[u]+=n; if (e>W) K[u]+=n; if (e>M) S[u]+=n}
END {for (u in S) printf "%s %.0f %.0f %.0f\n", u, T[u], K[u], S[u]}'
```

(D, W, M подставляются числами.) `sinceSec`: начало сегодняшних суток по `zone`, `now − 7 сут`, `now − 30 сут`, в секундах.

- [ ] **Step 1: Write the failing tests**:
  - `parses awk totals` — `"1000 136 572 1200\n10023 0 5 9\nbroken"` → два `TrafficTotals`.
  - `rows for period drop zeros and sort` — для TODAY строка 10023 (0) пропадает.
  - `special uids get labels` — `rows` для uid −4 и −5 даёт `packages` пустые, `shared == true`; подписи «Удалённые приложения» / «Раздача интернета» проверяются в Task 9 через `DiagLabels`.
  - `since today is local midnight` — `sinceSec(<2026-12-11 15:00 MSK>, TimeZone("Europe/Moscow")).first == <2026-12-11 00:00 MSK>/1000`.
  - `clock before buckets gives zeros` — `parse("1000 0 0 0")` + `rows(TODAY)` → пусто.
- [ ] **Step 2: Run, expect FAIL** — `./gradlew :app:testDebugUnitTest --tests 'app.mcleaner.core.net.*'`.
- [ ] **Step 3: Implement** `Traffic`, `TrafficReader`, поле в `AppContainer`.
- [ ] **Step 4: Run, expect PASS**; затем на эмуляторе: `adb shell "$(команда с D,W,M = 0)"` выдаёт строки `uid n n n`, сумма для uid 1000 совпадает с ручным подсчётом по `dumpsys netstats --full --uid`.
- [ ] **Step 5: Commit** — `Diag: traffic per app from netstats`.

### Task 8: Сбои

**Files:**
- Create: `app/src/main/java/app/mcleaner/core/diag/CrashLog.kt`, `app/src/main/java/app/mcleaner/domain/CrashReader.kt`
- Modify: `app/src/main/java/app/mcleaner/AppContainer.kt` (`val crashes by lazy { CrashReader(shizuku) }`)
- Test: `app/src/test/java/app/mcleaner/core/diag/CrashLogTest.kt`

**Interfaces:**
- Produces:
  - `enum class CrashKind { CRASH, ANR, NATIVE }`
  - `data class CrashEntry(val date: String, val time: String, val tag: String, val process: String, val pkg: String?)` с `val stamp get() = "$date $time"`
  - `data class CrashGroup(val name: String, val kind: CrashKind, val entries: List<CrashEntry>)` — `entries` от новых к старым; `name = pkg ?: process.substringBefore(':')`.
  - `object CrashLog { val TAGS: List<String>; val LIST_COMMAND: String; fun kind(tag: String): CrashKind; fun parseList(out: String): List<CrashEntry>; fun group(entries: List<CrashEntry>): List<CrashGroup>; fun textCommand(e: CrashEntry): String; fun pickText(out: String, e: CrashEntry, maxLines: Int = 60): String }`
  - `class CrashReader(privileged: Privileged) { suspend fun groups(): List<CrashGroup>?; suspend fun text(e: CrashEntry): String? }`

`TAGS`: `data_app_crash, system_app_crash, data_app_anr, system_app_anr, data_app_native_crash, system_app_native_crash, SYSTEM_TOMBSTONE`. `LIST_COMMAND`:

```
for t in <TAGS>; do dumpsys dropbox --print $t; done | grep -E '^[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9:]{8} |^Process: |^Package: |>>> .* <<<' | tail -c 190000
```

Аргументы `--print` в Android 9 объединяются по «И» (проверено на эмуляторе: дата+время+тег дают одну запись), поэтому теги перебираются в цикле. `textCommand`: `dumpsys dropbox --print <date> <time> <tag> | head -c 60000`. `pickText`: делит вывод по заголовкам записей, берёт запись с совпавшим `Package:`/`Process:`, иначе все; первые `maxLines` строк без служебной шапки `Drop box contents`/`Searching for`/`====`. Процесс у SYSTEM_TOMBSTONE — из `>>> name <<<`. Группы — по убыванию `entries.first().stamp`.

- [ ] **Step 1: Write the failing tests** на образце с эмулятора:

```kotlin
private val list = """
2026-12-11 23:05:58 system_app_crash (text, 701 bytes)
Process: com.android.calendar
Package: com.android.calendar v28 (9)
2026-12-11 23:14:36 system_app_crash (text, 701 bytes)
Process: com.android.calendar
Package: com.android.calendar v28 (9)
2026-12-11 23:20:01 data_app_anr (text, 3000 bytes)
Process: ru.yandex.disk:sync
2026-12-11 23:21:00 SYSTEM_TOMBSTONE (text, 9000 bytes)
pid: 812, tid: 830, name: Binder:812_2  >>> /vendor/bin/hw/android.hardware.bluetooth@1.0-service <<<
""".trimIndent()
@Test fun `groups by app and kind newest first`() {
    val g = CrashLog.group(CrashLog.parseList(list))
    assertEquals(listOf("/vendor/bin/hw/android.hardware.bluetooth@1.0-service", "ru.yandex.disk", "com.android.calendar"), g.map { it.name })
    assertEquals(2, g.last().entries.size)
    assertEquals("2026-12-11 23:14:36", g.last().entries.first().stamp)
    assertEquals(CrashKind.ANR, g[1].kind)
}
@Test fun `text command selects one entry`() = assertEquals(
    "dumpsys dropbox --print 2026-12-11 23:14:36 system_app_crash | head -c 60000",
    CrashLog.textCommand(CrashEntry("2026-12-11", "23:14:36", "system_app_crash", "com.android.calendar", "com.android.calendar")))
```

  плюс `pickText keeps stack, drops header` (образец вывода `--print` из спецификации/эмулятора: первая строка результата — `Process: com.android.calendar`, есть `RemoteServiceException`, нет `Drop box contents`) и `truncated list is tolerated` (последний заголовок без `Process:` — запись с `process = "?"` не создаётся, остальные на месте).
- [ ] **Step 2: Run, expect FAIL** — `./gradlew :app:testDebugUnitTest --tests 'app.mcleaner.core.diag.CrashLogTest'`.
- [ ] **Step 3: Implement** `CrashLog`, `CrashReader` (журнал `Diag: crashes N groups in X ms`), поле в `AppContainer`.
- [ ] **Step 4: Run, expect PASS**; на эмуляторе `am crash com.android.calendar`, затем `LIST_COMMAND` через `adb shell` содержит новую запись.
- [ ] **Step 5: Commit** — `Diag: crashes from dropbox`.

### Task 9: Правила кнопок и подписи строк

**Files:**
- Create: `app/src/main/java/app/mcleaner/ui/diagnostics/DiagActions.kt`
- Test: `app/src/test/java/app/mcleaner/ui/diagnostics/DiagActionsTest.kt`

**Interfaces:**
- Consumes: `AppInfo`, `BoostPolicy.canStopManually`, `ProcessNames.friendly`, `RowKey`, `TrafficRow`.
- Produces:
  - `sealed interface StopButton { data class Hidden(val note: String?) : StopButton; data object NotRunning : StopButton; data object Confirm : StopButton; data object Ready : StopButton }`
  - `object DiagActions { const val GMC = "com.logstas.myregion"; fun stopButton(app: AppInfo?, running: Boolean, selfPackage: String, whitelist: Set<String>): StopButton }`
  - `object DiagLabels { fun row(key: RowKey, labelOf: (String) -> String?): String; fun traffic(row: TrafficRow, labelOf: (String) -> String?): String }`

Правила `stopButton`: `app == null` → `Hidden(null)`; GMC → `Hidden(tr("Остановка отключает кнопки на руле", "Stopping it disables the steering-wheel buttons"))`; `!canStopManually` → `Hidden(null)`; `!running` → `NotRunning`; в белом списке → `Confirm`; иначе `Ready`. Подписи: `Kernel` → «Ядро системы», `AndroidSystem` → «Система Android», `Proc` → `ProcessNames.friendly(name) ?: name`, `App` → метка или пакет; трафик: uid < 10000 → «Система Android и приложения машины», −4 → «Удалённые приложения», −5 → «Раздача интернета», несколько пакетов → «<метка первого> и ещё N», пусто → «UID <n>».

- [ ] **Step 1: Write the failing tests**: `gmc has no button with note`, `unknown app has no buttons`, `system app hidden`, `not running`, `whitelisted asks`, `ready`, `labels for kernel system and native`, `traffic labels for shared and special uids`.
- [ ] **Step 2: Run, expect FAIL** — `./gradlew :app:testDebugUnitTest --tests 'app.mcleaner.ui.diagnostics.DiagActionsTest'`.
- [ ] **Step 3: Implement**.
- [ ] **Step 4: Run, expect PASS**.
- [ ] **Step 5: Commit** — `Diag: stop/report rules and row labels`.

### Task 10: `DiagTabsViewModel`

**Files:**
- Create: `app/src/main/java/app/mcleaner/ui/diagnostics/DiagTabsViewModel.kt`

**Interfaces:**
- Consumes: `c.newCpuMeter()`, `c.cpuHistory`, `c.traffic`, `c.crashes`, `c.settings`, `c.startup.bootCount()`, `LowMemoryGate.serviceNeeded`.
- Produces:
  - `enum class DiagTab { APPS, CPU, TRAFFIC, CRASHES }`, `enum class CpuMode { LIVE, HOUR, SINCE_BOOT, DAY }`
  - `data class CpuTabState(val mode: CpuMode = CpuMode.LIVE, val rows: List<CpuRow> = emptyList(), val history: List<CpuSummaryRow> = emptyList(), val cores: List<Double> = emptyList(), val coreSummary: List<CoreSummary> = emptyList(), val freqsMhz: List<Int?> = emptyList(), val selected: RowKey? = null, val threads: List<ThreadLoad> = emptyList(), val appCores: List<Double> = emptyList(), val waiting: Boolean = true, val historyOff: Boolean = false)`
  - `data class TrafficTabState(val period: TrafficPeriod = TrafficPeriod.TODAY, val totals: List<TrafficTotals>? = null, val loading: Boolean = false, val selectedUid: Int? = null)`
  - `data class CrashTabState(val groups: List<CrashGroup>? = null, val loading: Boolean = false, val selected: CrashGroup? = null, val text: String? = null)`
  - `class DiagTabsViewModel(c: AppContainer) : ViewModel()` с `val tab`, `val cpu`, `val traffic`, `val crashes: StateFlow<…>` и `fun setTab(t: DiagTab)`, `fun setCpuMode(m: CpuMode)`, `fun selectCpu(key: RowKey?)`, `fun setTrafficPeriod(p: TrafficPeriod)`, `fun selectTraffic(uid: Int?)`, `fun refreshTraffic()`, `fun refreshCrashes()`, `fun selectCrash(g: CrashGroup?)`, `fun screenVisible(visible: Boolean)`.

Живой цикл крутится, только пока экран виден и выбрана вкладка CPU в режиме LIVE: `sample(threadPids = выбранная строка App → её pids)` раз в 4 с; `waiting = true` до первого результата. Смена режима на историю — `CpuHistory.window/summary/cores` по `cpuHistory.load()`; `historyOff = !LowMemoryGate.serviceNeeded(...)`. Трафик и сбои читаются при первом открытии вкладки и по `refresh…`. Журнал: `Diag: cpu live started/stopped`. Модульных тестов нет: логика в задачах 1–9, VM только связывает; проверка — Task 11 на эмуляторе.

- [ ] **Step 1: Implement** VM.
- [ ] **Step 2: Build** — `./gradlew :app:assembleDebug` → BUILD SUCCESSFUL; `./gradlew :app:testDebugUnitTest` → все зелёные.
- [ ] **Step 3: Commit** — `Diag: tabs view model`.

### Task 11: Экран с вкладками

**Files:**
- Modify: `app/src/main/java/app/mcleaner/ui/diagnostics/DiagnosticsScreen.kt` (вкладки сверху; нынешнее содержимое — в `AppsTab`)
- Create: `app/src/main/java/app/mcleaner/ui/diagnostics/CpuTab.kt`, `TrafficTab.kt`, `CrashesTab.kt`, `DiagSidePane.kt`

**Interfaces:**
- Consumes: Task 10 VM; `AppsViewModel.diagnose(app)`, `AppsViewModel.stop(app)`, `AppsViewModel.ui.apps`, `AppsViewModel.whitelist`, `DiagActions`, `DiagLabels`, `Formatters.percent/bytes/dateTime`.
- Produces: `@Composable fun DiagSidePane(title: String, subtitle: String?, app: AppInfo?, running: Boolean, apps: AppsViewModel, content: @Composable ColumnScope.() -> Unit)` — общий правый блок с кнопками «Отчёт»/«Остановить» (`StopButton.Confirm` → `AlertDialog` «<Название> в белом списке. Остановить всё равно?»; `NotRunning` → неактивная кнопка «Не запущено»; `Hidden(note)` → только подпись).

Раскладка — как в спецификации: вкладки «Приложения | Процессор | Трафик | Сбои»; слева список (строки ≥ 56 dp: значок/название, процент или объём), справа `DiagSidePane`. «Процессор»: чипы «Сейчас | 1 ч | С включения | 24 ч»; полоска 8 столбиков ядер с % и МГц под ними (в истории — среднее и максимум); в «Сейчас» — «Измеряю…» до первого снимка; в истории — «ср. N %, выше 5 %: 2 ч 10 мин» и подсказка `historyOff` «История копится, только когда MCleaner работает в фоне». Справа у приложения в «Сейчас» — столбики его загрузки по ядрам с подписью «примерно» и до 5 потоков (имя, %, ядро). «Трафик»: чипы «Сегодня | 7 дней | 30 дней», кнопка обновления, у общей строки справа список пакетов и пояснение «Android считает трафик по номеру пользователя (UID); эти приложения делят один номер, разделить их нельзя». «Сбои»: строки «название · вид · N раз · время», подпись под списком «Время по часам магнитолы», справа текст моноширинным шрифтом с прокруткой; пусто — «За последние дни сбоев нет». Без Shizuku — «Диагностике нужен Shizuku.»

- [ ] **Step 1: Implement** экран и вкладки.
- [ ] **Step 2: Build** — `./gradlew :app:assembleDebug`.
- [ ] **Step 3: Проверка на эмуляторе** (`Monjaro_KX11_API28`, Shizuku запущен): установить debug-APK; открыть «Диагностика → Процессор»; `adb shell 'yes > /dev/null &'` → через ≤ 8 с строка процесса `yes` и одно ядро около 100 %; выбрать приложение — справа потоки и ядра; «Трафик» после открытия страницы в браузере — строка браузера с объёмом; `am crash com.android.calendar` → «Сбои» показывают «Календарь · Падение · N раз», текст с `RemoteServiceException`; «Остановить» у белого списка спрашивает подтверждение. Снимки экрана каждой вкладки; `kill` процесса `yes` после проверки.
- [ ] **Step 4: Commit** — `Diag: CPU, traffic and crashes tabs`.

### Task 12: Выгрузка журнала, README, итоговая проверка

**Files:**
- Modify: `app/src/main/java/app/mcleaner/domain/LogExporter.kt`, `README.md`
- Test: `app/src/test/java/app/mcleaner/core/cpu/CpuHistoryTest.kt` (формат текста)

**Interfaces:**
- Produces: `CpuHistory.exportText(list: List<CpuInterval>, labelOf: (String) -> String): String` — последние 24 ч (окно DAY): по строке на интервал `boot=3 up=1h05m dur=5m cores=12,40,… | Яндекс Диск 6.1, GMC 5.8, …`.

`LogExporter`: в zip `cpu-history.txt` (`exportText`) и в снимки Shizuku `"traffic.txt" to "dumpsys netstats --full --uid 2>&1 | tail -c 190000"`. README: в разделе о «Диагностике» — абзац о трёх вкладках и о том, что трафик GMC входит в строку системы.

- [ ] **Step 1: Write the failing test** `export text has one line per interval with labels`.
- [ ] **Step 2: Run, expect FAIL** — `./gradlew :app:testDebugUnitTest --tests 'app.mcleaner.core.cpu.CpuHistoryTest'`.
- [ ] **Step 3: Implement** `exportText`, правки `LogExporter` и README.
- [ ] **Step 4: Run всё** — `./gradlew :app:testDebugUnitTest` → все тесты проходят (было 371 + новые); `./gradlew :app:assembleDebug` → BUILD SUCCESSFUL; на эмуляторе «Выгрузить журнал» → в zip есть `cpu-history.txt` и `traffic.txt`.
- [ ] **Step 5: Commit** — `Diag: export CPU history and netstats; README`.
