# KLIUCH MK1 rig pilot — first Android increment

Base: `android/hangar-import`, `30204a54c0a290d1cb0017630634864e775d706d`.
Source: `PIXUBI-KLIUCH-MK1-MK4-rig-pilot-v0.1.zip`, Library ID `libfile_7fbe59ed150481918c5e8514b5ff3d8d`.
Source SHA-256: `0edc2e2bc9d7739966af658e24015d13a7812700e78f81782f70d1e4cb79ef0d`.

Only MK1 is included: three views, 18 layers per view, plus three reference PNGs.
The selected manifest is reduced to MK1; image bytes, part IDs, coordinates, pivots,
parents and z-order are unchanged. A debug-only Activity validates the manifest,
checks each PNG hash and dimensions off the UI thread, and renders the neutral
layer stack at a uniform scale in a 240 dp square. View selection is in memory.

Open a debug build: Settings → Ключик MK1 · риг. The Activity, parser and assets
exist only in the debug source set. No change to the production catalog, static
portrait renderer, save formats, application IDs, version, signing or firmware.

The branch workflow runs unit tests, lint, debug instrumentation compilation,
release Kotlin compilation and an offline Android 35 emulator test. The device
test compares all three neutral composites against supplied reference images
on light and dark backgrounds (tolerance 4/255 for PNG premultiplication), checks
FRONT → LEFT → RIGHT → FRONT through the actual buttons, and compares all
existing preference contents before and after. Run artifacts hold actual results;
these checks are not considered passed merely because the workflow exists.
The workflow does not build or publish a signed release, or upload an APK.

Movement/checkPose, MK2–MK4 and SOVA are later increments. MK1 tool attachments
are parsed and validated but are not animated by this step.

## Local verification — 2026-12-05 (Kyiv)

Passed with JDK 17.0.21.1, Gradle 9.6.0 and Android SDK 36:
`testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest compileReleaseKotlin`.
222 unit tests passed with zero failures/errors/skips, including the three new
rig tests. All 57 imported PNGs match the original archive byte for byte.
Both the debug app and its instrumentation APK compiled; release Kotlin also
compiled without the debug classes. `git diff --check` passed.

## Android emulator verification

Passed on Android 35 x86_64, offline:
https://github.com/MrKanzo/PIXUBI/actions/runs/47445112568

Tested source commit: `3406cd40c8393d72acc864d04d36bb2ec1138bca`.
Source tree: `35f2e3f046d7ba1d340b26b6977d2f4af38c6642`.
The job passed unit tests, lint, debug/instrumentation builds, release Kotlin
compilation, and the device test (`OK (1 test)`).

- All 54 layers decoded with matching hashes and dimensions.
- All three neutral composites matched the supplied references on both light
  and dark backgrounds (maximum allowed difference 4/255 per channel).
- Actual view buttons passed FRONT → LEFT → RIGHT → FRONT. Captures wait for
  consecutive identical frames matching an independently supplied reference
  image (mean RGB error at most 2/255), because accessibility semantics can
  update before RenderThread presents the frame.
- First and returned FRONT screenshots are byte-identical at 630×630 pixels
  on this emulator; all three views were visually inspected.
- Existing shared preference contents were unchanged by the inspector.

Artifact `Kliuch-MK1-rig-validation` / `15900665035` contains the device report
and captures. The artifact ZIP SHA-256 is
`26a9b5f6d33dc070e486056aec94c0c569c2d7d04b6ecde9511903486a53fa70`.
This verifies the read-only MK1 inspector on a fresh debug emulator; it does
not establish an installed-player upgrade or physical phone test. Movement,
checkPose, MK2–MK4 and SOVA remain separate increments. No signed/public APK
was published.
