# GeekTUN

An Android app that shares the phone's internet over Wi-Fi through the VPN already connected on the device. Root is required, there is no way around it.

Other solutions may rely on nftables, which some kernels do not have (tested on Pixel 7), so everything works without that package.

If the tunnel stops working, traffic is blocked and does not reveal the real IP.

## Features

- Shares Wi-Fi; connected devices use the active VPN tunnel.
- TTL fixation, the hop count is masked with the old bypass through TTL substitution.

## Requirements

- Android 11 or newer, arm64.
- Root through KernelSU or Magisk.
- A VPN app that keeps a `tun` interface.

## How it works

A policy rule and a routing table send traffic from the hotspot subnet into the tunnel. TTL is fixed by `sing-box`, which ships inside the APK.

## Build

JDK 17 or newer and Android SDK with platform 35 and build-tools 35.0.0 are required.

```bash
export ANDROID_SDK="$HOME/Android/Sdk"
./scripts/fetch-core.sh
./scripts/build.sh
```

`fetch-core.sh` downloads the arm64 `sing-box` release into `app/assets/`. `build.sh` builds the APK and signs it with a local debug key. The result is `GeekTUN.apk`.

## Install

```bash
adb install -r GeekTUN.apk
```

Open the app, grant the root request, set the network name and password, pick the modes and press **SHARE**. A new package needs a new root grant.

If the system hotspot is already on, the button stays disabled until it is turned off.

## Limitations

- The VPN has to be connected before sharing starts.
- IPv6 traffic from connected devices is not routed into the tunnel.

## Recommendations

- Use residential proxies, mobile ones preferably.
- Make sure the device cannot automatically connect to any other networks that would reveal the real location.
- Turn off GPS.
- If a phone is connecting, remove the SIM card or enable airplane mode.
- Reboot the device before connecting to the proxied network.

## Project layout

```
app/                 sources, resources and fonts
app/assets/sing-box  core for TTL fixation, downloaded by scripts/fetch-core.sh
scripts/build.sh     APK build and signing
scripts/fetch-core.sh
```

## License

The code is released under the Apache License 2.0, see `LICENSE`.

OpenDyslexic is distributed under the SIL Open Font License 1.1, see `app/assets/fonts/OFL.txt`.
