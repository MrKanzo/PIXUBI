# PIXUBI Bridge 2 (ESP32)
ESP32 DevKit V1 / WROOM-32 (original ESP32 with Classic Bluetooth SPP), SSD1306 128×64 I2C. VCC→3.3V, GND→GND, SDA→GPIO21, SCL→GPIO22. OLED address 0x3C.
Arduino IDE: install Espressif Arduino-ESP32 3.x, Adafruit GFX, Adafruit SSD1306. Board ESP32 Dev Module; Partition Scheme Huge APP (3MB No OTA/1MB SPIFFS), flash size 4MB if your board has 4MB. Bluetooth + Wi-Fi require more program flash. Open PIXUBI_Bridge.ino and upload. Serial Monitor 115200 reports both radios and unique device password; OLED displays the same password for 18 seconds after reset. Existing NVS password retained.
Wi-Fi: connect to PIXUBI-Connect, accept no-internet warning, select Wi-Fi in settings. HTTP protocol PIXUBI/1 remains compatible with Bridge 1.
Bluetooth: pair PIXUBI-BT in Android Bluetooth settings, confirm Android pairing dialog, then select Bluetooth in direct PIXUBI 0.99.20, grant Nearby devices permission, select paired device and confirm password shown on OLED. App uses secure RFCOMM SPP and device-specific application password, not a fixed Bluetooth PIN. Password kept in memory only, re-enter after closing app. No Bluetooth scan or location permission required. Bluetooth keeps normal internet access. Switch transports manually.
Bluetooth protocol: newline-delimited HELLO|password → PIXUBI/2; PING → OK; SYNC|series|tier|level|energy|hp|mood|action|face|view|x|speech → OK. Wi-Fi remains GET /api/info, POST /api/sync. Game authoritative, local offline animations; no standalone progress or full framebuffer. Classic SPP is not supported on ESP32-C3/S3/S2; use original ESP32 WROOM-32.


## Physical vibration / OLED reaction
- SW-series comparator module: VCC → 3V3, GND → GND, DO → GPIO27. AO is not required. Do not drive GPIO27 with 5 V.
- Adjust the comparator potentiometer until movement produces output transitions without idle chatter.
- GPIO27 edge interrupt is debounced at 12 ms. The face-only OLED animation lasts until 1.6 s after the last vibration edge, then recovery lasts 0.7 s. Local reaction also works without a phone.
- Wi-Fi GET /api/vibration and authenticated Bluetooth VIBRATION return VIB/1|boot|event|phase (0 idle, 1 shaking, 2 recovery). Older app/firmware sync remains compatible.
- Phone on the home screen pauses roaming, shakes the robot, changes facial expression and shows a comic reaction. Normal pose returns after recovery.
- Test on hardware: verify idle stability, repeated shaking, release/recovery, Wi-Fi, Bluetooth, disconnect/reconnect and normal bitmap mirroring. Firmware and physical module must be tested before declaring release validated.
