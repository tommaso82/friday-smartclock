# Friday Smart Clock

Friday is an independent Italian-language voice assistant for the **Lenovo Smart Clock 2** (CD-24502F, MT8167, Android 10, ARMv7, 1 GB RAM). It preserves the stock clock and uses Gemini Live to understand requests, local wake-word detection and supported device interfaces to execute them. It is an experimental sideloaded application, not an official Google or Lenovo product.

**0.6.5-alpha · tom.friday · versionCode 6**

- Local Hey Friday, Okay Nabu and Hey Jarvis wake words; persistent shared microphone and WebRTC VAD, symmetric 181-tap Kaiser FIR and improved scheduling tolerance.
- Gemini Live audio, exclusive transient audio focus before connection, immediate persistent-mode cue and parallel Cast suspension, echo guards and natural conversation with bounded, configurable follow-ups (Essential, Natural, Continuous and optional wait/cap overrides) and no transcript/PCM logging. The persistent PCM queue allows up to 400 frames / 4 s.
- Seven base tools (device status, volume, manual and automatic brightness, unified media status/control, play_radio) and sixteen experimental native alarm/timer tools, enabled explicitly in settings.
- Optional Gemini Live Google Search (disabled by default; experimental, requires model/account support); grounding metadata discarded locally. On the tested gemini-3.1-flash-live-preview setup, enabling it caused WebSocket close 1011.
- Direct HTTPS radio with 17 Italian presets, local MediaPlayer with a 10 s asynchronous preparation limit, voice suspension/resume; Radio Browser lookup for public HTTPS direct audio, with HLS restricted to trusted provider domains. No Home Assistant dashboard or Helios UI. No Cast media launch. No Google text-query fallback. No proprietary binaries in the repository.

Radio URLs are never accepted from the model. The directory uses HTTPS, bounded responses, public-address validation and preflight redirects. Native MediaPlayer does its own network requests, DNS and HLS segment fetches: this is not a complete per-request SSRF sandbox. Preset and HLS redirects are restricted to trusted provider domains; public directory direct audio must pass every observed HTTPS/DNS check and a final audio MIME check for untrusted origins. Native DNS re-resolution and redirects are not fully controllable.

## Install

Download the ARM32 APK from a successful [GitHub Actions build](https://github.com/tommaso82/friday-smartclock/actions/workflows/build-friday.yml), extract the artifact, and install with ADB on your own already accessible clock. See [hardware access](docs/HARDWARE-ACCESS.md). Stop the previous Friday/Helios assistant before running this separate application; do not remove stock Google services.

Enter your own Gemini API key in Friday, choose a wake word and voice, then press **Avvia**. The new package has separate preferences; the old API key and settings are not automatically copied. Brightness changes require the existing Android WRITE_SETTINGS authorization. Native timed operations are opt-in and may be unreliable; never rely on this alpha as the only alarm.

Audio is sent to Gemini Live when a user session starts. Local wake detection does not require continuous cloud audio. The project keeps no conversation transcripts or PCM logs; use only aggregate diagnostics. Do not commit credentials, private device addresses, logs, or vendor files.

## Build and evidence

Java 17, Android SDK 35, build-tools 36.0.0, NDK 27.1.12297006, CMake 3.31.6, Gradle Wrapper included. CI runs host VAD smoke tests, JVM tests and an ARMv7 debug APK build, with package, JNI, model and checksum verification.

See [START-HERE.md](START-HERE.md) for the current state and limits, and [native capability inventory](docs/Friday-Censimento.md) for research evidence. The [Helios source checkpoint](https://github.com/tommaso82/helios-ai/tree/3f808ae8aaefe8b076a257c9584318855d2e7e45) is kept separate.

## License

Apache-2.0. Derived from [SychPL/helios](https://github.com/SychPL/helios). See [LICENSE](LICENSE), [NOTICE](NOTICE), model licenses and libfvad's BSD-3 license under assets.
