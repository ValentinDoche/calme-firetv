# Calme

![Version](https://img.shields.io/badge/version-1.12-1e3a5f)
![Platform](https://img.shields.io/badge/platform-Fire%20TV-ff9900)
![Android](https://img.shields.io/badge/Android-5.1%2B%20(API%2022)-3ddc84?logo=android&logoColor=white)
![Language](https://img.shields.io/badge/Java-no%20dependencies-b07219)
![Root](https://img.shields.io/badge/root-not%20required-2ea44f)
[![License](https://img.shields.io/badge/license-MIT-blue)](LICENSE)
[![Ko-fi](https://img.shields.io/badge/Ko--fi-support-ff5e5b?logo=kofi&logoColor=white)](https://ko-fi.com/valentindoche/donate)

A minimalist home screen for Fire TV: wallpaper, big clock, weather and a single row of apps. No ads, no account, no root.

The look is inspired by Hearth, a home screen for LG webOS TVs. The interface is available in English, French, Spanish, Italian and German, and follows the Fire TV language by default.

![Calme home screen](docs/accueil.jpg)

## Features

- **Home screen**: wallpaper, clock, date, weather and one centered row of apps.
- **App menu** (long press on OK, or the Menu button): move, rename, change icon, hide, app info, uninstall.
- **App manager**: every launchable app, shown or hidden with one press.
- **Live settings**: the home screen updates behind the panel as you change it.
- **Amazon home mask**: when you press Home, your wallpaper covers the Amazon home screen, then the content fades in.
- **Wallpapers and fonts**: eight photos, a gradient and nine fonts, or your own picture.
- **Light**: plain Java on Android framework APIs, no dependencies.

| Settings | App menu |
|---|---|
| ![Settings panel](docs/reglages.jpg) | ![App menu](docs/menu.jpg) |

![Moving an app](docs/deplacer.jpg)

## Compatibility

Tested only on a **Fire TV Stick 4K (1st gen, AFTMM) running Fire OS 6.7.1.1**. Other models may work, but the Home button handling depends on the Fire OS version.

## Installation

There is no prebuilt APK yet, so [build it](#build) first.

### 1. Connect to the Fire TV

You need [ADB](https://developer.android.com/tools/releases/platform-tools) on your computer.

1. On the Fire TV, open **Settings > My Fire TV > About** and press OK seven times on the device name.
2. Go back to **Developer options** and turn on **ADB debugging**.
3. Find the IP address in **About > Network**.
4. Connect, then accept the prompt on the TV:

```sh
adb connect <FIRE_TV_IP>:5555
```

### 2. Install Calme

```sh
adb install -r launcher/build/calme.apk
adb shell am start -n tv.calme.launcher/.MainActivity
```

### 3. Open Calme with the Home button

Fire OS does not let you replace its launcher. Calme relies on a separate app, **Launcher Manager Mini v2** by SweenWolf, available on the XDA forums.

1. Install it and grant its permissions:

```sh
adb shell pm grant com.wolf.minilm android.permission.READ_LOGS
adb shell appops set com.wolf.minilm SYSTEM_ALERT_WINDOW allow
adb shell dumpsys deviceidle whitelist +com.wolf.minilm
```

2. Open it and choose **Calme** as the custom launcher.
3. Select **Generate Token** and type the PIN shown on the TV.
4. Set the status to **Active** and tick **Launch on Boot**.

### 4. Hide the Amazon home screen (optional)

Fire OS always opens its own home screen first, for about half a second. To let Calme cover it:

```sh
adb shell pm grant tv.calme.launcher android.permission.READ_LOGS
adb shell appops set tv.calme.launcher SYSTEM_ALERT_WINDOW allow
adb shell dumpsys deviceidle whitelist +tv.calme.launcher
```

Restart Calme afterwards:

```sh
adb shell am force-stop tv.calme.launcher
adb shell am start -n tv.calme.launcher/.MainActivity
```

A brief flash can remain: in tests, the mask appeared 130 to 345 ms after the key press.

## Customization

Most options are in **Settings** on the home screen. Your own wallpaper is sent from your computer.

**Wallpaper**

```sh
adb push wallpaper.jpg /sdcard/Android/data/tv.calme.launcher/files/wallpaper.jpg
adb shell am start -n tv.calme.launcher/.MainActivity --es reload 1
```

**App icon**: in the app menu, choose **Change icon**, then **Browse files** to pick a picture from the Fire TV storage or a USB drive. You can also push a square image from your computer:

```sh
adb push icon.png /sdcard/Android/data/tv.calme.launcher/files/icons/icon.png
```

In Git Bash on Windows, put `MSYS_NO_PATHCONV=1` before commands that contain `/sdcard`.

## Build

The build script runs in Git Bash on Windows, without Gradle. It expects this layout, which is not included in the repository:

```text
tools/
  jdk/<jdk-17>/
  sdk/build-tools/<version>/
  sdk/platforms/<version>/android.jar
```

Versions used: JDK 17, Android build-tools 15 and platform 35.

```sh
VERSION_CODE=22 VERSION_NAME=1.12 bash launcher/build.sh
```

The APK is written to `launcher/build/calme.apk`. A local signing key is created on the first build. Keep it: Android refuses updates signed with a different key.

## Permissions and privacy

| Permission | Why |
|---|---|
| `INTERNET` | Weather from [Open-Meteo](https://open-meteo.com/). Only the city you type and its coordinates are sent. |
| `READ_LOGS` | Detects the Home key press in the system log. Log lines are not stored or sent. |
| `SYSTEM_ALERT_WINDOW` | Shows the wallpaper over the Amazon home screen. |
| `READ_EXTERNAL_STORAGE` | Lists your pictures in the icon file browser. Asked the first time you open it. |
| `RECEIVE_BOOT_COMPLETED` | Restarts the mask and opens Calme early after a reboot. |

`READ_LOGS` and `SYSTEM_ALERT_WINDOW` are only needed for the mask. There are no ads or analytics.

## Troubleshooting

- **Calme is missing from Launcher Manager's list**: run `adb shell am force-stop com.wolf.minilm`, then open it again.
- **The pairing PIN does not appear, or error 500**: the Amazon package that displays it is probably disabled. Run `adb shell pm enable com.amazon.storm.lightning.tutorial`.
- **Home opens the Amazon screen**: check that Launcher Manager is installed and its status is **Active**.

## Credits

- Wallpapers and fonts: see [ATTRIBUTIONS.md](ATTRIBUTIONS.md).
- Weather data: [Open-Meteo](https://open-meteo.com/).
- Home button redirection: Launcher Manager Mini by SweenWolf.

## Support

If Calme is useful to you, you can [support me on Ko-fi](https://ko-fi.com/valentindoche/donate).

## License

The code is released under the [MIT License](LICENSE). The wallpaper photos, the fonts and the app logos in the screenshots are not covered by it: see [ATTRIBUTIONS.md](ATTRIBUTIONS.md).

Personal project, not affiliated with Amazon, Google, Free or LG. Names and logos belong to their respective owners.
