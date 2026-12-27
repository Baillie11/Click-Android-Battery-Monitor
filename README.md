# Click Battery Monitor for Galaxy Watch

Standalone battery monitor for Galaxy Watch4 and newer Wear OS Galaxy Watch models, and for Android phones running Android 11 or later. Open the source in Android Studio with JDK 17 and Android SDK 36, or run `gradlew.bat assembleDebug lintWearDebug lintPhoneDebug` to build and check both APKs. The debug APKs are in `app/build/outputs/apk/wear/debug` and `app/build/outputs/apk/phone/debug`.

The live screen shows watts entering or leaving the battery when the device exposes current and voltage. While plugged in, the charger may power the device directly, so battery telemetry cannot give total device consumption. The charge-rate graph displays up to 15 minutes of foreground readings, with positive values for charging and negative values for battery draw.

## Install and test

Enable ADB debugging on the watch and [pair or connect over Wi-Fi](https://developer.android.com/training/wearables/get-started/creating#setup). Run this from the folder containing the signed APK.

    adb install -r "click-battery-monitor-galaxy-watch-1.0.apk"

Unplug the watch, then select **Start test**. Keep the tester open for continuous sampling. The app keeps the screen awake while it is visible and recording, which contributes to measured drain. Select **Stop test**, then **Export CSV** to choose a log.

Battery health and the PDF certificate require original design capacity and measured full-charge capacity. If the watch does not supply both, enter known values under **Enter capacities**. The certificate labels manual readings and includes the watch model. Charging power and ETA depend on the available telemetry and observed battery trend.

If the watch has a file picker, choose a destination there. Otherwise, retrieve CSV and PDF exports from the connected watch with:

    adb pull /sdcard/Android/data/au.com.clickecommerce.batterytester.wear/files/exports ./watch-exports
