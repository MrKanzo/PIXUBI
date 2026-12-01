# PIXUBI Bridge — ST7789 (ESP32)
Default display: GMT130-V1.0 ST7789 IPS 240×240, seven-pin SPI, no CS. Board: ESP32 DevKit V1 / ESP32-WROOM-32 with Classic Bluetooth SPP.

| Display | ESP32 |
|---|---|
| GND | GND |
| VCC | 3V3 |
| SCK | GPIO18 |
| SDA (MOSI) | GPIO23 |
| RES | GPIO17 |
| DC | GPIO16 |
| BLK | 3V3 |

Disconnect power before wiring. Do not use 5 V. Vibration module stays on GPIO27 (DO), 3V3 and GND. Do not connect analog output. SPI mode 3 is the initial setting for this no-CS module; if the backlight is lit but the screen is blank, check wiring and try SPI_MODE0 via PIXUBI_TFT_SPI_MODE. Rotation 0 is the default.

Arduino IDE: ESP32 Dev Module, Arduino-ESP32 3.x, Adafruit GFX Library, Adafruit ST7735 and ST7789 Library (accept Adafruit BusIO dependency). Partition Scheme Huge APP (3MB No OTA/1MB SPIFFS); use 4MB flash if the board has 4MB. Open PIXUBI_Bridge.ino and Upload. Serial Monitor 115200. Do not erase flash if you want to retain the Wi-Fi password in NVS.

Legacy OLED: set PIXUBI_USE_OLED to 1 in the sketch or use -DPIXUBI_USE_OLED=1. Install Adafruit SSD1306. Wire VCC→3V3, GND→GND, SDA→GPIO21, SCL→GPIO22; address 0x3C. The original renderer is retained.

## Wi-Fi / Bluetooth
Wi-Fi AP PIXUBI-Connect, address 192.168.4.1. Pair PIXUBI-BT in Android settings for Bluetooth. Password is shown on display for 18 seconds after reset and printed over serial. Existing NVS password retained. Select transport in PIXUBI Android settings. Bluetooth requires Nearby devices permission and application password. ESP32-C3/S3/S2 do not support Classic Bluetooth SPP.

HTTP GET /api/info returns PIXUBI/1. POST /api/sync, POST /api/frame, GET /api/caps (FRAMES/1), GET /api/vibration. Bluetooth newline-delimited HELLO|password, PING, SYNC|series|tier|level|energy|hp|mood|action|face|view|x|speech, CAPS, FRAME, CLEARFRAME, VIBRATION. Existing app protocol unchanged.
TFT has a color local renderer, and existing phone bitmap frames remain 128×48 monochrome, scaled and tinted on TFT. New app versions negotiate DISPLAY / GET /api/display: COLOR/1 enables 80×72 transparent sprites with a per-frame 15-color RGB565 palette, scaled on TFT. Wi-Fi POST /api/color or Bluetooth CF|part|hex (16 chunks of 192 bytes); payload 3072 bytes, first 32 bytes big-endian palette, then packed high-nibble-first pixels, trailing zero padding. Index 0 is transparent. CLEARCOLOR or clear=1 removes color frame. Legacy FRAMES/1 remains unchanged. Game remains authoritative, with local offline animations.

## Vibration
GPIO27 edge interrupt, 12ms debounce. Active shaking face-only animation until 1.6s after last vibration edge; recovery 0.7s. Works without phone. Wi-Fi /api/vibration and authenticated Bluetooth VIBRATION return VIB/1|boot|event|phase. Test idle chatter, repeated shaking, recovery, Wi-Fi/Bluetooth, disconnect/reconnect, and normal bitmap mirroring. Adjust comparator potentiometer if needed. Physical validation required.
