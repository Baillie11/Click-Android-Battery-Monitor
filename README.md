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

## Charging diagnostics

The prominent charging label uses a time-weighted average over the last 30 seconds of consecutive positive samples taken while Android reports charging. Measurements normally arrive every five seconds. A missing or non-positive sample or a gap over ten seconds resets the rolling window. The first classification uses the exact thresholds below. Later transitions need to cross a threshold by 0.25 W in the direction of the change. A sustained class means it was reached by a complete rolling window.

| Speed | Net power into the battery |
| --- | --- |
| Very Slow Charging | Above 0 W and below 2.5 W |
| Slow Charging | 2.5 W to below 5 W |
| Normal Charging | 5 W to below 10 W |
| Fast Charging | 10 W to below 20 W |
| Super Fast Charging | 20 W to below 30 W |
| Ultra Fast Charging | 30 W and above |

The thresholds and hysteresis are defined in `ChargingDiagnostics`. The app multiplies Android's signed battery current in microamps by battery voltage in millivolts and divides by 1,000,000,000 to give watts. A valid zero means no net current. A negative value means the battery is supplying power. Unsupported or implausible readings are marked unavailable. Android reports broad wired, USB, wireless and dock categories where supported. The charger limit appears only when the device provides plausible limit values. The app does not measure adapter output or total device consumption, or identify PD, PPS, Quick Charge, Samsung modes, Qi or Qi2 from battery readings.

### Sessions and charger comparisons

A session starts at the first observed connected sample. A different reported source starts a new session. Unplugging for at least ten seconds ends the session at its last connected sample. A same-source interruption under ten seconds stays in the same session. To compare two chargers or cables that Android reports as the same source, leave the monitor open and unplug for at least ten seconds before connecting the second setup. Compare sessions at similar starting battery percentages and temperatures, with similar device usage.

The app stores an active session and the latest ten completed sessions locally. It saves when the session or connection changes, about every 15 seconds while visible, and when the activity stops. After reopening, a matching source within 15 minutes may resume the session when the elapsed and wall clocks agree. Disconnects or charger swaps while the app is away may be missed. The rolling classification starts fresh after backgrounding or a restart. The app samples charging diagnostics while the screen is visible. Gaps in observation are excluded from power, energy, temperature and charging duration totals. Charging duration includes observed intervals where Android reports charging and telemetry does not show zero or negative current.

Initial and last power are the first valid reading and the last observation, respectively. Average power and net energy integrate only adjacent valid connected samples, including zeros and battery draw, so an underpowered setup can yield negative net energy. Graphs keep positive charging and negative draw on the same axis. The live graph shows up to 15 minutes. The PDF graph uses bounded, reduced history for long sessions while statistics use all valid observed intervals.

Choose **Charging sessions** under the graph to compare recent averages and peaks or select a session to export its PDF. Charging reports include battery levels, observed duration, connection, power, energy, temperature and measurement limitations. The **Battery health** card still exports the existing certificate, and **Unplugged runtime test** still exports its CSV. Watch exports without a document picker use the existing watch export folder.

### Development builds and checks

The `phone` and `wear` variants keep their existing application IDs and Android 11 minimum. The `classicPhone` variant uses the original public Android app ID and Android 8 minimum. An in-place update to any installed app requires the same signing key. Debug APKs use the development key.

Run from the repository root with JDK 17 and SDK Platform 36:

```text
gradlew.bat :app:diagnosticsCheck assembleDebug assemblePhoneDebugAndroidTest lintPhoneDebug lintWearDebug lintClassicPhoneDebug
```

The dependency-free JVM checks use simulated charging samples. To run Android integration checks, install the phone debug APK and its test APK on a development phone or emulator and run:

```text
adb shell am instrument -w au.com.clickecommerce.batterytester.monitor.test/au.com.clickecommerce.batterytester.ChargingIntegrationChecks
```

The instrumentation checks persisted session data and opens both generated PDFs using Android's PDF renderer. For physical validation, compare charging readings on wired and wireless setups, verify background/restart behavior and PDF readability, and run an unplugged test through CSV export on a phone and watch.
