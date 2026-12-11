<p align="center">
  <img src="docs/icon.png" width="120" alt="GeekTUN">
</p>

<h1 align="center">GeekTUN</h1>

<p align="center">Wi-Fi hotspot through the phone's VPN. TTL masking. Root only.</p>

<p align="center">
  <a href="LICENSE"><img alt="License" src="https://img.shields.io/badge/license-Apache--2.0-blue.svg"></a>
  <img alt="Platform" src="https://img.shields.io/badge/platform-Android%2011%2B%20%C2%B7%20arm64-3DDC84.svg">
  <img alt="Root" src="https://img.shields.io/badge/root-required-orange.svg">
</p>

<p align="center"><a href="#русский">Русский</a> · <a href="#english">English</a></p>

## Русский

Приложение для Android, которое раздаёт интернет с телефона через VPN, уже подключённый в системе. Рут нужен, без этого никак.

Другие решения могут полагаться на nftables, которого нет в некоторых ядрах (тестировалось на Pixel 7), поэтому всё работает без этого пакета.

Если туннель перестаёт работать, трафик блокируется, не раскрывая реальный IP.

### Что умеет

- Раздаёт Wi-Fi, а интернет на подключённых устройствах передаётся через активный туннель VPN.
- Длина маршрута маскируется древним обходом через подмену TTL (провайдер не видит факт раздачи трафика).

### Требования

- Android 11 или новее, arm64.
- Рут, подойдёт любой менеджер.
- Приложение VPN, которое держит интерфейс `tun`.

### Как работает

Для подсети точки доступа задаётся правило и таблица маршрутов, и интернет с подключённых устройств направляется в туннель. TTL фиксирует `sing-box`, который поставляется в APK.

### Сборка

Нужны JDK 17 или новее и Android SDK с platform 35 и build-tools 35.0.0.

```bash
export ANDROID_SDK="$HOME/Android/Sdk"
./scripts/fetch-core.sh
./scripts/build.sh
```

`fetch-core.sh` скачивает сборку `sing-box` для arm64 в `app/assets/`. `build.sh` собирает APK и подписывает его локальным отладочным ключом. Результат — `GeekTUN.apk`.

### Установка

```bash
adb install -r GeekTUN.apk
```

Откройте приложение, выдайте доступ, задайте имя сети и пароль, выберите режимы и нажмите **SHARE**. Новому пакету нужно заново выдать доступ.

Если системная точка доступа уже включена, кнопка останется неактивной, пока её не выключить.

### Ограничения

- Трафик IPv6 блокируется.

### Рекомендации

- Использовать резидентские прокси, лучше мобильные.
- Убедиться в том, что устройство не может автоматически подключиться ни к каким другим сетям, которые раскрывали бы реальное местоположение.
- Отключить GPS.
- Если подключается телефон, вытащить сим-карту или включить режим полёта.
- Перезагрузить устройство перед подключением к проксированной сети.

### Структура

```
app/                 исходники, ресурсы и шрифты
app/assets/sing-box  ядро для фиксации TTL, скачивается scripts/fetch-core.sh
scripts/build.sh     сборка и подпись APK
scripts/fetch-core.sh
```

### Лицензия

Код распространяется по Apache License 2.0.

Шрифт OpenDyslexic распространяется по SIL Open Font License 1.1.

## English

An Android app that shares the phone's internet over Wi-Fi through the VPN already connected on the device. Root is required, there is no way around it.

Other solutions may rely on nftables, which some kernels do not have (tested on Pixel 7), so everything works without that package.

If the tunnel stops working, traffic is blocked and does not reveal the real IP.

### Features

- Shares Wi-Fi and routes connected devices through the active VPN tunnel.
- The hop count is masked with the old bypass through TTL substitution.

### Requirements

- Android 11 or newer, arm64.
- Root, any manager will do.
- A VPN app that keeps a `tun` interface.

### How it works

A policy rule and a routing table send traffic from the hotspot subnet into the tunnel. TTL is fixed by `sing-box`, which ships inside the APK.

### Build

JDK 17 or newer and Android SDK with platform 35 and build-tools 35.0.0 are required.

```bash
export ANDROID_SDK="$HOME/Android/Sdk"
./scripts/fetch-core.sh
./scripts/build.sh
```

`fetch-core.sh` downloads the arm64 `sing-box` release into `app/assets/`. `build.sh` builds the APK and signs it with a local debug key. The result is `GeekTUN.apk`.

### Install

```bash
adb install -r GeekTUN.apk
```

Open the app, grant root access, set the network name and password, pick the modes and press **SHARE**. A new package needs a new root grant.

If the system hotspot is already on, the button stays disabled until it is turned off.

### Limitations

- IPv6 traffic is blocked.

### Recommendations

- Use residential proxies, mobile ones preferably.
- Make sure the device cannot automatically connect to any other networks that would reveal the real location.
- Turn off GPS.
- If a phone is going to be connected, remove the SIM card or enable airplane mode.
- Reboot the device before connecting to the proxied network.

### Project layout

```
app/                 sources, resources and fonts
app/assets/sing-box  core for TTL fixation, downloaded by scripts/fetch-core.sh
scripts/build.sh     APK build and signing
scripts/fetch-core.sh
```

### License

The code is released under the Apache License 2.0.

OpenDyslexic is distributed under the SIL Open Font License 1.1.
