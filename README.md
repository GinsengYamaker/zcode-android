# ZCode Mobile

*[English version](README.en.md)*

Неофициальный Android-клиент для официальной страницы удалённого управления ZCode.
Проект создан на основе `https://github.com/woshihoujinxin/zcode-mobile-android` и доработан
для локального использования: русский интерфейс, мобильный viewport и более ограниченная
обработка pairing-секретов.

## Возможности

- подключение компьютера только после явного сканирования QR-кода;
- официальная remote-страница в WebView;
- шифрование pairing URL ключом Android Keystore;
- foreground-сервис с общим уведомлением о работе сессии;
- запрет cleartext HTTP, внешних deep link и автоматической передачи ссылок другим приложениям.

LAN-консоль, direct-режим, download bridge и JS-мост уведомлений удалены. Уведомления
о содержимом задач поэтому не создаются.

## Приватность

`sid` в remote/v4 является bearer-секретом. Не публикуйте QR-код, полный remote URL,
скриншоты с ним, логи, Preferences и файлы рабочего workspace.

OAuth выполняется в WebView для совместимости с официальным callback. Навигация главного
фрейма ограничена сохранённым remote URL и точным списком hosts. Это не заменяет переход
на системный браузер/AppAuth и не является полным сетевым firewall для subresources.

## Сборка

Нужны JDK 21, Android SDK 34 и Gradle Wrapper. Локальный `local.properties` не добавляйте в Git.

```bash
export JAVA_HOME=/path/to/jdk-21
export ANDROID_HOME=/path/to/android-sdk
./gradlew clean testDebugUnitTest assembleDebug assembleRelease lintDebug lintRelease
```

Обе сборки используют `debuggable=false`. Debug-вариант всё равно подписан отладочным
сертификатом и не предназначен для распространения.

### Подпись release

Release подписывается только при заданных всех четырёх переменных окружения:

- `ZCODE_RELEASE_STORE_FILE` — абсолютный путь к keystore вне репозитория;
- `ZCODE_RELEASE_STORE_PASSWORD`;
- `ZCODE_RELEASE_KEY_ALIAS`;
- `ZCODE_RELEASE_KEY_PASSWORD`.

Если задана только часть переменных, сборка остановится с ошибкой. Пароли и keystore
не должны попадать в Git, README, issue или логи CI. После сборки проверьте APK:

```bash
apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
```

Смена сертификата несовместима с обновлением поверх APK, подписанного другим ключом:
Android потребует удалить старое приложение вместе с его локальными данными.

## Права и публикация

Upstream: `https://github.com/woshihoujinxin/zcode-mobile-android`.
Автор upstream подтвердил пользователю разрешение на условиях MIT 22.12.2026. Условия
приведены в [LICENSE](LICENSE), происхождение — в [NOTICE.md](NOTICE.md). Публичный
`LICENSE` в upstream на дату проверки отсутствовал. Старые APK и каталог `assets/`
из исходного репозитория в этот проект не включены.

Этот клиент не связан с Z.ai и не является официальным продуктом Z.ai.
