<img src="assets/icon.svg" width="64" height="64" alt="">

# claude-wake-word

**Say a phrase, start talking to Claude.** A hands-free wake word for the Claude app on Android.

[![CI](https://github.com/OliverCastleton/claude-wake-word/actions/workflows/ci.yml/badge.svg)](https://github.com/OliverCastleton/claude-wake-word/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)
[![Release](https://img.shields.io/github/v/release/OliverCastleton/claude-wake-word)](https://github.com/OliverCastleton/claude-wake-word/releases)

<!-- Demo: add docs/demo.gif here. -->

**Status:** alpha. It works on my phone; expect rough edges. Unofficial: not affiliated with Anthropic.

## Why

I wanted to start a Claude voice conversation without touching my phone. The wake word is detected
on the phone itself, so no audio is sent anywhere to listen for it.

## What it does

- Listens for any English phrase of two or more words that you type (default "Hey Jarvis").
- Opens a new Claude voice chat, optionally switching to Haiku.
- Listens only during the hours you choose.
- Runs its model only when something is louder than the room, to save battery.
- Optional: mute, unmute and start Claude from a Garmin Forerunner 165 Music.

It does not: ship an APK yet (you build it), support other languages, or work while the phone is
locked without you unlocking it.

## Quick start

You need JDK 17+, the Android SDK and an arm64 phone (Android 8+) with the Claude app.

```sh
git clone https://github.com/OliverCastleton/claude-wake-word && cd claude-wake-word
echo "sdk.dir=$HOME/Android/Sdk" > local.properties   # your SDK path
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/wake-word-debug.apk
```

On Windows use `gradlew.bat` and write `local.properties` by hand. A debug APK is signed with your
machine's debug key, so update from the same machine. It is a debug build: anyone with USB
debugging access to your phone can read the app's data.

## Phone setup

1. Open **Wake Word** and allow everything under **Permissions**: microphone, notifications, ignore
   battery optimization, accessibility and **Display over other apps**. A sideloaded app may first
   need Settings → Apps → Wake Word → ⋮ → *Allow restricted settings*.
2. Press **Test: open assistant**.
3. Set the schedule and switch the app on.

On Samsung phones also set the app's battery use to **Unrestricted** and add it to **Never sleeping
apps**.

## Permissions, and what they are used for

| Permission | Use |
| --- | --- |
| Microphone | Wake word detection, on the phone |
| Accessibility | Limited to the Claude app: taps the voice button and the model picker after a wake word |
| Display over other apps | Opening Claude from the background |
| Notification access (optional) | Reads Claude's call notification only, for the watch |
| Internet | The watch connection on 127.0.0.1 |

## Configuration

Build settings go in `local.properties` (ignored by git). See `local.properties.example`.

| Key | Meaning |
| --- | --- |
| `sdk.dir` | Android SDK path |
| `watch.key` | Optional. Any random hex string, shared with the watch app. Leave empty to disable the watch. It is built into the APK, so don't share an APK that contains yours |

## Engines

| Engine | Phrase | Notes |
| --- | --- | --- |
| Your own phrase (default, sherpa-onnx) | Any English phrase | Included |
| openWakeWord | "Hey Jarvis" only | Optional: run `scripts/fetch-openwakeword.sh` before building. **Non-commercial licence** |

On synthetic voices the default engine never fired on lookalikes such as "Hey John". "Hey Cloud"
sounds like "Hey Claude" and triggers it. It has not been measured on a range of real voices.

## Garmin watch (optional)

`watch/` is a Connect IQ app that shows whether a Claude call is live or muted, and mutes, unmutes
or starts one. It talks to the phone on `127.0.0.1:8737` through Garmin Connect. Put the same
`watch.key` in `watch/source/Key.mc` (`module Key { const VALUE = "..."; }`), then:

```sh
cd watch && monkeyc -f monkey.jungle -d fr165m -y developer_key.der -o bin/ClaudeMute.prg
```

Copy the `.prg` to `GARMIN/Apps` on the watch.

## Update, uninstall, data

Update with `git pull`, build and `adb install -r`. Settings stay on the phone and are not backed
up. Uninstalling removes them.

## Known limits

- **Battery.** Apps cannot use the low-power hotword chip, so the processor stays awake while
  listening. The effect has not been measured. In a noisy room the silence gate saves little.
- **Claude updates** that redesign its screens can break the taps.
- **Lock screen.** Claude is opened after you unlock.
- **Mic sharing.** Listening stops during calls and while another app records.

## Roadmap

A demo video, a signed APK to download, and measured battery numbers.

## Related projects

- [yearline-calendar](https://github.com/OliverCastleton/yearline-calendar): your whole year on one screen.
- [macro-numpad](https://github.com/OliverCastleton/macro-numpad): a spare keypad as a macropad.

## How it was built

Built with Claude Code, then tested by me on my own phone.

## Contributing, security, licence

See [CONTRIBUTING.md](CONTRIBUTING.md) and [SECURITY.md](SECURITY.md). Licensed under
[Apache-2.0](LICENSE); third-party parts are listed in [NOTICE](NOTICE).
