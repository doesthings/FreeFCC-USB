<div align="center">

# FreeFCC USB

### Open-source FCC unlock for DJI RC-N1 / RC-N2 / RC-N3 controllers

[![License: AGPL-3.0](https://img.shields.io/badge/License-AGPL--3.0-blue?style=flat-square)](LICENSE)
[![CI](https://github.com/doesthings/FreeFCC-USB/actions/workflows/ci.yml/badge.svg)](https://github.com/doesthings/FreeFCC-USB/actions/workflows/ci.yml)

A free and open-source Android app that switches DJI drones from CE to FCC mode when you use an **RC-N1, RC-N2, or RC-N3 controller** (the controllers without a screen that connect to your phone by USB cable). FCC mode allows higher radio power and more range. No server. No license. No tracking. Just DUML commands from a JSON profile file.

[![Ko-fi](https://img.shields.io/badge/Ko--fi-Support%20this%20project-FF5E5B?style=flat-square&logo=ko-fi&logoColor=white)](https://ko-fi.com/freefcc)

</div>

---

> ## Disclaimer
>
> This software is provided for educational and research purposes only. Modifying radio transmission parameters may violate laws and regulations in your country or region. In most places, increasing radio power beyond what is legally permitted for your area requires authorization from the relevant regulatory authority.
>
> You are solely responsible for ensuring that your use of this software complies with all applicable local, regional, and national laws. The author of this project accepts no liability for any damage, legal consequences, or regulatory action arising from the use of this tool.
>
> Use only if you have proper authorization to operate in FCC mode in your jurisdiction. If you are unsure whether this is legal where you live, do not use it.
>
> This project is not affiliated with, endorsed by, or sponsored by DJI. Using this tool may void your warranty and DJI Care Refresh coverage.

---

<div align="center">

## Support this project

If FreeFCC USB helped you out, please consider buying me a coffee. It supports development and the test hardware needed to try new drones and firmware.

[![Support on Ko-fi](https://img.shields.io/badge/Ko--fi-Buy%20me%20a%20coffee-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white)](https://ko-fi.com/freefcc)

[![Star on GitHub](https://img.shields.io/badge/Star%20on%20GitHub-%E2%AD%90-yellow?style=for-the-badge&logo=github)](https://github.com/doesthings/FreeFCC-USB)

</div>

---

## What this does

In a CE region the radio is capped at about 0.5 W on 2.4 GHz; FCC mode allows about 2 W. If you fly with a stock **RC-N1/N2/N3** and lose signal early, this app asks the aircraft to switch its radio region from CE to FCC over the USB cable between your phone and the controller.

> **For smart controllers** (RC2, RC Pro, RC Plus, the ones with a built-in screen) use [FreeFCC](https://github.com/doesthings/FreeFCC) instead. That app runs directly on the controller.

## Features

| Feature | Description |
|---------|-------------|
| **FCC Unlock** | Switches the radio from CE to FCC mode |
| **Verdict** | After applying, reports what the aircraft answered (replies, accepted/rejected) |
| **CE Restore** | Reset to the factory region (or just power cycle) |
| **Auto-FCC** | Applies automatically when the app opens, or when the controller is plugged in while this app is the USB handler |
| **Diagnostic report** | Log tab: **Copy report** / **Share** for pasting into issues |
| **Offline** | Everything runs locally. No internet, no server, no tracking |
| **Open Profile** | The command frames are a plain JSON file you can inspect and edit |

## Community-reported compatibility

These come from user reports on [GitHub issues](https://github.com/doesthings/FreeFCC-USB/issues). They are reports, not guarantees. Results depend on aircraft and controller firmware, and possibly on the phone and ROM. Please file a [works report](https://github.com/doesthings/FreeFCC-USB/issues/new?template=works_report.yml) or a [bug report](https://github.com/doesthings/FreeFCC-USB/issues/new?template=bug_report.yml) either way; both help.

| Aircraft + controller | Status | Notes |
|-----------------------|--------|-------|
| Lito X1 + RC-N3 | ✅ Works | RC FW 01.00.0200, aircraft FW 01.00.0400 ([#9](https://github.com/doesthings/FreeFCC-USB/issues/9), [#11](https://github.com/doesthings/FreeFCC-USB/issues/11), [PR #15](https://github.com/doesthings/FreeFCC-USB/pull/15)). ⚠️ One report says it stopped working after aircraft FW 01.00.0600 ([#20](https://github.com/doesthings/FreeFCC-USB/issues/20)). |
| Neo 2 + RC-N3 | ✅ Works / mixed | Works on aircraft FW 01.00.0700, RC FW 01.00.0300 ([#21](https://github.com/doesthings/FreeFCC-USB/issues/21), [#17](https://github.com/doesthings/FreeFCC-USB/issues/17)). Mixed results on other firmware ([#13](https://github.com/doesthings/FreeFCC-USB/issues/13), [#18](https://github.com/doesthings/FreeFCC-USB/issues/18)). |
| Mini 4 Pro | ✅ / ❌ | One report works on a Xiaomi 9 (Android 12); the same user reports failure on a Xiaomi 13 (HyperOS, Android 16) ([#3](https://github.com/doesthings/FreeFCC-USB/issues/3)). Phone or ROM may matter. |
| Mini 3 / Mini 3 Pro + RC-N1 | ❌ Not confirmed | ([#2](https://github.com/doesthings/FreeFCC-USB/issues/2), [#5](https://github.com/doesthings/FreeFCC-USB/issues/5), [#14](https://github.com/doesthings/FreeFCC-USB/issues/14)) |
| Mini 5 Pro + RC-N3 | ❌ Not confirmed | RC-N3 FW 01.00.0400 reports zero responses ([#1](https://github.com/doesthings/FreeFCC-USB/issues/1), [#6](https://github.com/doesthings/FreeFCC-USB/issues/6), [#10](https://github.com/doesthings/FreeFCC-USB/issues/10), [#16](https://github.com/doesthings/FreeFCC-USB/issues/16)). |
| Lito 1 + RC-N2 | ❌ / mixed | ([#11](https://github.com/doesthings/FreeFCC-USB/issues/11)) |
| Air 3 + RC-N2 | ❌ One report | No details given ([#19](https://github.com/doesthings/FreeFCC-USB/issues/19)). |
| Mavic Mini (original) + its own controller | ❓ Untested | ([#7](https://github.com/doesthings/FreeFCC-USB/issues/7)) |
| Everything else | ❓ No reports yet | Please file a report either way. |

## Known limitations

- **DJI Fly resets the region to CE** when it (re)connects to the controller. Apply FCC, then use **Release USB for DJI Fly**, and re-apply if the signal graph shows CE.
- **The AOA USB port is exclusive.** Only one app at a time can hold the accessory. Force-stop DJI Fly before connecting, and use **Release USB for DJI Fly** to hand it back.
- **Some aircraft drop back to CE when the home point is set** on GPS lock. Re-apply once you have GPS.
- **FCC is RAM-only.** It reverts on power cycle of the aircraft/controller; repeat the steps every flight.
- **Newer firmware may block it.** Firmware updates can change what the aircraft accepts.

## Step-by-step tutorial

### What you need

- An Android phone or tablet (Android 7.0+)
- A USB-C cable
- Your DJI drone with an RC-N1, RC-N2, or RC-N3 controller
- The FreeFCC USB APK from the [releases page](https://github.com/doesthings/FreeFCC-USB/releases)

### Step 1: Install the app

Download the APK from the releases page and install it (you may need to allow "Install unknown apps").

### Step 2: Power on the drone and controller

Turn on the drone, then the controller. Wait a few seconds for them to link.

### Step 3: Close DJI Fly

Android lets only one app hold the USB accessory. If DJI Fly is running, even in the background, this app cannot connect.

1. Settings, Apps, DJI Fly, **Force Stop**.

### Step 4: Connect to the TOP USB port

Plug the cable into your phone and the **TOP USB-C port** of the controller (the one in the phone cradle, where you normally plug in for DJI Fly). The bottom port is for charging and does not accept the commands.

### Step 5: Open FreeFCC USB and connect

1. Open the app and tap **Connect**. Grant the USB permission dialog if shown.
2. The status should change to "Connected". If the controller was plugged in while this app is the USB handler, Auto-FCC may already start.

If the USB cable is pulled, the app detects it and shows Disconnected.

### Step 6: Enable FCC mode

**2.5 beta:** If an update changed your results, turn off Auto-FCC before connecting and use **Apply New FW** instead of Classic. This is a manual test through the controller’s top USB port only. It takes about 15 seconds and does not repeat in the background. It is not confirmed on hardware. Compare Transmission before and after USB handoff, with the aircraft on the ground. Include both firmware versions and the Log report when sharing results.

1. For the usual path, tap **Enable FCC Mode · Classic** and wait for the progress bar.
2. The app reports a verdict based on the replies it received. Replies are matched to the exact frames sent (by sequence number), and "ok" or "rejected" comes from the return code in each reply.
3. Open the **Log** tab. Lines look like:

   ```
   profile@82: 21 replies (21 ok, 0 rejected) from 03,09,12
   ```

   How to read it:

   | Log shows | Meaning |
   |-----------|---------|
   | Radio frames accepted | The radio acknowledged a command. This does not prove a region or power change. Check the Transmission graph. |
   | Mixed radio replies | At least one radio command was accepted and another was rejected. The result is unconfirmed. |
   | Radio frames rejected | The aircraft refused the region commands. This is firmware dependent; file a report with the Log report. |
   | Replies, none from the radio frames | The aircraft answered, but not the commands that switch the region. Check the Transmission graph and file a report. |
   | 0 replies on every path | No matching reply arrived in time. Check the connection. |

### Step 7: Hand the USB back to DJI Fly

Tap **Release USB for DJI Fly**, then **Open DJI Fly**. Keep the cable in the TOP port. Background re-apply stops on release; if the radio flips back to CE, reconnect and apply again.

### Step 8: Verify in DJI Fly

Open the **Transmission** tab and look at the signal bar around -90 dBm:

- Lined up with the **1 km** mark: still **CE**.
- Past the 1 km mark (signal extends further): **FCC**.

<table>
<tr>
<td align="center"><b>FCC Mode</b></td>
<td align="center"><b>CE Mode</b></td>
</tr>
<tr>
<td><img src=".github/fcc.webp" alt="FCC mode"></td>
<td><img src=".github/ce.webp" alt="CE mode"></td>
</tr>
<tr>
<td align="center" style="color:#34D399">Signal extends past 1km</td>
<td align="center" style="color:#7A85A3">Signal barely reaches 1km</td>
</tr>
</table>

To revert, tap "Stop FCC Mode" or power cycle the controller and drone.

### Reporting results

Open the **Log** tab and tap **Copy report** (or **Share**). It produces a text report with the app version, phone, Android version, USB device and the full log. Paste it into a [GitHub issue](https://github.com/doesthings/FreeFCC-USB/issues/new/choose) as text.

### Troubleshooting

| Problem | Solution |
|---------|----------|
| "Controller not found" | Force-close DJI Fly. Use the **TOP** port. Try a different USB-C cable, or unplug and replug. |
| "FCC apply failed" | The writes failed. Make sure the drone is on, then reconnect and apply again. |
| **0 replies on every path** | The controller is not relaying to the aircraft. Check the aircraft is linked, try again, and file a report with firmware versions and the Log report. |
| **Radio frames rejected** | The aircraft refused the region commands. This is firmware dependent; file a report with the Log report. |
| **Replies, none from the radio frames** | The aircraft answered, but not the commands that switch the region. Check the Log for `radio region` lines and file a report with firmware versions. |
| Replies all ok but still CE | Something reset the region, usually DJI Fly on reconnect. Apply again, release USB, and check the Transmission graph. |
| **Disconnected unexpectedly** | The app saw the USB device go away. Reseat the cable at both ends, check you are using the TOP port, and reconnect. |
| DJI Fly won't connect after applying | Tap **Release USB for DJI Fly**. |
| Back in CE after going outside | Some aircraft reset on home point lock. Reconnect and apply again once GPS is locked. |
| USB permission dialog doesn't appear | Unplug and replug. Or check Settings, Apps, FreeFCC USB, Permissions. |
| DJI Fly keeps auto-launching | Settings, Apps, DJI Fly, Open by default, Clear defaults. |

---

## How It Works

The app sends DUML commands to the controller over USB using **Android Open Accessory (AOA) mode**. DUML is DJI's command protocol, publicly documented in the [dji-firmware-tools](https://github.com/o-gs/dji-firmware-tools) project.

### USB transport

The RC-N1/N2/N3 has two USB-C ports:

| Port | USB mode | Used for |
|------|----------|----------|
| **TOP** (phone cradle) | AOA accessory (controller is host, phone is accessory) | DJI Fly, and this app |
| **BOTTOM** (charging) | Phone is host, controller is device | Charging |

The commands need to go through the **top port** in AOA mode. The app calls `UsbManager.openAccessory()`, gets a `ParcelFileDescriptor`, and reads/writes raw bytes with `FileInputStream`/`FileOutputStream`. The controller forwards the commands to the aircraft over the radio link. Direct USB to the drone (VCOM) is also supported for aircraft that expose it.

The full **21-frame sequence** is needed (enter service mode, set region, write both band power limits, commit, exit service mode); a partial sequence does not take effect.

### RCLink envelope

Frames are not sent raw. Each DUML frame is wrapped in an 8-byte RCLink envelope:

```
[0x55][0xCC][0x49][0x57][4-byte LE length][DUML frame bytes...]
```

`0x55 0xCC` marks an RCLink frame, `0x49 0x57` ("IW") are route bytes (updated from received frames), then the payload length and the inner DUML frame. Incoming data is split and CRC-checked by the RX stream parser.

### Bootstrap handshake

Right after opening the accessory the app sends 2 bootstrap frames:
1. **CONN_BOOTSTRAP_3100**: destination 0x1F, payload `{0x00, 0x00, 0x01}`
2. **CONN_BOOTSTRAP_0000**: destination 0x00 (broadcast), payload `{0x00, 0x00, 0x01}`

Without this the controller ignores later commands.

### Keepalive frames

Every 2.5 s the app sends 2 keepalives to hold the RCLink session open:
- Destination 0x06, cmd_set=6, cmd_id=0x77, payload `{0x01, 0x01, 0x00, 0xFF, 0xFF, 0x20, 0x00, 0x00}`
- Destination 0x0E, same payload

### FCC profile

21 frames sent in 2 rounds, each in the RCLink envelope:

1. Enter service mode (AUTOTEST to SVO)
2. Set radio region to FCC
3. Write flight-controller region parameters
4. Set country codes
5. Set 2.4 GHz and 5.8 GHz channel groups
6. Set OFDM power limits for both bands
7. Write WIFI channel map and flags
8. Toggle flight-controller parameters
9. Set RADIO parameters
10. Commit the region change
11. Exit service mode

**Classic** keeps the 30 ms frame spacing, both USB sender passes and the final WLM command. Auto-FCC uses Classic only.

**New FW (beta)** uses the same 21 frames and two USB sender passes with 150 ms frame spacing, a 400 ms round delay and an 80 ms response window. It omits Classic’s extra commands and background repeat. A reply without a status byte is recorded separately, not as acceptance. Reconnecting manually starts a fresh session.

### Profile format

The profile is a JSON file at `app/src/main/assets/profiles/fcc.json`:

```json
{ "s": 16, "i": 88, "d": 18, "p": "030100", "note": "Enter service mode" }
```

| Field | Meaning |
|-------|---------|
| `s` | Command set (16 = service mode, 6 = radio, 3 = flight controller) |
| `i` | Command ID within the set |
| `d` | Destination device |
| `p` | Payload as hex string (sent as raw bytes) |
| `note` | Plain English description |

## Project structure

```
app/src/main/
  assets/profiles/
    fcc.json          21 frames, FCC unlock (universal)
    ce_restore.json   1 frame, reset to factory region
  java/com/freefcc/n1/
    DumplBuilder.kt     Frame builder (CRC-8/16 tables)
    DumlStreamParser.kt RX stream parser: splits RCLink envelopes / DUML frames, validates CRCs
    DumplTransport.kt   AOA + VCOM transports, RCLink envelope, TX thread, keepalives
    ReplyWatch.kt       Matches replies to sent frames (seq + command), ok vs rejected
    ProfileLoader.kt    JSON profile loader
    FccViewModel.kt     State management + bootstrap handshake + FCC logic
    Launchers.kt        Open DJI Fly, copy/share the diagnostic report
    MainActivity.kt     Compose UI
  res/
    drawable/         Launcher icon (vector)
    mipmap-anydpi-v26/ Adaptive icon
    values/           Theme + strings
    xml/              Network security config + accessory filter
```

## Building

Requirements: JDK 17+, Android SDK 35.

```bash
./gradlew assembleDebug          # Linux / macOS
gradlew.bat assembleDebug        # Windows
./gradlew testDebugUnitTest      # unit tests
```

See [CONTRIBUTING.md](CONTRIBUTING.md) for project conventions.

## License

AGPL-3.0. See [LICENSE](LICENSE).

The DUML protocol implementation is based on the publicly documented [dji-firmware-tools](https://github.com/o-gs/dji-firmware-tools) project (GPL-3.0).

## Contact

- **GitHub Issues:** [github.com/doesthings/FreeFCC-USB/issues](https://github.com/doesthings/FreeFCC-USB/issues)
- **Ko-fi:** [ko-fi.com/freefcc](https://ko-fi.com/freefcc)
