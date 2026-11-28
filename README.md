# FTuber

Власний Android-застосунок для перегляду YouTube-відео та Shorts без реклами.
Код і ресурси пишуться з нуля: жодного імпорту з `NewTubeV2` чи GreenTuber.

## Середовище збірки

- JDK 17
- Android SDK: platform 35, build-tools 35 (`ANDROID_HOME=C:\Android\Sdk`)
- Лише Gradle wrapper 8.7 (`gradlew.bat`), глобальний Gradle не потрібен

```powershell
.\gradlew.bat :domain:test ktlintCheck assembleDebug --no-daemon
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

## Модулі

| Модуль | Призначення |
| --- | --- |
| `:domain` | Чистий Kotlin: моделі, контракти репозитаріїв, утиліти |
| `:data` | InnerTube-транспорт, Room, DataStore, Hilt-біндинги |
| `:player` | Media3, власні Compose-контроли, жести |
| `:app` | Compose UI, навігація, ViewModel, тема |

Версії всіх залежностей зафіксовані в `gradle/libs.versions.toml`.

## Ліцензія

MIT — див. [LICENSE](LICENSE).
