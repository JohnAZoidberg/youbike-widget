# YouBike Widget

An Android widget that displays real-time YouBike station availability in Taipei and New Taipei.

![Screenshot](screenshot.png)

## Obtainium and signed releases

For phone updates, add https://github.com/JohnAZoidberg/youbike-widget
to Obtainium once the first signed release is published. Install `youbike-widget.apk`
through Obtainium and approve update prompts as needed. The release ID is
`me.danielschaefer.android.youbike`. An older debug APK using that ID may need to be
uninstalled if its signature differs. Uninstalling deletes local app data.
After switching, add your widgets again and grant location access.

Debug builds have a Dev label and use `me.danielschaefer.android.youbike.debug`.
They can coexist with the release. For local testing, build with
`./gradlew :app:assembleDebug`, then run
`adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk` with your emulator serial.

### Publishing

After testing and pushing the intended commit, publish a new increasing
`vMAJOR.MINOR.PATCH` tag, for example `git tag v1.0.1` then
`git push origin v1.0.1` if that version is unused and higher than prior releases.
GitHub Actions runs the release unit test task, builds, signs and verifies
the APK, then creates the release. The tag without v sets `releaseVersion`.
The version code is major × 1,000,000 + minor × 1,000 + patch + 1.
Use decimal components without leading zeros, major up to 2099 and
minor and patch up to 999.

The release uses Blading Tag’s shared single-key PKCS12 file
`~/blading-tag.p12`. Keep secure backups of the original file and password.
Each repository has separate Actions secrets. Anyone able to change a
signing workflow could compromise every app using this key. Restrict tag
and workflow access to trusted maintainers. To restore missing secrets
from the original key, enter the password only at the hidden prompt.

```bash
base64 -w0 ~/blading-tag.p12 | gh secret set ANDROID_KEYSTORE_BASE64 -R JohnAZoidberg/youbike-widget
gh secret set ANDROID_KEYSTORE_PASSWORD -R JohnAZoidberg/youbike-widget
```

## Features

- Shows **up to 25 nearby stations** based on your location
- Displays up to **3 favorite stations** (configurable)
- Table format showing:
  - Station name (Chinese)
  - Distance from current location
  - Available spots (for returning bikes)
  - Available bikes (for renting)
- Color-coded availability (green/yellow/red)
- Dark mode support
- Updates every 15 minutes in the background
- Timestamp showing data freshness

## Requirements

- Android 15 (API 35) or higher
- Location permission (optional, for nearest stations)
- Internet connection

## Quick Start (NixOS)

```bash
# Enter development shell
nix develop

# Build and install on connected phone
build-apk assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Long-press the home screen, open **Widgets**, and find **YouBike Widget**. Add either view or place both side by side.

- **YouBike Stations** shows a table of nearby and favorite stations.
- **YouBike Map** shows nearby stations on a north-up street map. Allow location access for this view. The blue dot marks your position. Each dark dot marks a station and connects to its count box. Each marker shows empty docks under P on the left and available bikes under the bicycle on the right. Each count is red for zero, amber for 1–3, and green for 4 or more. In crowded areas the closest marker takes priority. Tap the map to refresh.

The map widget downloads visible tiles from [OpenStreetMap](https://www.openstreetmap.org/copyright) (© OpenStreetMap contributors). Tile requests reveal the approximate area to the tile server. The app caches up to 32 MiB of tiles and needs no API key. If tiles are missing, station counts remain visible. Using only the table makes no tile requests.

## Building

### Using Nix (NixOS)

```bash
# Enter development shell
nix develop

# Build debug APK (uses steam-run for FHS compatibility)
build-apk assembleDebug

# Build release APK
build-apk assembleRelease
```

The APK will be at `app/build/outputs/apk/debug/app-debug.apk`.

### Using GitHub Actions

Main builds provide debug and unsigned release artifacts. Use signed GitHub Releases for phone updates.

### Standard Android Build

```bash
# Requires Android SDK and JDK 17
./gradlew assembleDebug
```

## Configuration

### Favorite Stations

Edit `app/src/main/kotlin/me/danielschaefer/android/youbike/Config.kt`:

```kotlin
val FAVORITE_STATION_IDS = listOf(
    "500101232", // 捷運古亭站(3號出口)
    "500101105", // 和平金山路口
    "500112054", // 松山高中
)
```

### Finding Station IDs

Use the included helper script:

```bash
# Download fresh data (Taipei, and optionally New Taipei)
curl -s "https://tcgbusfs.blob.core.windows.net/dotapp/youbike/v2/youbike_immediate.json" -o sample_data.json
curl -s "https://data.ntpc.gov.tw/api/datasets/010e5b15-3823-4b20-b401-b1cf000550c5/json?page=0&size=2000" -o sample_data_ntpc.json

# Search by name or area
python find_stations.py 大安
python find_stations.py "MRT"
python find_stations.py 捷運

# List all areas
python find_stations.py --areas
```

## Installation

### Via ADB (recommended)

Connect your phone via USB with USB debugging enabled:

```bash
# Check device is connected
nix develop --command adb devices

# Install (use -r to reinstall/update)
nix develop --command adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Manual Installation

1. Transfer `app/build/outputs/apk/debug/app-debug.apk` to your device
2. Install the APK (enable "Install from unknown sources" if needed)

### After Installing

1. Open the **YouBike Widget** app and grant location permission
2. Long-press on your home screen → Widgets → **YouBike 站點**
3. Add the widget to your home screen

## Debugging

Debug builds include a receiver that triggers a widget update from adb (works while the phone is locked):

```bash
adb shell am broadcast -a me.danielschaefer.android.youbike.DEBUG_REFRESH -p me.danielschaefer.android.youbike.debug
adb logcat -s YouBikeWorker YouBikeWidget
```

## Data Source

Station data is fetched from the official open data APIs of Taipei City and New Taipei City:
```
https://tcgbusfs.blob.core.windows.net/dotapp/youbike/v2/youbike_immediate.json
https://data.ntpc.gov.tw/api/datasets/010e5b15-3823-4b20-b401-b1cf000550c5/json?page=0&size=2000
```

## Tech Stack

- Kotlin
- Jetpack Compose + Glance (widget UI)
- Ktor (HTTP client)
- WorkManager (background updates)
- FusedLocationProvider (GPS)
- Nix Flakes (reproducible builds)

## License

MIT
