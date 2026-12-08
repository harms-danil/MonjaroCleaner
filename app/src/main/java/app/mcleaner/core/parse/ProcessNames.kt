package app.mcleaner.core.parse

import app.mcleaner.core.i18n.tr

/** Plain names for system processes that show up in the CPU list; the real name goes on a second line. */
object ProcessNames {
    fun friendly(name: String): String? {
        exact(name)?.let { return it }
        if (name.startsWith("android.hardware.") || name.startsWith("vendor.")) {
            val what = hardware().entries.firstOrNull { (key, _) -> ".$key" in name }?.value ?: return tr("Драйвер оборудования", "Hardware driver")
            return what + tr(" (драйвер)", " (driver)")
        }
        return null
    }

    private fun exact(name: String): String? = when (name) {
        "surfaceflinger" -> tr("Отрисовка экрана", "Screen drawing")
        "logd" -> tr("Системный журнал", "System log")
        "logcat" -> tr("Чтение системного журнала", "System log reader")
        "kworker" -> tr("Потоки ядра", "Kernel threads")
        "ksoftirqd" -> tr("Прерывания ядра", "Kernel interrupts")
        "kswapd0" -> tr("Ядро: освобождение памяти", "Kernel: memory reclaim")
        "media.codec", "media.swcodec", "mediacodec" -> tr("Кодеки видео и звука", "Video and audio codecs")
        "mediaserver" -> tr("Медиасервер", "Media server")
        "audioserver" -> tr("Звук", "Audio")
        "cameraserver" -> tr("Камера", "Camera")
        "netd" -> tr("Сеть", "Network")
        "vold" -> tr("Накопитель", "Storage")
        "adbd" -> tr("Отладка по ADB", "ADB debugging")
        "init" -> tr("Init (запуск служб)", "Init (service starter)")
        "servicemanager", "hwservicemanager", "vndservicemanager" -> tr("Диспетчер служб", "Service manager")
        "zygote", "zygote64" -> tr("Запуск приложений", "App launcher process")
        "dumpsys" -> tr("Замер нагрузки", "Load measurement")
        else -> null
    }

    private fun hardware() = linkedMapOf(
        "automotive.vehicle" to tr("Данные машины", "Car data"),
        "audio" to tr("Звук", "Audio"),
        "graphics.composer" to tr("Вывод изображения", "Display output"),
        "sensors" to tr("Датчики", "Sensors"),
        "gnss" to "GPS",
        "bluetooth" to "Bluetooth",
        "wifi" to "Wi-Fi",
        "camera" to tr("Камера", "Camera"),
        "power" to tr("Питание", "Power"),
    )
}
