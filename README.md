# FTuber

FTuber — власний Android-застосунок для комфортного перегляду відео та Shorts без реклами.
Інтерфейс українською, власний плеер із жестами, налаштування якості й зручна навігація.
Увесь код і ресурси створені з нуля.

## Скріншоти

<table>
  <tr>
    <td align="center"><img src="screenshots/01-home.png" width="200" alt="Головна стрічка"><br><b>Головна</b></td>
    <td align="center"><img src="screenshots/02-watch.png" width="200" alt="Сторінка відео"><br><b>Відео</b></td>
    <td align="center"><img src="screenshots/04-shorts.png" width="200" alt="Shorts"><br><b>Shorts</b></td>
  </tr>
  <tr>
    <td align="center" colspan="2"><img src="screenshots/03-fullscreen-landscape.png" width="400" alt="Повний екран у горизонтальному режимі"><br><b>Повний екран</b></td>
    <td align="center"><img src="screenshots/05-settings.png" width="200" alt="Налаштування"><br><b>Налаштування</b></td>
  </tr>
</table>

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
