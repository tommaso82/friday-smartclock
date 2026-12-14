# Friday Smart Clock

Friday is an independent Italian-language voice assistant for the **Lenovo Smart Clock 2** (CD-24502F, MT8167, Android 10, ARMv7, 1 GB RAM). It preserves the stock clock and uses Gemini Live to understand requests, local wake-word detection and supported device interfaces to execute them. It is an experimental sideloaded application, not an official Google or Lenovo product.

**0.7.4-alpha · tom.friday · versionCode 11**

- Local Hey Friday, Okay Nabu and Hey Jarvis wake words; persistent shared microphone and WebRTC VAD, symmetric 181-tap Kaiser FIR and improved scheduling tolerance.
- Gemini Live audio, exclusive transient audio focus before connection, immediate persistent-mode cue and parallel Cast suspension, echo guards and natural conversation with bounded, configurable follow-ups (Essential, Natural, Continuous and optional wait/cap overrides) and no transcript/PCM logging. The persistent PCM queue allows up to 400 frames / 4 s.
- Seven base tools (device status, volume, manual and automatic brightness, unified media status/control, play_radio) and sixteen experimental native alarm/timer tools, enabled explicitly in settings.
- Optional Gemini Live Google Search (disabled by default; experimental, requires model/account support); grounding metadata discarded locally. On the tested gemini-3.1-flash-live-preview setup, enabling it caused WebSocket close 1011.
- Direct HTTPS radio with 17 Italian presets, local MediaPlayer with a 10 s asynchronous preparation limit, voice suspension/resume; Radio Browser lookup for public HTTPS direct audio, with HLS restricted to trusted provider domains. No Home Assistant dashboard or Helios UI. No Cast media launch. No Google text-query fallback. No proprietary binaries in the repository.

Radio URLs are never accepted from the model. The directory uses HTTPS, bounded responses, public-address validation and preflight redirects. Native MediaPlayer does its own network requests, DNS and HLS segment fetches: this is not a complete per-request SSRF sandbox. Preset and HLS redirects are restricted to trusted provider domains; public directory direct audio must pass every observed HTTPS/DNS check and a final audio MIME check for untrusted origins. Native DNS re-resolution and redirects are not fully controllable.

## Local media (experimental)

One Android MediaPlayer serves Friday radio, DLNA/UPnP MediaRenderer and the LAN Web panel. A dark bedside screen shows a clock and audio information or aspect-ratio-fitted hardware video, with touch controls, volume and VOD seek. Voice sessions suspend playback and resume VOD at its previous position; live radio can be refreshed after a long pause.

Enable **Ricevitore DLNA e pannello Web LAN**, choose a new PIN, and press Avvia. The local address and port 8200 refresh shortly after Avvia and remain available in Aggiorna stato. The receiver is disabled by default; it requires the Friday service to be running. Optionally enable **Torna sempre all'Orologio Google a fine riproduzione** and save with Avvia; it returns to the stock clock only when the player is foreground at IDLE. Use **Apri player** for manual opening or grant the optional overlay authorization for automatic opening while stock clock is foreground.

**Trusted private network only.** DLNA SOAP is intentionally unauthenticated for controller compatibility; the Web API uses a PIN, but plain HTTP does not encrypt it or media addresses. Do not forward the port or expose it to guests or the Internet. Incoming connections are limited to RFC1918 IPv4 and exact IPv4 loopback; Host/Origin checks and no CORS, four bounded HTTP workers, 8 KiB headers / 32 KiB bodies. SSDP uses multicast with periodic alive announcements and a byebye on shutdown; if port 1900 cannot be joined, announce-only discovery may not work with every controller. DMR-1.50/PnP-X identification, extended UPnP actions and bounded GENA event subscriptions target Windows PlayTo interoperability; the 0.7.1 owner tests confirmed SOAP, GENA and discovery. 0.7.2 adds URLBase, DLNA capabilities/profiles, additional AVTransport/RenderingControl actions, XML response headers and WinHTTP 100-continue. Windows Cast to Device inclusion still needs physical confirmation. GENA callbacks are restricted to the subscribing RFC1918 IPv4 peer, with no redirects or DNS, maximum four subscriptions per service and 300–1800 s expiry. No transcoding or UPnP certification. Formats advertised are candidates, not a guarantee of decoder support.

