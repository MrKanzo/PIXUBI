# KARTO MK2 Android rig pilot

Base: `android/kliuch-mk1-rig`, `c4bba1e067f315bc43e7b347317c94b22419c1b0`.
Source: `PIXUBI-48-rigs-v0.1.zip`, Library ID `libfile_dc97561bd23c8191a9d876ce0a79bcbd`.
Source SHA-256: `050f62d953b5cccdf82b4882b5b5ea8d0f6309b4d344e9c2cc3f527bfd547e6c`.

Only KARTO/MK2 is added, with its original 58 PNG layers (20/19/19), three
neutral references, unchanged IDs, dimensions, source-pixel pivots and z-order.
The selected manifest preserves the complete original form object.

Debug Settings → Карто MK2 · рух рига opens a read-only inspector. It renders
the three independent FRONT/LEFT/RIGHT views in a 240×240 source viewport.
Neutral, positive/negative pose, phase slider and play/pause operate in memory.
The three-second cycle multiplies supplied checkPose angles by sin(2π phase).
The manifest's small angles are intentional: this is a first joint-motion
probe, not a complete walking/attack animation. Each layer receives all ancestor
transforms before its local rotation, while draw order follows z. Tablet inherits
the entire left-hand transform. Source pixels remain unmodified.

Catalog, storage codecs, IDs, app version, signing, public APK, website and
ESP32/SD remain unchanged. New runtime classes/assets only exist in debug.
The settings entry is gated by BuildConfig.DEBUG, following the KLIUCH inspector.

Validation checks hashes, hierarchy and attachment across 121 phases, neutral
reference images on light/dark backgrounds, 183 Android source frames against
an independent ancestor-rotation Canvas oracle, transparent borders, exact
240×240 exports and actual view/pose/play/pause UI controls.

The workflow builds predecessor c4bba1e and candidate with the same ephemeral
debug signing key and package, seeds a representative world/pet/collection and
15 preference stores, then uses adb install -r before checking unchanged data.
This proves a debug-to-debug reinstall. It does not claim a production-signed
167/168/169 upgrade or a physical phone test. No APK is uploaded or published.

## Local verification — 2026-12-05 (Kyiv)

Passed `testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
compileReleaseKotlin` using JDK 17, Gradle 9.6.0, SDK 36. All 226 unit tests
passed (zero failures, errors or skips). Lint has zero errors, with only the
repository's existing warnings/hints. All 61 imported PNG files and the full
selected form object match the source archive exactly. `git diff --check` passed.

## Android emulator verification

Passed on Android 35 x86_64 offline, including seeded predecessor-to-candidate
`adb install -r`. The fixture's 15 preference stores, full WorldPet, archived
pet, collection identity and private baseline file survived; the inspector then
left every existing preference store unchanged. Both APKs used identical debug
package/version/certificate. This is a debug-to-debug check, not a signed
production upgrade or physical-device validation.

All 58 layers decoded, three supplied neutral references matched on light and
dark backgrounds, and 183 source frames matched an independent Canvas ancestor
rotation oracle with transparent borders. Exact 240×240 exports were saved.
Actual FRONT → LEFT → RIGHT → FRONT buttons, both check poses, neutral reset,
play and pause passed. Three distinct neutral screen captures and returning
FRONT matched. Android source frames and actual screen crops were visually
reviewed: tablet remains attached; detail is preserved in this small-motion
probe. No complete walking/attack cycle or large-angle joints are claimed.

Run:
https://github.com/MrKanzo/PIXUBI/actions/runs/47532717964
for code commit `ff8633a061dee365235d73e9a3a4e1451c5277ef`.


Artifact `Karto-MK2-rig-validation`, ID `15937653385`, 3,488,431 bytes.
ZIP SHA-256: `16e0c8d709d204ea8d28edbc8ed5ab2fb6e6ba4b2c082cccec426ca3feea8943`.
The downloaded archive digest was verified before reviewing its captures.
Both instrumentation invocations returned `OK (1 test)`; the complete job
finished successfully. No APK was uploaded/published, and no website, ESP32,
SD or protected character renderer was modified.
