# SD HQ control test · Android 168 / Bridge 2.6.8

The tested Bridge 2.6.7 SD card remains compatible. Bridge 2.6.8 follows the authenticated SYNC series, tier, action, view and position instead of switching the display to the old compressed phone raster.

## Bluetooth negotiation

After HELLO, CAPS, DISPLAY, GEOMETRY and CACHECAP, the phone queries SDHQCAP. Only an exact SDHQ/1 response enables native control. Old firmware replies BAD and keeps its existing bitmap protocol.

After each successful SYNC, query SDHQ:
- SDHQ/1|WAIT: the exact form is indexed but has not been opened by the renderer yet.
- SDHQ/1|READY: its metadata is valid and the exact form is active.
- SDHQ/1|MISSING: missing, invalid, unsupported or offline form.

READY suppresses CF/FRAME and animation-cache uploads. Abort a pending cache with CACHEABORT2 and clear an outstanding live raster. Recheck after every state exchange; WAIT or MISSING restores the old graphics pipeline. Reconnect negotiates again. SDHQ status is read-only because Bluetooth is polled between SD frame bands.

The existing 49 packs provide 48 web forms plus original KAGE/MK1. KAGE has six authored clips; SOVA has flight; SAI/MK1 has three authored views. Other released forms are portraits. An unavailable action uses IDLE, then FLY, then the first clip. There is no implicit KAGE/MK4 or OMEGA substitution. Aliases cover the existing twin idle, shiver and camp timeline.

Native clips keep their clock across repeated commands. One-shot clips hold the last frame. Existing authored SAI views are used directly; left-facing KAGE motion reflects its right-facing source. Horizontal placement stays within the released ten-pixel margin. Disconnection holds the last selected form in offline mode; BOOT can resume automatic browsing.

## Verification

The signed test workflow runs unit tests, lint, release signing, certificate comparison, and a 167 → 168 install-r upgrade with sixteen preference stores (including Bluetooth address and transport). It also regresses the existing 48 offline web forms and KAGE package. No save schema, enum ordering, application ID or pairing preference key changes.

Native host tests compare all 118 released RGB565 frames, streamed in 7/15/30-row bands, and exercise state selection, heartbeat timing, one-shot holds, mirror/position, read-only status during decoding, missing/corrupt-pack fallback and reconnect/offline behavior under address and undefined-behavior sanitizers.

Host and emulator results do not substitute for physical Bluetooth acceptance. Final check on the user's board: connect, select KAGE/MK1 and SOVA, trigger walking/running/crouch, switch forms, disconnect and confirm the full-detail SD display continues.