LAN media accepts HTTPS public/private and HTTP only to literal RFC1918 addresses, with address checks at every observed redirect. Android network security permits base cleartext for LAN playback but denies it on Gemini and Radio Browser domains; existing radio URL checks and Gemini WSS remain unchanged. Native MediaPlayer may issue independent DNS, redirect and HLS segment requests, so preflight is not a full network sandbox. Only play media from sources you trust. No raw titles, URLs, PINs, IPs or transcripts are written by the new Friday diagnostics; system/vendor media logs are outside our control. Media titles are displayed locally and may be included in Gemini tool responses when media status is requested.

## YouTube and service recovery

Friday can launch an installed SmartTube (beta/stable/legacy) or NewPipe app, not extract or decode YouTube streams itself. Use voice requests to play or search YouTube, or paste a valid HTTPS YouTube link into the PIN-protected Web LAN panel. Play YT requests instant play; Cerca YT opens results. Orologio returns to the Google clock. The previous internal player and Cast are stopped after a compatible activity resolves. Android may restrict background activity launches; the existing optional overlay permission may be needed. An accepted launch is not verification of actual playback, and instant play / finish_on_ended depend on the target app/version (particularly NewPipe).

Normal starts arm sticky service recovery after process kills. Explicit Ferma disarms recovery. Enable **Avvia automaticamente all'accensione** and press Avvia to opt into starting Friday after BOOT_COMPLETED, only with an armed service and configured key. Both flags default off before first normal start. Android force-stop, permission restrictions and repeated LMKD pressure can still prevent recovery. No automatic wake trial.

External media controls: voice and the PIN-protected Web LAN panel route to Friday's internal player first, then an active Cast session, then Android's media-button session. Pause/resume/stop/close, next/previous, fast-forward and rewind can be sent to compatible external apps, including SmartTube, without notification access. Exact seek is unavailable for external apps; internal and Cast relative seek uses 15 seconds where supported. Close sends stop/pause and requests the Google clock for external playback. Android media-key delivery does not prove which app handled it, playback stopped, or decoder resources were released. The current handoff flag records whether YouTube was launched during this process, not whether it is still active.

The 0.7.4 LAN compatibility follow-up accepts dotted and underscored DLNA/UPnP header names while retaining strict framing and sensitive-header duplicate checks. The YouTube search field accepts validated YouTube HTTPS links as well as text. Three immutable SCPD documents and a single 6720-byte read-only chime buffer are retained to avoid repeated construction; idle GENA polling skips requests when no subscribers remain. Windows Cast to Device inclusion still requires hardware verification.

## Install

Download the ARM32 APK from a successful [GitHub Actions build](https://github.com/tommaso82/friday-smartclock/actions/workflows/build-friday.yml), extract the artifact, and install with ADB on your own already accessible clock. See [hardware access](docs/HARDWARE-ACCESS.md). Stop the previous Friday/Helios assistant before running this separate application; do not remove stock Google services.

Enter your own Gemini API key in Friday, choose a wake word and voice, then press **Avvia**. The new package has separate preferences; the old API key and settings are not automatically copied. Brightness changes require the existing Android WRITE_SETTINGS authorization. Native timed operations are opt-in and may be unreliable; never rely on this alpha as the only alarm.

Audio is sent to Gemini Live when a user session starts. Local wake detection does not require continuous cloud audio. The project keeps no conversation transcripts or PCM logs; use only aggregate diagnostics. Do not commit credentials, private device addresses, logs, or vendor files.

## Build and evidence

Java 17, Android SDK 35, build-tools 36.0.0, NDK 27.1.12297006, CMake 3.31.6, Gradle Wrapper included. CI runs host VAD smoke tests, JVM tests and an ARMv7 debug APK build, with package, JNI, model and checksum verification.

See [START-HERE.md](START-HERE.md) for the current state and limits, and [native capability inventory](docs/Friday-Censimento.md) for research evidence. The [Helios source checkpoint](https://github.com/tommaso82/helios-ai/tree/3f808ae8aaefe8b076a257c9584318855d2e7e45) is kept separate.

## License

Apache-2.0. Derived from [SychPL/helios](https://github.com/SychPL/helios). See [LICENSE](LICENSE), [NOTICE](NOTICE), model licenses and libfvad's BSD-3 license under assets.
