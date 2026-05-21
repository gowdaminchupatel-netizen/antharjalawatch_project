# Anthar-Jala Watch

This is a complete runnable Kotlin Android app for community groundwater monitoring.

It works without Firebase, Google Maps, Gemini, or API keys. Data is stored locally on the device so it can be built and tested immediately in Android Studio.

## Features

- Demo OTP login. Use OTP `123456`.
- Borewell logging with depth, installation year, yield, and approximate GPS.
- Manual demo location button for emulator testing.
- Local persistent storage using `SharedPreferences`.
- Custom water-stress heatmap view.
- Safe, moderate, and critical stress classification.
- Cluster-style community statistics.
- Smart alerts.
- Recharge guidance based on the latest water stress.

## Run

Open this folder in Android Studio:

```text
C:\Users\Admin\OneDrive\Desktop\proj_76
```

Then run:

```powershell
.\gradlew clean
.\gradlew assembleDebug
```

Press the Android Studio Run button with an emulator selected.

## Test Data

Safe:

```text
Depth: 55
Year: 2018
Yield: 1200
```

Moderate:

```text
Depth: 110
Year: 2015
Yield: 650
```

Critical:

```text
Depth: 170
Year: 2012
Yield: 250
```

For emulator testing, tap **Use Demo Location** if GPS is not available.
