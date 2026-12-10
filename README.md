# Glowhome

A calm, fast home screen for Android TV. The whole room takes on the color of the app you are looking at, your favorites are one press away, and there are no ads or recommendations.

![Glowhome Home screen, dark](docs/design/home-dark.png)

Built with Kotlin and Jetpack Compose for a 2 GB Xiaomi TV running Android 14 (Google TV).

## On a real TV

Screenshots from a Xiaomi MiTV-MZTU0:

| | |
|---|---|
| **Home, dark** ![Home on the TV, dark](docs/tv/home-dark.png) | **Home, light** ![Home on the TV, light](docs/tv/home-light.png) |
| **All apps** ![All apps on the TV](docs/tv/all-apps.png) | **Arrange favorites** ![Arrange favorites on the TV](docs/tv/arrange.png) |
| **Quick settings** ![Quick settings on the TV](docs/tv/quick-settings.png) | **Screensaver** ![Screensaver on the TV](docs/tv/screensaver.png) |
| **Continue watching** ![Continue watching on the TV](docs/tv/continue-watching.png) | |

On that TV, Glowhome and its Home button helper used about 41 MB of memory, and Google's launcher about 75 MB (PSS, one measurement).

## Features

- **Favorites first.** Home opens on your favorite apps. Hold OK on one to move, remove, hide or uninstall it.
- **Continue watching.** Shows the title, picture and position of the last video in apps that share them, then the apps you opened recently.
- **All apps, A to Z.** New apps appear on their own, with a tile color taken from their icon.
- **Search.** Find an app, or send your words to Google TV, YouTube or Google Play.
- **Inputs.** Switch to an HDMI port and give it your own name. Shows whether it has a signal, on TVs that report it.
- **Quick settings.** Wi-Fi, Bluetooth, theme, volume and picture, without leaving Home.
- **Dark, Light or Auto.** Auto is light from 7:00 to 18:00.
- **Clock screensaver** after five idle minutes on Home. It can also [replace the TV's own screensaver](#use-the-glowhome-screensaver-everywhere).
- **Google TV stays installed**, with its own button in the top bar.
- **Private.** Glowhome has no internet permission, no account and no tracking.

## The design

The app follows these pictures closely. See [Differences from the design](#differences-from-the-design).

| | |
|---|---|
| **Home, light** ![Home, light](docs/design/home-light.png) | **All apps** ![All apps](docs/design/all-apps-dark.png) |
| **Search** ![Search](docs/design/search-dark.png) | **Search, light** ![Search, light](docs/design/search-light.png) |
| **Inputs** ![Inputs](docs/design/inputs-dark.png) | **App options** ![App options](docs/design/app-options-dark.png) |
| **Quick settings** ![Quick settings](docs/design/quick-settings-dark.png) | **Quick settings, light** ![Quick settings, light](docs/design/quick-settings-light.png) |
| **Arrange favorites** ![Arrange favorites](docs/design/arrange-dark.png) | **First run** ![First run](docs/design/first-run-light.png) |
| **Screensaver** ![Screensaver](docs/design/screensaver-dark.png) | |

## Remote control

| Button | What it does |
|---|---|
| Arrows | Move around |
| OK | Open |
| Hold OK | Options for an app, or rename an input |
| Back | Close the current screen |
| Home | Return to Glowhome, once the [Home button helper](#make-the-home-button-open-glowhome) is on |

## Install

You need:

- An Android TV or Google TV on Android 14 or later
- [JDK 17](https://adoptium.net/temurin/releases/?version=17), with `JAVA_HOME` set to it
- The [Android SDK](https://developer.android.com/studio) with platform 35
- [adb](https://developer.android.com/tools/releases/platform-tools)

**1. Point the build at your SDK.** Create `local.properties` in the project folder, or open the project in Android Studio, which does it for you:

```properties
sdk.dir=C:/Users/you/AppData/Local/Android/Sdk
```

**2. Build.** On macOS and Linux use `./gradlew`.

```powershell
.\gradlew.bat :app:assembleRelease
```

**3. Turn on debugging on the TV.** In Settings > System > About, press OK on the build number seven times. Then turn on USB or wireless debugging in Settings > System > Developer options.

**4. Connect and install.** Use your TV's own address. With wireless debugging, the TV shows the port, and you pair once with `adb pair` first.

```powershell
adb connect TV_ADDRESS:5555
```

```powershell
adb install -r app/build/outputs/apk/release/app-release.apk
```

Release builds are signed with your computer's debug key. That is fine for your own TV, but use your own key if you share the APK. A build from another computer has a different key, so uninstall the old one first.

## Make the Home button open Glowhome

Google TV can keep the Home button for itself, even when another launcher is set as the default. Glowhome includes a small accessibility service that opens Glowhome when Home is pressed.

On the TV, open **Settings > Accessibility > Glowhome Home button** and turn it on. It also opens Glowhome when the TV starts or wakes from standby. Google TV may show for a moment first. To give the button back to Google TV, turn it off again.

The helper handles only the Home key, and Android tells it when a Google TV screen opens. It cannot read what is on screen. It runs in its own small process, so the button still answers when the TV is busy.

`adb shell am force-stop com.example.tvdashboard` can switch the helper off. If that happens, turn it on again in Accessibility.

## Use the Glowhome screensaver everywhere

Google TV's screensaver is a separate app, so it still appears over other apps until you choose Glowhome instead:

```powershell
adb shell settings put secure screensaver_components com.example.tvdashboard/.GlowDream
```

It starts after the TV's own idle time, and any button closes it. To bring back the original:

```powershell
adb shell settings delete secure screensaver_components
```

Do this before you uninstall Glowhome, too.

## Continue watching

Android has no way for a launcher to read every app's watch history, so this row has two sources:

1. **The last video in each app**, with its title, picture and position, from apps that share a media session. This needs notification access, which you can open from **Quick settings > Show what's playing**. Some TVs do not offer that setting.
2. **Apps you opened from Glowhome** in the last week. These show the app and the day, not a title.

OK brings the app back to the front. Glowhome cannot open an exact video, because apps do not share a link to it. What happens next is up to the app. This is what YouTube did in testing:

| When you left YouTube | What OK does |
|---|---|
| The video was playing | Carries on with the same video |
| The video was paused | Shows the same video, paused. Press OK to play |
| YouTube has closed since | Opens YouTube's home page, where the video was first in the list |

Some apps share no title at all. Those appear only as recently opened.

Titles and pictures are saved on the TV and go nowhere else. To delete one, hold OK on it and choose **Remove from Continue watching**. Hidden apps are not recorded. Glowhome uses notification access only for media sessions and does not read your notifications.

## Differences from the design

- Wi-Fi shows "Connected" and not the network's name, because Android asks for location permission to read it.
- Picture opens the TV's own screen. Picture modes differ for each TV maker.
- Inputs shows "Signal" or "No signal" only when the TV reports it. The Xiaomi MiTV-MZTU0 does not.
- Favorites always say "Open". Resume is in Continue watching.
- New apps go to All apps. You choose which ones become favorites.

## Permissions

| Permission | Why |
|---|---|
| Bluetooth connect | Opens the pairing screen and counts paired devices |
| Network state | Shows whether the TV is connected |
| Request delete packages | Opens the TV's own uninstall confirmation |
| Accessibility service (optional) | The Home button |
| Notification access (optional) | Titles and pictures in Continue watching |

## Using it on another TV

Most of Glowhome works on any TV with Android 14. Two parts were written for the Xiaomi MiTV-MZTU0:

- **HDMI ports.** `portIds` in [`Pages.kt`](app/src/main/java/com/example/tvdashboard/Pages.kt) holds this TV's input ids. List yours with `adb shell dumpsys tv_input`.
- **Google TV and Bluetooth buttons** in [`MainActivity.kt`](app/src/main/java/com/example/tvdashboard/MainActivity.kt) open Google TV screens. If a screen is missing, Glowhome shows a short message.

To set the colors of an app's tile, add it to `knownApps` in [`Store.kt`](app/src/main/java/com/example/tvdashboard/Store.kt).

## Go back

- **Use Google TV for a moment:** press the Google TV button in the top bar.
- **Give Home back to Google TV:** turn off the Glowhome Home button in Accessibility.
- **Return to an earlier build:** install its APK with `adb install -r`. Your settings stay. This works while `versionCode` is the same and the APK was signed with the same key.
- **Remove Glowhome:**

```powershell
adb uninstall com.example.tvdashboard
```

Google TV is never removed or turned off, so it is there as soon as Glowhome is gone.

## Code

Everything is in `app/src/main/java/com/example/tvdashboard`. The package keeps the project's first name, so updates install over earlier versions.

| File | What is in it |
|---|---|
| `MainActivity.kt` | What is on screen, opening apps, the idle timer |
| `Home.kt` | Home and the screensaver |
| `Pages.kt` | All apps, Inputs, Search, Arrange favorites, First run |
| `Sheets.kt` | Quick settings, App options, Rename |
| `Look.kt` | Colors, text, icons, the glow, focus and tiles |
| `Store.kt` | The app list and saved choices |
| `NowPlaying.kt` | Follows media sessions for Continue watching |
| `GlowDream.kt` | The clock as the TV's screensaver |
| `HomeButtonService.kt` | The Home button helper |

Check a change with:

```powershell
.\gradlew.bat :app:assembleRelease :app:lintDebug
```

## Credits

Fonts: [Bricolage Grotesque](https://github.com/ateliertriay/bricolage) and [Inter](https://github.com/rsms/inter), both under the SIL Open Font License. The license texts are in [`licenses`](licenses).

App names and colors belong to their owners. Glowhome is not affiliated with Google, Xiaomi or any streaming service.
