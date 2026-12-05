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

Local and emulator results are recorded after the checks complete.
