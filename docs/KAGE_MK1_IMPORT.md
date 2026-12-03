# KAGE/MK1 · Android test import

Source: `PIXUBI-KAGE-MK1-0.2.0.zip`, supplied by Агент Аліса.
Archive SHA-256: `633b8a8d83e94825481ab7a524e28dc1e62494535a0faf350167442e84d4c71b`.

The original manifest, Ukrainian locale, preview and 48 transparent PNGs are bundled unchanged under `app/src/main/assets/character_packs/pixubi.kage/0.2.0`.
Only `KAGE/MK1` (Каґе, Учень) is imported. Settings → DEV · 240×240 opens its six movements; the Genesis tab keeps the existing Android preview.

| Action | View | Frames | FPS | Loop |
| --- | --- | --- | --- | --- |
| IDLE | FRONT | 8 | 8 | Yes |
| WALK | RIGHT | 8 | 8 | Yes |
| RUN | RIGHT | 8 | 12 | Yes |
| NINJA_DASH | RIGHT | 8 | 14 | No |
| JUMP | RIGHT | 8 | 10 | No |
| CROUCH | RIGHT | 8 | 9 | No |

The DEV player checks file hashes, decodes only the selected movement, renders to an actual transparent 240×240 bitmap, and uses one uniform scale and the manifest's anchor for every frame. Original one-shot/loop behaviour is preserved; preview repeat, pause and restart controls are available. Backgrounding pauses the player.

This is an isolated, read-only art preview. It does not write game progress or change the live robot, equipment, ESP protocol, firmware, SD assets or website. Stable package ID and release signing configuration are retained; the final candidate's versionCode increases from 164 to 166.

`CharacterSpritePackageTest` checks inventory, PNG transparency/dimensions/motion, timing, anchor geometry and invalid manifests. `KageImportDeviceTest` seeds realistic progress on the previous signed APK, compares 15 preference stores and loaded models after `adb install -r`, rasterizes all 48 frames, navigates the actual DEV menu through all six actions, and verifies that every animation advances while the complete preview remains visible. The dedicated CI workflow publishes a prerelease only after these checks pass, keeping the stable update channel on 0.99.40.
