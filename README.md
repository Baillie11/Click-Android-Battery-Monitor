# Click Android Battery Monitor

A free Android app for tracking battery level, charging power on supported devices, and unplugged runtime. Export runtime logs to CSV or generate a PDF battery health report when capacity readings are available. Runtime logs and manually entered capacities are stored on the device.

## Download

- [Download the signed v1.4 APK](https://github.com/Baillie11/Click-Android-Battery-Monitor/releases/download/v1.4/click-android-battery-monitor-1.4.apk)
- [Release notes and installation details](https://github.com/Baillie11/Click-Android-Battery-Monitor/releases/tag/v1.4)
- [Click eCommerce Free Tools](https://clickecommerce.com.au/free-tools/)

## Build from source

The app runs on Android 8.0 (API 26) or newer. To build it, install JDK 17 and Android SDK Platform 36. Open the repository in Android Studio or set `ANDROID_HOME` to your Android SDK path and run the Gradle wrapper.

- Windows: `gradlew.bat :app:assembleDebug`
- macOS or Linux: `./gradlew :app:assembleDebug`

The debug APK is written to `app/build/outputs/apk/debug/`. Distribution builds use a separate signing key.
