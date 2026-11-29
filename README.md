# FTuber

FTuber — власний Android-застосунок для комфортного перегляду відео та Shorts без реклами.
Інтерфейс українською, власний плеер із жестами, налаштування якості й зручна навігація.
Увесь код і ресурси створені з нуля.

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
