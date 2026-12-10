# Husky701 Dash (Samsung Note 10)

An Android version of the Husky701 dash, for running a Samsung Note 10 as a single-purpose bike dash. It does the same job as the ESP32 dash (`esp32-dash/`) and gets the same telemetry from the under-seat CAN node, over Bluetooth LE instead of RS-485.

Both dashes can run at once: the CAN node sends RS-485 and Bluetooth side by side.

## Pages

All of the ESP32 dash's features are ported. **Swipe down** for map view (map app + tacho strip), **swipe up** on the strip to come back. **Swipe left or right** to move through **Main → Fuel → Trip → Tyres → Map → Diagnostics** (it wraps round). **Map** is MotoNav: going to it opens MotoNav full screen on its own (no tacho strip, no swapping to Google Maps; that's the swipe-down map view), and Back in MotoNav comes back to the page you were on. The dash keeps reading the bike, and counting fuel and trip, behind it. The dots at the bottom show where you are. There is no Clock page: the time is in the header of every page.

Everything else is a touch button on the page. There are no tap sequences on the screen.

| Page | What it shows | Buttons |
|---|---|---|
| Main | Phone battery bar and % (top left), vertical tacho with peak hold and shift-up/down lights, throttle map (MAP 1 / MAP 2, under the throttle bar), status chips, gear, coolant, **fuel level and range**, battery, throttle, speed | – (swipe down for map view) |
| Fuel | Range (amber under 60 km, steady red under 10 % of a full tank's range, flashing red under 5 %), tank gauge, average and current L/100 (L/h when stopped), used and km since fill-up, learned factor | **FILL UP** (at any speed): FULL TANK / AMOUNT (AMOUNT can go below zero for fuel taken out, down to what's in the tank), litres with −1 −0.1 +0.1 +1, or **tap the number to type it exactly** (to 0.01 L, for calibration), CANCEL / SAVE |
| Trip | Today and Since refuel: distance, fuel, L/100, riding time, average and maximum speed | – |
| Tyres | Front and rear pressure, temperature, reading age, sensor battery (FOBO Bike 2, TPMSII, ITPMS, SYTPMS caps) | **PAIR SENSORS**: tap a sensor in the list, then SET FRONT / SET REAR, SKIP or CANCEL |
| Map | [MotoNav](https://github.com/DeepFocusAU/motonav), full screen on its own, with all its features (topo maps, offline routing, turn-by-turn, tracks). The dash has no map, waypoints or compass of its own any more | – |
| Diagnostics | Link, Bluetooth, GPS sources, battery cranking history, tyre sensors heard | **LIVE \| SIM** data source (the lit half is in use, tap the other to switch; every page header shows an orange SIM tag in SIM). The CAN node follows over Bluetooth: in SIM it sends its made-up test data to the ESP32 dash too, and the "node sending" line shows what it's sending (amber if it doesn't match), **THROTTLE ON / OFF** (shows or hides the throttle bar on the main page, kept across restarts), **NODE UPDATE** (tap: starts the CAN node's Wi-Fi update mode, engine off; hold: the Wi-Fi name and password it joins, home Wi-Fi or the phone hotspot; the "update" line shows the status, see [can-node](../can-node/README.md#over-the-air-updates)), **BRIGHT** level (1/3, 2/3, 3/3, L/P: see [L/Power](#lpower-low-power-mode)), **EXIT APP** (tap twice: closes the dash; in appliance mode it unpins it like maintenance), **SETTINGS** (tap twice: maintenance) |

**No link / no CAN data:**
- **NO LINK** shows on Main when no frames come from the node.
- **NO CAN DATA** shows when the node is connected but sees nothing on the bike's CAN bus.
- With no CAN data, everything that comes from CAN is greyed out and shows dashes: tacho, rpm, gear and shift lights, coolant, throttle, the CLUTCH and KILL chips (there is no STAND chip: the side stand switch is bypassed), and wheel speed. Speed stays live when it comes from GPS.
- The strip shows the same banners.

**Warnings:** tap a warning banner to dismiss it for 5 minutes. The warnings are the same as the ESP32 dash: tyre low, battery bad or weak after a start, and key on with the engine off.

**Key on, engine off:** after 3 minutes with CAN data, 0 rpm and the bike stopped, the warning shows. It plays **two short beeps** at once, then again every 30 s while it stays up (`KEYON_BEEP_REPEAT_MS`). The beeps use the alarm stream, so they play with the phone on silent. With no CAN data there's no warning, because 0 rpm then only means "no data".

The node's piezo taps (if fitted) still work: 1 tap = next page, 2 = page action, 3 = brightness, 4 = Main's map view.

## Split screen (map app + tacho strip)

**Swipe down** on any page (or go to the Map page) to open **[MotoNav](https://github.com/DeepFocusAU/motonav)** (default) or **Google Maps** full screen, with a minimalist tacho strip over the bottom 20% of the screen (`SPLIT_STRIP_FRACTION` in `DashConfig.kt`). The strip has the same content as the ESP32 dash's main screen, in this app's styling:
- horizontal tacho (blue to 6500, amber, red from 7500) with the rpm above it
- gear, with shift-up and shift-down arrows (shift lights flash 5 times a second, `SHIFT_FLASH_MS`)
- coolant and battery volts taking turns (15 s each) above the clock; both show if either is bad
- road speed

**In map view the strip is the only page.** On the strip, **swipe left or right** to switch between MotoNav and Google Maps, and **swipe up** to go back to the full dash.

**Touch on the strip:**
- the speed panel: switch between MotoNav and Google Maps (remembered), the same as a sideways swipe

Brightness is on the Diagnostics page. The node's piezo taps also work on the strip: 1 = swap coolant and battery, 2 = other map app, 3 = brightness, 4 = back to the dash.

Warnings show on the strip too. The rest of the screen is the map app, and it takes touches as normal.

**How it works:**
- Android's own split screen can't do this. On the Note 10 its divider only snaps to 50/50 or about 60/40, and an app can't close it.
- Instead, the map app runs full screen and the strip is an overlay window over the bottom of the screen. Swiping up grows the overlay to the whole display and shows the full dash over the map, and swiping down shrinks it back to the strip.
- MotoNav is told the strip's height (a launch extra, and a broadcast when it changes), so it hides the status and navigation bars, uses the whole screen above the strip and keeps its buttons clear of it. Google Maps doesn't know about the strip, so its bottom bar sits under it.
- Samsung pop-up windows aren't used: they always start below the status bar, which left a dark band at the top, and they stay above full-screen apps, which broke swapping back to MotoNav. `Dash.MapApp.popup` keeps that path for an app that needs it.
- The strip stays pinned to the bottom edge, even when the navigation bar is swiped in.
- Typing in the map app works: tap the map or its search box and the strip hands it the keyboard (the navigation bar shows while it has it, and the keyboard covers the strip). Touch the strip to take it back and hide the bars again.
- The map app keeps running behind the dash, so a MotoNav track keeps recording. To close it, use Android's recent-apps button.
- A foreground service keeps Bluetooth and GPS running while the map is in front.
- The first time, Android asks for the **Appear on top** permission. `provision.ps1` grants it in appliance mode, where the map apps are also allowed in lock task.

**GPS and time come from the phone.**
- Position, speed and course come from the Note 10's own GNSS, which is much better than the node's NEO-6M. The node's GPS is only used if the phone has no fix.
## L/Power (low power mode)

The last step of the brightness cycle (1/3 -> 2/3 -> 3/3 -> **L/P** -> 1/3). It comes on by itself when the phone battery drops below 25 % and goes off again at 30 %; stepping out of it by hand keeps it off until the battery recovers. It does not change the brightness. The main page header shows an outlined **L/P** tag while it's on.

- Black background and a monochrome (grey) dash, on the dash and the tacho strip. On the Note 10's OLED screen black pixels draw no power. Warning banners stay in colour.
- Labels, scales and outlines are dimmer grey; the readings (speed, gear, clock, values) stay white.
- The dash redraws 20 times a second instead of every screen frame, and asks for 60 Hz (the S23 FE's screen runs at up to 120 Hz).
- Tyre sensor scans run in short bursts.
- MotoNav follows it (sent with every launch and on every change): its map goes dark (inverted, black paper) and draws at most 15 frames a second. Without the dash, MotoNav uses the same 25 % battery rule itself.

- The clock, the trip's day change and night dimming (19:00 to 06:30) use the phone's clock and time zone.
- In SIM mode the simulated route is used instead, so the map can be tried on the bench.

**Saved state:** fuel, trips, paired tyre sensors and battery history survive restarts. Nothing is saved while the source is SIM.

## Appliance mode

The phone is set up as an Android **dedicated device**. This app is made device owner, so no custom ROM or root is needed. Once it's set up:

- The phone boots straight into the dash. It is the home screen, and there's no launcher to fall back to.
- The dash is pinned. There is no status bar, notification shade, home, back or recents button, and no lock screen.
- Bluetooth permissions are granted automatically, so there are no pop-ups.
- The screen stays on while powered. Two minutes after bike power goes off, the screen turns off. It comes back on when power returns.
- System updates can only install between 02:00 and 04:00.
- Samsung extras (Bixby, Game Launcher, Facebook and so on) are disabled.

**Setting it up:** factory reset the phone and skip all accounts. Turn on USB debugging, then run:

```powershell
.\gradlew.bat assembleDebug
powershell -ExecutionPolicy Bypass -File tools\provision.ps1
```

**Maintenance:** on the Diagnostics page, tap **SETTINGS**, then tap it again within 5 s. The dash unpins and opens Settings, and it locks again at the next restart.

**Undo everything:** `tools\provision.ps1 -Release`.

## Building

You need JDK 17 and the Android SDK, both in `C:\Users\asus\Android`. `local.properties` points at the SDK.

```powershell
$env:JAVA_HOME = "$env:USERPROFILE\Android\jdk-17"
.\gradlew.bat testDebugUnitTest assembleDebug
```

The APK is written to `%USERPROFILE%\Android\build\Husky701.Android\app\outputs\apk\debug\app-debug.apk`. Build output is kept outside OneDrive, because syncing locks files in `build\` and breaks the build. The unit tests check the wire format against `telemetry_packet.h`, along with the CRC, resync, drop counting, the simulator, tap timing, swipes, the key-on beeps and the no-CAN-data rules.

## Ride log

Every real ride (LIVE data, engine turning) is recorded to a CSV on the phone, 10 samples a second:
rpm, gear, throttle, coolant, fan, battery, wheel and GPS speed, position, the fuel model's
estimate, and the lugging/shift alerts. A ride ends 2 minutes after the engine stops or CAN data
stops. Fill-ups saved on the fuel page are written into the log too. SIM data is never recorded.
Diagnostics shows `ridelog REC ...` while recording. The newest 500 MB are kept.

```powershell
adb pull /sdcard/Android/data/com.husky701.dash/files/rides rides
python tools\fuel_fit.py rides
```

`fuel_fit.py` fits the fuel model to what was really pumped, full tank to full tank: with one tank
it corrects `FUEL_K_DEFAULT`, with two or more it fits `FUEL_IDLE_LOAD` as well, and prints the
values to put in `DashConfig.kt` (and the ESP32 dash's `config.h`).

## Link to the CAN node

| | |
|---|---|
| Device name | `Husky701` |
| Service | `7a1e0001-4b8f-4c1e-9a70-701d45a00001` |
| Frame (notify) | `…0002…`: one whole wire frame (42 bytes), exactly as sent on RS-485, at 25 per second |
| Taps (notify) | `…0003…`: `[gesture seq][tap count]` |

`Telemetry.kt` mirrors `telemetry_packet.h`. If the header changes, update `Telemetry.kt` and `TelemetryTest` to match. The UUIDs are in `DashConfig.kt` and in the CAN node's `include/config.h`.

## Mounting the phone

- **Vibration:** a big single-cylinder engine can wreck the camera's stabiliser. Use a vibration-damped mount.
- **Heat:** a phone charging in direct sun will throttle and dim itself. Use a sun shade, and turn on Settings › Battery › Protect battery (stops charging at 85 %).
- **Power:** feed it from switched 12 V through a quality USB-C PD supply. The screen follows that power.
