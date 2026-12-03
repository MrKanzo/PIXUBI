# PIXUBI Android roster import

The 12 web characters append to the Android catalog; the original eight series retain their names and enum order. The save format and preference names are unchanged. The original Genesis random pool and deterministic enemy pool remain the original eight series.

Source: `PIXUBI-Android-Roster-Art-v1.zip`, web v10, commit `fc6dec75309a286598ee7dfdb60828b19f80e6ce`.
Archive SHA-256: `4ebecf7a4f6ba3edb00542dfb4ac0eeca09468c184928ed55d20ac5c076d42d1`.

| Web ID | Saved Android ID | Name |
| --- | --- | --- |
| sai | SAI | Сай-9 |
| vira | VIRA | Віра-Люкс |
| shum | SHUM | Шум-4 |
| sova | SOVA | Сова-17 |
| plyushch | PLYUSHCH | Плющ-0 |
| mavka | MAVKA | Мавка-Нуль |
| karto | KARTO | Карто |
| lira | LIRA | Ліра-К |
| kliuch | KLIUCH | Ключик-12 |
| bast | BAST | Бастіон-П |
| arka | ARKA | Арка-5 |
| bit | BIT | Біт-Мара |

| Source stage | Android tier |
| --- | --- |
| 1 | MK1 |
| 2 | MK2 |
| 3 | MK3 |
| 4 | MK4 |

No source stage maps to OMEGA. If an existing game achievement grants OMEGA to a new character, its mechanics still work and the MK4 illustration remains displayed; no fifth illustration is invented.

The 48 portrait files are copied byte for byte. Sova's four six-frame WebP clips are extracted losslessly to 24 PNG frames with the original 75 ms timing, including Android 26 support. The other 11 robots use static portraits with small whole-image movements. This package does not contain articulated walking, facial expressions or views for those robots. Existing Android models keep all their current articulated animations and equipment rendering. New portraits do not receive equipment overlays from the unrelated original rigs.

New identities reuse existing mechanic families through `RobotSeries.mechanics`. That value never replaces the saved ID. Existing balance, skills, save keys, original artwork and all KAGE package bytes are retained.

New models are available in the existing series archive, Robot Lab and explicit series selection. The additional Settings → Ангар · 48 форм page provides a read-only inspection of all forms, without changing the active robot or toggling developer mode.

## Repeat the import

Use Python with Pillow for conversion of the original animated WebP files. A normal Android build uses the checked-in assets and needs no Python.

```sh
python3 tools/import_hangar.py import-roster PIXUBI-Android-Roster-Art-v1.zip tools/hangar_metadata.json /tmp/PIXUBI-Web-Hangar.zip
python3 tools/import_hangar.py validate /tmp/PIXUBI-Web-Hangar.zip
python3 tools/import_hangar.py install /tmp/PIXUBI-Web-Hangar.zip /tmp/verified-hangar-assets
```

The importer validates the complete source inventory, exact IDs, all four numbered stages, dimensions, transparency, frame counts and hashes before writing a normalized bundle. Duplicate/protected IDs, cross-character paths, partial sets and altered checksums are rejected. Asset installation requires a new destination and never touches application data.

## Acceptance

`.github/workflows/hangar-test-apk.yml` uses the existing private production signing key. It verifies signature equality with signed version 166, seeds representative progress under that version, upgrades with `adb install -r`, disables network access on the emulator, then exercises all 48 portraits, all 24 flight frames, the actual inspection controls, and all 48 forms through the world renderer and save codec. The baseline contains 15 preference stores, a saved battle/expedition, inventory, resources, equipment, XP and collection data. The original KAGE clips are decoded too.

The workflow publishes a prerelease APK only after these checks pass. This document describes the acceptance gates; the run artifacts record whether they passed. Emulator checks do not imply a physical phone test. Firmware, ESP32/SD implementation files and the website are outside this change.
