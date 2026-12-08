package app.mcleaner.core.diag

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLinksTest {
    private val processes = """
        *APP* UID 1000 ProcessRecord{8ba9b0b 4051:com.logstas.myregion/1000}
            Connections:
              - ConnectionRecord{5d515c u0 CR FGS android.ext.services/.notification.Assistant:@e7433cf}
              - ConnectionRecord{27dc84a u0 CR !FG !VIS com.ecarx.car/.CarService:@86d99b5}
              - ConnectionRecord{2e64c0c u0 CR com.ecarx.car/.CarService:@5ceab3f}
            Published Providers:
              - com.logstas.myregion.Provider
                -> ContentProviderRecord{d9dab9a u0 com.logstas.myregion/.Provider}
            Connected Providers:
              - a9912f5/com.android.providers.settings/.SettingsProvider->4051:com.logstas.myregion/1000 s1/1 u0/0 +1h59m51s481ms
    """.trimIndent()

    private val services = """
          * ServiceRecord{8e68711 u0 com.logstas.myregion/.MainService}
            app=ProcessRecord{8ba9b0b 4051:com.logstas.myregion/1000}
              * Client AppBindRecord{b6fd664 ProcessRecord{35b7325 1605:system/1000}}
              * Client AppBindRecord{b6fd665 ProcessRecord{35b7326 2300:ru.monjaro.pairs/u0a77}}
          * ServiceRecord{f74e076 u0 com.logstas.myregion/.Other}
            app=ProcessRecord{8ba9b0b 4051:com.logstas.myregion/1000}
              * Client AppBindRecord{d5c2c93 ProcessRecord{35b7325 1605:system/1000}}
    """.trimIndent()

    @Test
    fun `services it is bound to and providers it uses`() {
        assertEquals(
            listOf("android.ext.services/.notification.Assistant", "com.ecarx.car/.CarService", "com.android.providers.settings/.SettingsProvider"),
            AppLinks.uses(processes, self = "com.logstas.myregion"),
        )
    }

    @Test
    fun `its services and who is bound to them`() {
        assertEquals(listOf("com.logstas.myregion/.MainService", "com.logstas.myregion/.Other"), AppLinks.services(services))
        assertEquals(listOf("system", "ru.monjaro.pairs"), AppLinks.clients(services, self = "com.logstas.myregion"))
    }
}
