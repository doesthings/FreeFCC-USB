# Contributing

Thanks for helping. Hardware reports are as valuable as code.

## Build and test

Requirements: JDK 17+, Android SDK 35.

```bash
./gradlew assembleDebug        # Windows: gradlew.bat assembleDebug
./gradlew testDebugUnitTest
```

The debug APK lands in `app/build/outputs/apk/debug/`. CI runs both tasks on every push and pull request.

## Project layout

```
app/src/main/
  assets/profiles/      fcc.json (21 frames), ce_restore.json
  java/com/freefcc/n1/
    DumplBuilder.kt       DUML frame builder (CRC-8/16)
    DumlStreamParser.kt   RX stream parser: RCLink envelopes / DUML frames, CRC checks
    DumplTransport.kt     AOA + VCOM transports, RCLink envelope, TX queue, keepalives
    ReplyWatch.kt         Matches replies to sent frames, ok vs rejected
    ProfileLoader.kt      JSON profile loader, global sequence counter
    FccViewModel.kt       Connect, bootstrap, apply, verdict logic
    Launchers.kt          Open DJI Fly, copy/share report
    MainActivity.kt       Compose UI
app/src/test/           Wire-format and timing tests
```

## Timing is load-bearing

Profile frame 1 opens the AUTOTEST service mode and frame 21 closes it. Every frame in between must land inside that window, so one round has to stay around 0.65 s (30 ms between frames, 100 ms between rounds). Longer delays, or a per-frame unlock with its own settle time, make the radio silently stay on CE even though every write looks successful.

`DumplBuilderTest` enforces these bounds. If you change them, explain why in the pull request and include hardware evidence.

## Filing a useful report

Use the issue forms: "Doesn't work / bug" or "It works on my setup!". Include aircraft and controller firmware, DJI Fly version, phone, Android version and ROM. In the app, open **Log** and tap **Copy report**, then paste the text into the issue. Text, not screenshots.

## Pull requests

- Keep changes focused; one concern per PR.
- Run `./gradlew testDebugUnitTest` before pushing.
- State which hardware you tested on, or that the change is hardware-independent.
- Do not commit APKs, keystores or signing properties.

## Commit style

Short imperative subject line (about 70 characters), blank line, then a body explaining why when it is not obvious. Example: `Match replies to sent frames by sequence number`.

## License

Contributions are accepted under AGPL-3.0, the project license.
