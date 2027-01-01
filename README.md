<div align="center">
    <img src="fastlane/metadata/android/en-US/images/icon.png" width="96" alt="aLauncher icon">
    <h1>aLauncher</h1>
    <p>A minimal, text-based Android launcher with real widgets on the home screen.</p>
    <p>
        <a href="https://github.com/SurprisedLurker/aLauncher/releases/latest"><img src="https://img.shields.io/github/v/release/SurprisedLurker/aLauncher?style=flat-square&label=Release" alt="Latest release"></a>
        <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-blue?style=flat-square" alt="License: GPL-3.0"></a>
        <img src="https://img.shields.io/badge/Android-9%2B-3ddc84?style=flat-square" alt="Android 9 or newer">
    </p>
    <p>
        <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="200" alt="Home screen with widgets above the app list">
        <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="200" alt="Resizing and moving widgets">
        <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="200" alt="Choosing a widget">
        <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="200" alt="App drawer">
    </p>
</div>

aLauncher is a fork of [mLauncher](https://github.com/CodeWorksCreativeHub/mLauncher) by CodeWorks Creative Hub, which is itself based on [Olauncher](https://github.com/tanujnotes/Olauncher). It is a separate project: please report aLauncher problems here, not to them.

## What aLauncher adds

- **Widgets above the app list.** Add, resize, move, configure, hide and remove widgets from any app. Without widgets, the home screen looks just like mLauncher's.
- **Widget stacks.** Put several widgets in one spot and swipe sideways to switch between them.
- **Widget search.** Find a widget by name when you add one.
- **Year progress as a percentage** next to the date, with 0, 1 or 2 decimal places. Turn on `Show Percent Of Year Passed` in the settings.
- **No vibration in the settings** unless you turn on `Settings haptic feedback`.

## Install

1. Download the **lite** APK from the [latest release](https://github.com/SurprisedLurker/aLauncher/releases/latest).
2. Open it on your phone and allow your browser or file manager to install apps if asked. If Google Play Protect shows a warning, choose **Install anyway**, which may be under **More details**.
3. Open aLauncher and tap through the setup. Every step is optional.

aLauncher needs Android 9 or newer and can be installed alongside mLauncher.

To get updates automatically, use [Obtainium](https://github.com/ImranR98/Obtainium). This button installs the lite version:

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.surprisedlurker.alauncher%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FSurprisedLurker%2FaLauncher%22%2C%22author%22%3A%22SurprisedLurker%22%2C%22name%22%3A%22aLauncher%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22lite%5C%22%7D%22%7D"><img src=".github/images/badge_obtainium.png" height="48" alt="Get it on Obtainium"></a>

### Lite or full?

Both have the same widgets and settings, and you can switch between them without losing your setup.

| | Lite | Full |
|---|---|---|
| Notification dots | No | Yes |
| Gestures for recent apps, power menu and screenshots | No | Yes |
| Install by tapping the APK | Yes | Blocked in some countries |

In some countries, Play Protect [blocks apps](https://developers.google.com/android/play-protect/warning-dev-guidance) downloaded outside the Play Store if they include accessibility or notification access. The full version includes both for the features above. They stay off until you turn them on.

If the full version is blocked, you can install it from a computer with [adb](https://developer.android.com/tools/adb). Turn on USB debugging on your phone, connect it, and run this in the folder with the APK, using the name of the file you downloaded:

```bash
adb install -r aLauncher-1.12.3.4-full.apk
```

### If Android won't let you turn on a permission

Newer Android versions restrict some permissions for apps installed outside a store. Open your phone's **Settings > Apps > aLauncher**, tap the **⋮** menu in the corner and choose **Allow restricted settings**. Then try again. The menu entry may only appear after Android has refused the permission once.

## Using widgets

| To do this | Do this |
|---|---|
| Add | Long-press the home screen, then **Features > Home Screen Widgets > Add a Widget**. Type in the search box to find one by name |
| Move or resize | Long-press a widget and tap **Edit Widgets**. Drag the widget to move it, or the dots on its edges to resize it |
| Configure | Long-press the widget and open its settings, if it has any |
| Stack | Long-press a widget and tap **Widget Stack > Stack a New Widget Here**. Swipe sideways on the stack to switch widgets |
| Change a stack | Long-press the stack and tap **Widget Stack** to add, reorder or take out widgets |
| Remove | Long-press the widget and tap **Remove Widget** |
| Hide or show all | Long-press a widget and tap **Hide Widgets**. Turn **Show Widgets** back on in the settings |

If there isn't enough room for both, for example in landscape, the apps are shown and the widgets are not.

## Features from mLauncher

<details><summary>List of features (click to expand)</summary>

- Removed clutter, like ads and links.
- You can rename apps in the app-drawer (Renaming apps on the home screen is already supported. Just long-click on an app on the home screen and start
  typing.)
- We have added a lot more options for gestures on the home screen:
    - Gestures are now:
        - Swiping up, down, left, right
        - Clicking on the clock
        - Clicking on the Date
    - Possible actions now include:
        - Open specified app
        - Display app list
        - Locking the screen
        - Show Recent opened apps
        - Opening the notification drawer
        - Opening the quick settings
        - Power Dialog
        - Take A Screenshot
        - Disable Gesture
- You can also position the clock independently of the home apps.
- Change alignment of apps in app-drawer independent of homescreen.
- Change font size of sections of the homescreen independent of each other.
- Lock settings behind biometrics (toggle)
- Optional crash reports as GitHub issues, which you review before sending.
- Added the ability to view app usage time.

</details>

## Privacy

aLauncher has no ads, analytics or tracking. It uses the internet only for weather, and crash reports are sent only if you submit them yourself. See the [privacy policy](PRIVACY.md).

<details><summary>Permissions (click to expand)</summary>

| Permission | Used for |
|---|---|
| `INTERNET` | Weather from Open-Meteo |
| `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION` | Weather for where you are (optional) |
| `QUERY_ALL_PACKAGES` | Showing your apps |
| `PACKAGE_USAGE_STATS` | Screen time and recently used apps |
| `READ_CONTACTS` | Contact search (optional) |
| `BIND_APPWIDGET`, `BIND_REMOTEVIEWS` | Showing widgets. Android still asks before a widget is added |
| `ACCESS_HIDDEN_PROFILES` | Private space on Android 15 and newer |
| `USE_BIOMETRIC` | Locking the settings |
| `EXPAND_STATUS_BAR` | Opening notifications and quick settings with a gesture |
| `REQUEST_DELETE_PACKAGES` | Asking Android to uninstall an app you choose |
| `SET_ALARM` | Opening your alarm app |
| `SET_WALLPAPER` | Setting the wallpaper |
| `VIBRATE` | Haptic feedback |

The full version also has an optional accessibility service for gestures such as opening recent apps, and optional notification access for notification dots.

</details>

## Build it yourself

You need JDK 17 or newer and Android SDK 37. Any values work for the signing variables in a debug build:

```bash
KEY_STORE_PASSWORD=x KEY_ALIAS=x KEY_PASSWORD=x ./gradlew :app:assembleProdDebug
```

For a signed release build, put your keystore at `app/mLauncher.jks`, set the same variables to its real values and run `./gradlew :app:assembleProdRelease`. Never commit the keystore or its password.

## Contribute

Bug reports, ideas and pull requests are welcome in the [issues](https://github.com/SurprisedLurker/aLauncher/issues). Please open an issue before starting on a larger change.

Most translations come from mLauncher's [Crowdin project](https://crowdin.com/project/mlauncher). The texts aLauncher added were machine translated, so corrections are very welcome.

<details><summary>List of translations (click to expand)</summary>

* Arabic
* Chinese
* Czech
* Dutch
* English
* French
* German
* Hebrew
* Italian
* Japanese
* Korean
* Lithuanian
* Polish
* Portuguese
* Romanian
* Russian
* Slovak
* Spanish
* Thai
* Turkish

</details>

## Credits and license

- [mLauncher](https://github.com/CodeWorksCreativeHub/mLauncher) by CodeWorks Creative Hub
- [Olauncher](https://github.com/tanujnotes/Olauncher) by tanujnotes
- [OlauncherCF](https://github.com/OlauncherCF/OlauncherCF)
- Weather data by [Open-Meteo](https://open-meteo.com/) ([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/))

If you'd like to support the original developers, you can [buy them a coffee](https://www.buymeacoffee.com/CreativeCodeCat).

aLauncher is free software under the [GNU General Public License v3](LICENSE).
