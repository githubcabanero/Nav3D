# Nav3D – simple 3D navigation map (Android, Kotlin)

Features: 3D buildings map, live GPS location, search or long-press to set destination,
route line + distance/time, "Start" for tilted driver's-view that follows your heading.

## Run it
1. Open this folder in Android Studio (Koala or newer), let Gradle sync.
2. Run on a real phone (USB debugging) – best for GPS. Emulator: set a location in Extended Controls.
3. Allow location permission, then search a place or long-press the map.

## Stack (all free, no API keys)
- Map engine: MapLibre Native (org.maplibre.gl:android-sdk)
- Map style / 3D buildings: OpenFreeMap "liberty" (https://openfreemap.org)
- Routing: OSRM public demo server (driving only; for personal testing)
- Search: OpenStreetMap Nominatim (1 request/sec policy)

## Before publishing to Play Store
- Host your own OSRM/Valhalla or use a paid provider (the demo server has no guarantees).
- Use your own tile source / a paid plan if traffic is high.
- Replace default launcher icon; add attribution text for OpenStreetMap.
