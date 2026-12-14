# Friday standalone — 0.7.4-alpha

VersionCode 11, package tom.friday, release/0.7.4, exact base 306ec3c171816573650b5e0e84367c6b20547f76 (green CI). The initial external-media commit 212aaee passed CI; the continuation completes the remaining Windows header, YouTube search URL fallback and targeted low-churn requirements without changing the app version.

- MediaKeyControl sends Android media key DOWN/UP pairs without NotificationListener, new permission or isMusicActive gating. Stop/close sends STOP then PAUSE; close, or stop after a YouTube handoff/with clock preference, requests stock clock. After pause/resume/stop/close, report global music_active_after after 250 ms; this is not app-specific verification. Verified means dispatch returned without exception, not that playback or decoder release was confirmed.
- Unified control_media and Web LAN controls: local player first, Cast with a detected active session second (same binding for probe and action), then Android media button dispatch. No fallback after an attempted Cast mutation. Relative internal/Cast seek +/-15 s bounded to duration where known, exact external seek rejected. Local/ Cast close stops and requests clock. Cast auto-resume suppression includes close. No capture, wake, FIR, VAD or audio focus changes. Tool count remains 24.
- Web controls add previous/next/rewind/fast-forward/close with existing PIN/Host/Origin checks. SOAP, GENA, discovery, network security and radio catalog unchanged. No new dependencies/permissions or C++/NDK changes. Tests cover mappings, relative position and action declarations. Physical SmartTube session targeting and close/decoder behavior must be retested.

- HTTP extension headers accept lowercase ASCII letters/digits/dot/underscore/hyphen after case normalization; framing, duplicate critical headers, Host/Origin/PIN checks unchanged. YouTube search accepts an exact validated HTTPS YouTube URL before text validation, preserving the optional boolean instant check.
- SCPD XML cached once per service; RFC 1123 date formatter with two-digit day preserved for HTTP. Hot validators use ASCII loops and reusable split patterns. SSDP reuses its receive packet and restores its length before each receive; GENA volatile subscriber flag updated on all removals (including failure and expiry), add and stop, skips idle tick calls. Single-entry synchronized read-only chime cache retains 6720 sample bytes; audited AudioTrack.write caller and tests do not mutate samples. No changes to PCM synthesis, audio/wake capture or protected tool/playback classes.
- Added tests for extension headers, invalid names/CR/LF/framing, cached SCPD identity/XML, date and numeric bounds, callback IPv4 validation, search URL fallback, GENA flag and deterministic cached PCM. App version unchanged; DLNA advertised version remains 0.7.2. Real Windows enumeration and performance impact remain hardware-test requirements.

## Previous checkpoint

# Friday standalone — 0.7.3-alpha

Candidate versionCode 10, package tom.friday, release/0.7.3, exact base ec1f6f80a27faa15e2a9258d3036af70d74f028d (green CI).

- YouTubeLauncher validates exact HTTPS host allowlist, no credentials/fragments/nondefault port, direct link length <=1024. Search text <=200 characters, control characters stripped, no raw URL, UTF-8 encoded; SmartTube method=play only for instant mode. Generated query URLs can exceed 1024 after encoding but have fixed origin and bounded source text. Resolves packages beta/stable/legacy/NewPipe in that order. Stops local player/Cast only after resolving a handler; if launch subsequently fails, no automatic restoration. finish_on_ended when clock preference enabled. Shared Google Clock launcher. No direct YouTube streaming or extraction.
- Web LAN play routes validated YouTube links to the launcher; search and clock actions use existing PIN/Host/Origin checks. Voice tool open_youtube (8 base/24 total, 21 mutating) confirms accepted launch only. New tool classification and Cast resume handoff marker prevent an old session from reopening playback; PlayerActivity suppresses automatic clock return on the stopped generation during handoff. Existing audio focus/capture/playback code unchanged. Target app may acquire focus before a spoken confirmation finishes. Android background activity restrictions and app/version-specific instant play/auto-close remain physical-test requirements.
- Normal start/talk arms persistent service_armed and returns START_STICKY. Null-intent restart requires armed plus API key. Explicit stop action and MainActivity Ferma disarm. Trial/missing key not sticky; onDestroy does not disarm unexpected shutdown. Optional autostart_on_boot (default false) and non-exported BootReceiver for BOOT_COMPLETED require armed + API key, then start foreground service. No guarantee against force-stop, permission restrictions or repeated LMKD. No new Gradle dependencies or C++/NDK changes; only RECEIVE_BOOT_COMPLETED permission and receiver added.
- RadioPlayer, RadioCatalog, wake, FIR, VAD, DLNA-SOAP and GENA unchanged. Existing DLNA wire version remains 0.7.2. Tests cover URL allowlist, UTF-8 search and mode, invalid queries and tool declarations. CI does not verify installed-app behaviors or real device boot/LMKD recovery.

## Previous checkpoint

# Friday standalone — 0.7.2-alpha

Candidate versionCode 9, package tom.friday, release/0.7.2, exact base 96b1e3377e8e907bca87045b18f8310c70972f79 (green CI). Owner reports physical 0.7.1 SOAP, GENA subscribe/initial NOTIFY/unsubscribe, multicast M-SEARCH, Windows native upnp.dll GetProtocolInfo and DAFUPnPProvider Multimedia.DMR classification working. SupportsVideo/SupportsAudio remain false; Windows Cast to Device inclusion is not yet demonstrated.

- Optional return_to_clock_on_idle (default false), saved with Avvia. PlayerActivity launches stock Google clock on IDLE only while resumed; otherwise finishes without stealing focus. Explicit clock button unchanged.
- DMR description adds URLBase derived from the accepted socket's local address, explicit X_DLNADOC/X_DLNACAP, updated version. Sink adds legacy Windows MIME types and four explicit DLNA profiles; advertised formats are not proof of codec decoding support. Next/Previous are successful no-ops for single-track playback; SetPlayMode accepts NORMAL only (712 otherwise); ListPresets/SelectPreset accept FactoryDefaults only (701 otherwise). No player changes. CM direction/status allowed values. XML headers use quoted UTF-8, DATE/SERVER, EXT on successful SOAP only.
- HTTP accepts repeated non-critical headers (first value retained), rejects critical duplicates and all transfer encoding. Valid POST Expect: 100-continue gets interim response before reading body; unsupported expectations rejected. Header/body limits, peer/Host/Origin checks and PIN remain. Rejections use whitelist-only diagnostics; SOAP error diagnostics retained. No raw request data. GENA limits unchanged.
- Tests cover descriptions/SCPDs/profile entries, SOAP actions and allowed arguments, interim response before body, duplicate headers, XML/Web response headers and sanitized diagnostics. No new Gradle dependencies, C++/NDK changes, or changes to wake/voice/audio/radio/MediaPlayer pipelines. Windows DAF audio/video flags and Google clock foreground behavior require device retesting.

## Previous checkpoint

# Friday standalone — 0.7.1-alpha

Candidate versionCode 8, package tom.friday, release/0.7.1, exact base a1adbc592306fca65eff7be52543e3f02338eafa (green CI). Owner reports physical 0.7.0 Now Playing, Web LAN, HLS/MP4 hardware decoding (AVC, 48.8 MB PSS), SSDP NOTIFY working; SOAP returns 402 before header validation and Windows PlayTo does not list the renderer.

- Replaced platform-dependent SOAP/DIDL XML parser with bounded pure Java parser. Namespace scopes, prolog, comments, CDATA, empty tags and predefined/numeric entities supported; no DTD/custom entities. Input 32768 chars, stack depth 32, 4096 nodes (including attributes/comments), max 24 SOAP arguments. No javax.xml production parser. SOAP accepts text/xml or application/xml and logs only fixed control path, exception simple class, UPnP error code.
- DMR-1.50, PnP-X and device foundation descriptors, UUID-derived serial, extended MIME list and AVTransport/ConnectionManager actions; empty SetAVTransportURI clears DLNA state without stopping unrelated sources. HEAD documents supported, no body. LastChange and ConnectionManager properties evented.
- GENA new subscriptions, renewal/removal, max 4 per service, expiry 300–1800 s, SEQ starts 0, coalescing bounded worker with hard 2 s connect/write/read deadlines and failure eviction. Callback must be literal RFC1918 HTTP and match the subscribing peer; no DNS/redirects. SID also bound to peer/service. Initial event after response, subsequent updates from a separate observation-only player listener and volume/mute sampling approximately once a second in the existing SSDP loop. Removed on stop, sockets/executor closed. No URL/IP/title/PIN diagnostics. The receiver remains trusted-LAN only, DLNA unauthenticated, HTTP Web PIN unencrypted.
- SSDP TTL 4, alive initial/repeat after ~1 s/30 s, DATE GMT and zero content length on M-SEARCH replies. MainActivity delayed refresh 400/1200 ms cancelled on pause/destroy.
- Wake/voice/audio/radio/Web LAN playback unchanged; only the additional media observation listener in RadioPlayer. No new Gradle dependencies, permissions, C++/NDK changes. Tests cover XML syntax/limits, descriptors, HTTP bodyless methods, callback validation, subscription cap/peer binding, LastChange. CI does not prove Windows discovery, real Android SOAP or GENA interoperability; physical testing required.

## Previous checkpoint

# Friday standalone — 0.7.0-alpha

Candidate versionCode 7, package tom.friday, release/0.7.0, exact main base 0.6.5 (57214d0d; green CI). Experimental local media renderer on the Lenovo Smart Clock 2. Hardware decode/codec support and actual network interoperability require physical testing.

- One generation-scoped MediaPlayer handles friday_radio, dlna and lan_web; immutable snapshot includes title/subtitle/source, state, video dimensions, position/duration, live flag and generation. Prepared callbacks, surface and audio focus release are guarded; serialized preparation ensures only one native player at a time. Radio refresh after a long pause retains UI dismissal; VOD pause/resume does not restart the stream. Local voice media status/control includes seek for non-live media with known duration. Seek is an asynchronous accepted request, not proof of final decoder position. No extra Gemini tool or URL argument. Existing wake/FIR/VAD/TurnPolicy and audio startup remain unchanged, except Cast resume is skipped if an internal source has taken over.
- PlayerActivity is non-exported, landscape immersive, dark audio clock and video surface aspect ratio, touch controls and seek, 4 s overlay, screen-on only while playing video. UI opens on real PLAYING when Friday is foreground or overlay authorization is granted; manual button and optional settings grant available. Clock/close dismisses the current media generation without stopping it. State callbacks and 1 s UI ticks only while Activity is visible.
- Receiver opt-in (default off) and PIN preference, persistent UUID UDN. Service starts/stops LAN server, no HTTP threads when disabled; socket accept plus at most four concurrent workers, no unbounded task queue. Read timeout 3 s, header 8192/body 32768 bytes, no chunked/persistent HTTP, strict Host/Origin and peer scope, PIN via MessageDigest.isEqual for Web APIs. No CORS. Inline Web panel never embeds the PIN or state; sessionStorage on the browser only. Standard DLNA SOAP is unauthenticated; HTTP PIN is not encrypted. Change stock PIN, trust LAN only, never port-forward.
- SSDP IPv4 multicast/MulticastLock, MediaRenderer description and SCPDs, alive every 30 s/byebye, M-SEARCH if bind/join succeeds; announce-only fallback on ephemeral socket. AVTransport URI/Play/Pause/Stop/REL_TIME Seek and status/capability queries; RenderingControl volume/mute; ConnectionManager protocol list. Bounded XML without DTD/external entity resolution, bounded JSON, DIDL escaped metadata. Minimal renderer: no GENA SUBSCRIBE, queue, transcoding, or full UPnP certification. Some controllers may not discover or control it; test VLC/Plex and codecs on device.
- LAN URL validator: HTTPS public/RFC1918, HTTP only literal RFC1918 IPv4; no credentials/fragments or prohibited addresses, every observed hop checked (3 redirects, 3 s connect/read). Restrictive public IPv6 global-unicast policy. MediaPlayer cross-domain redirect header unchanged; DNS/native redirects/HLS subrequests are not fully controllable. Android base cleartext is enabled by explicit request (Gemini/Radio Browser domains deny it), radio validation and WSS untouched. No raw PIN/URL/title/IP/transcript in new application diagnostics; native/vendor logs not controlled. No new Gradle deps/C++/NDK changes.
- Tests: LAN URL policy, SSDP, SOAP/DIDL/escaping, seek/volume/mute, PIN comparison correctness, origin, bounded HTTP/XML/JSON parsing. PIN comparison uses constant-time primitive; tests do not claim timing proof. Real network and media/SurfaceView behavior require hardware testing.

## Previous checkpoint

# Friday standalone — 0.6.5-alpha

Candidate versionCode 6, package tom.friday, release/0.6.5, exact base 0.6.4 (7053f2a2; green CI). Owner observed a cold-start live_overflow while collecting speech during setup.

- Modular follow-up presets: Essential continue off, reply 5 s, caps 0/2, sliding 6/60 s; Natural continue 4 s, reply 7 s, caps 3/4, sliding 8/90 s; Continuous continue 6 s, reply 10 s, caps 8/6, sliding 16/120 s. Caps are consecutive by mode; switching modes resets the other counter.
- Three optional integer preferences (default -1, from preset): followup_reply_sec (4/6/8/10/12/15), followup_continue_sec (0/2/4/6/8/10), followup_max (2/4/6/8/12/15). Invalid values or types fall back to preset. A zero continue wait disables spontaneous follow-up, not real clarification questions. Explicit positive continue wait enables it even in Essential; without a max override Essential uses its restrictive reply cap of 2. Max override sets both enabled consecutive caps and enlarges the sliding capacity to at least that max, retaining its preset time window. UI below conversation mode, saved by Avvia / Parla ora and read at next session. Initial wait 12 s, VAD, guard, error/closure checks, 20-turn and 8-minute session limits remain unchanged.
- FrameBus capacity 200 -> 400 slots (4 s; 128000 PCM bytes, +64000 bytes plus metadata). To make the extra queue usable without immediately failing live_stale, align MAX_AGE_NS to 4 s, also affecting the existing PcmPackets age check. Existing overflow, epoch, mute and stale fail-closed behavior retained. WebSocket connect/setup deadlines unchanged, so this buffers longer preambles but does not extend connection timeout.
- Tests cover preset caps and windows, explicit overrides, invalid values, disabled/enabled continue, exact sliding boundaries, and expanded queue capacity with stale/overflow protection. No C++/NDK, Manifest, dependency, wake, FIR, Cast or radio playback changes. RadioCatalog User-Agent FridaySmartClock/0.6.5. Physical follow-up timing and cold-start memory/latency still to test.

## Previous checkpoint

# Friday standalone — 0.6.4-alpha

Candidate versionCode 5, package tom.friday, release/0.6.4, based exactly on 0.6.3 (45062a96; green CI). Owner-reported device observations: connection delayed the cue by about 800 ms, the old 100 ms tail guard let cue echo trigger phantom turns, pre-cue PCM accumulated and synchronous Cast pause added 60–450 ms to startup.

- Suspend internal radio and acquire exclusive focus before WebSocket connection or cue; focus denial aborts both. Two session-scoped helpers run Cast pause and (in persistent mode with cue enabled) the existing PCM cue concurrently with socket setup. Pause FrameBus before cue. After cue, 300 ms cancellable acoustic guard; after confirmed Cast pause, also wait until 200 ms past its completion. Reset the lease's queue and monotonically advance the capture watermark before collecting clean speech. Main waits for both helpers before capture; no duplicate cue. Cue-disabled persistent mode resets PCM after the Cast guard if pause was accepted, otherwise retains the approved history. Legacy recorder keeps its existing cue placement.
- Helper joins are limited to 1000 ms during startup. Timeout/incomplete startup aborts rather than capturing contaminated audio. During final cleanup, interrupt helpers and join in 1000 ms steps before consuming the Cast result or releasing focus/resuming media. Synchronous Android Binder transactions cannot be forcibly timed out; if one stalls, final cleanup may exceed 1000 ms (and rearm is deferred), rather than losing ownership of a late pause. Interrupt is checked before sending the pause request. Explicit pause/stop/play_radio overrides remain intact. No persistent helper threads.
- Initial/EXPECT_REPLY local VAD now requires 10 voiced frames within 15 (100 ms voiced evidence in 150 ms, not necessarily consecutive) and 80 consecutive quiet frames for end. CONTINUE remains 14/25 and 70 quiet. No changes to native VAD, wake model, FIR, transcript policy or existing PCM limits.
- RadioPlayer prepareAsync latch timeout 10 s instead of 7 s; fast streams return immediately on completion. RadioCatalog User-Agent FridaySmartClock/0.6.4. No change to network security policy.
- Tests: resetTurn clears pre-cue PCM, rejects older capture timestamps and cannot reopen an invalid lease; VAD parameters and start/end boundaries checked. No new dependencies/permissions/C++/NDK changes. No raw titles/transcripts/credentials in new diagnostics. Physical measurements of cue timing, acoustic tails, Binder latency, false turns and slow radio streams still required.

## Previous checkpoint

# Friday standalone — 0.6.3-alpha

Candidate versionCode 4, package tom.friday, release/0.6.3, based exactly on 0.6.2 (099e10f0). Owner reports scheduling spikes of 35–97 ms, wake overflow/reset cascades, seven preset CDN redirects blocked, and delayed Cast suspension.

- Wake consume priority -8 (reader unchanged -16); queue 30 blocks / 600 ms capacity (115200 sample bytes in stereo), max wait 400 ms and max PCM age 600 ms. Initial rate validation after 1 s; watchdogs unchanged. Checked in-place reset enabled for Jarvis too; fallback recreation retained if reset fails. Default thresholds Friday .55, Jarvis .72, Nabu .85; explicit overrides unchanged.
- DC-normalized symmetric Kaiser FIR 181 taps, beta 5.8, cutoff 7500 Hz, delay 90 input samples, 91 multiplications per retained output versus 257. Original filterResponse test unchanged; additional symmetry/convolution regression. CPU improvement and false wake rate need physical measurement.
- HTTPS radio: provider domain boundary matching for CDN hops; HLS restricted to trusted origins, directory MP3/AAC/AAC+ accepts validated public hosts. HTTPS, no credentials/fragments, port 443, 512 character URL limit, every observed redirect checked, all DNS addresses checked. For untrusted directory origins final response must have a direct audio MIME; playlist detected on a previously untrusted chain is rejected. MediaPlayer cross-domain redirect header unchanged; native DNS/segment fetches cannot be fully constrained by Java preflight, so not an absolute SSRF sandbox. No model URL argument. Existing bounded directory read and timeouts unchanged. User-Agent 0.6.3.
- Cast pause moved before WebSocket connect, after internal radio suspension. PLAYING/BUFFERING and supports(PAUSE), including unknown zero mask; safe single cast_suspend log (enum, mask, boolean). Finally resume unchanged, explicit pause/stop/play_radio overrides retained.
- No new dependencies, permissions, C++/NDK changes or raw media/transcript logging. CI and physical retest remain separate.

## Previous checkpoint

# Friday standalone — 0.6.2-alpha

Candidate versionCode 3, package tom.friday, release/0.6.2. Base 0.6.1 (7812e1b) merged fast-forward into main after green CI and owner-reported physical tests: D4, stop_ringing, Cast status/pause/resume/stop and web_search opt-in verified.

- PCM chime 587.33 Hz / 880 Hz, 55 + 85 ms, 24 kHz mono 16-bit, 8 ms fades, 6720 byte transient array; MODE_STATIC AudioTrack released in finally. Playback latency/volume on Lenovo to verify.
- Soft capture discontinuities revoke PCM. If collecting, cancel; after atomically ending capture, drain the pending response without requiring the PCM lease, then close without follow-up. Hard mute/stop/policy invalidation still cancels immediately. Flush final PCM before endTurn; shutdown allows up to 8 s grace for a completed capture then cancels if necessary.
- Best-effort Cast auto-pause on PLAYING + pause bit, resume after focus release if not overridden by explicit pause/stop/play_radio. No persistent vendor callback. Native binder latency and actual pause/rearm are hardware-test items.
- RadioPlayer is generation-scoped, uses native MediaPlayer and AUDIOFOCUS_GAIN, asynchronous prepare with 7 s latch timeout, no persistent idle worker. Voice suspension before connect; prepared radio deferred until response ends. Explicit pause/stop clears pending resume. After >15 s pause or a synchronous failed restart, reprepare; native asynchronous error clears player/focus. Service destruction invalidates session tokens and releases resources.
- 17 owner-supplied HTTPS presets and name aliases. Radio Browser de1/at1, 2500 ms connect/read, 32 KiB cap, no cache. No model URL parameter. Validate URLs, all DNS addresses and observed redirects. Native MediaPlayer cannot enforce our resolver on subsequent network fetches, including HLS segments; arbitrary directory origins are deliberately rejected. Directory audio restricted to preset provider hosts, HLS to exact known preset URLs; cross-domain redirect header and cleartext disabled, not a complete SSRF sandbox. This is a conservative limitation of the requested native API, not a claim that arbitrary public radio URLs are safe.
- 23 local tools (7 base, 16 timed). play_radio verified means prepared/deferred, not audio already heard. Successful play_radio closes after playback so it can start. Search stays opt-in. No new dependencies/permissions or audio-frame allocations.

CI verifies offline tests and ARMv7 APK. Radio stream availability, prepare latency (including DNS/HTTP/native setup beyond the latch), actual focus timing and physical recovery remain to test. No raw station query or URLs in Friday diagnostic logs. Native system logs are outside Friday's control.

## Previous checkpoint

# Friday standalone — 0.6.1-alpha

Candidate versionCode 2, package tom.friday. Based on standalone 0.6.0 (b34fd8b), whose CI passed. User reports D4 ACK arriving before persisted state and T3 stopping ringing timers/alarms on Lenovo.

- D4 single mutation, up to three read-only D23 snapshots with delays 0/120/250 ms; ambiguous CREATE is terminal unknown. ADD/RESET retain conservative verification, reset recalculates time.
- T3 stop reports firing_before/after, with one optional reread after 120 ms. State 3 exposed as firing. Verified means correlated stop request, not guaranteed silence if firing_after remains positive.
- 22 local tools (6 base, 16 timed opt-in). Cast normal permission, on-demand bind, bounded Bundle parser, existing playback only; no launch or persistent callback. Queue next/previous mask 64/128 per latest vendor evidence, also accepts 16/32 per compatibility decision; supported_commands_raw exposed to tool response only. Owner reports live verified results for get_media_status, pause, resume and stop; next/previous/seek still require physical confirmation.
- Google Search tool is now opt-in (default false). Owner reports close 1011 during setup with search enabled on gemini-3.1-flash-live-preview; disabling search connects successfully. Existing explicitly saved preferences are preserved. Grounding metadata discarded before bounded queue. No raw search query or conversation logging. Actual availability depends on Gemini model/account/quota; no automatic reconnect or mutation retry added.
- Exclusive transient audio focus (USAGE_ASSISTANT, CONTENT_TYPE_SPEECH) replaces MAY_DUCK after Live setup, before capture. The owner observed radio playback preventing VAD end-of-speech until 26–30 s. Focus denial ends the session rather than continuing capture without exclusivity; acquired focus is released in finally even if socket cleanup fails. Physical retest required.
- Close reason diagnostics are bounded ASCII categories, not free-form server text; redact credentials and discard arbitrary text to preserve privacy.
- Owner reports D4 and stop_ringing verified live. No changes to wake/VAD/PCM, conversation thresholds, dependencies or timed process structure. CI and physical tests remain distinct.

## Previous checkpoint

# Friday standalone — 0.6.0-alpha

Migration source: [helios-ai commit 3f808ae](https://github.com/tommaso82/helios-ai/tree/3f808ae8aaefe8b076a257c9584318855d2e7e45), Friday Alpha 0.5.5. New package `tom.friday`, versionCode 1, branch `main`. This is a new application, not an in-place update of `pl.mateusz.helios.ai`.

## Current implementation

- Friday-only 32 Java classes plus the unchanged Home Assistant JNI Java interface, 14 JVM test classes and native VAD smoke test. No legacy HA dashboard/service, updater or music integration.
- Persistent microphone: native stereo source 7 reference, shared FrameBus, 16 kHz 10 ms frames and local WebRTC VAD; original wake pipeline, audio settings and engine retained. microWakeWord upstream pin bdf91410ee54bf3a2baf698af5c071c5cbac4ea2; libfvad pin 99fd86bbb8093a8d0433db3da1d8959c1682adcc.
- TurnPolicy from 0.5.4: Essential/Natural/Continuous, Natural default, 0/2500/5000 ms, 250 ms post-playback guard, cap spontaneous 2 / expected replies 2 in Natural. Continuous 4000/6000 ms and caps 6/3. Input recognition signal on follow-up, bounded 256-char output tail, 128-slot socket queue. No raw text/PCM diagnostics.
- 20 tools from 0.5.5: status/volume/brightness/manual-auto; 16 timed tools opt-in. D23 alarm operations, typed D4 timer create/add/reset, pause remaining field 4. No D5 text query or blind retries.
- New prompt tells Gemini to call list_events autonomously, never ask users for technical IDs, and act on an unambiguous single compatible event. Other conversational instructions preserved.
- New icon, minimal five-permission manifest, preferences `friday_prefs`, foreground channel `friday_voice`.

## Evidence and limits

The source [0.5.4 CI](https://github.com/tommaso82/helios-ai/actions/runs/49124867446) and [0.5.5 CI](https://github.com/tommaso82/helios-ai/actions/runs/49127190442) both succeeded. The owner reported physical testing and requested the ref/ID prompt fix from 0.5.5. No complete individual hardware results for every 0.5.4/0.5.5 tool were supplied for this migration; no claim of full physical validation is made.

Historical clock tests established ordinary device bindings, volume, basic alarm creation/listing and existing timer operations. D4 contracts and paused residual are supported by static evidence; reaching the native dispatcher and confirming each effect remain physical-test requirements. D23 skip/snooze/stop acknowledgment is not proof of actual ringing or skipped occurrence. Brightness readback is not a light measurement. The owner previously reported 13 sessions of 0.5.3 with no TTS echo passing the guard; guard reduced from 350 to 250 ms in 0.5.4. This is historical evidence, not a new test of 0.6.0.

## Next device validation

Stop the old assistant first; keep stock firmware and services. Install the new package, enter Gemini credentials and select the previous audio/wake profile. Verify wake JNI, response audio, follow-up closure and rearm; then volume/brightness permissions and timed operations one at a time using nonessential test alarms/timers. Confirm actual timer state and UI. Never retry an uncertain create/add/reset blindly. Compare aggregate diagnostics only.

CI on this repository validates compilation/tests and the APK but cannot substitute for a physical Lenovo test.

## Documentation

- [Hardware access](docs/HARDWARE-ACCESS.md)
- [Capability inventory](docs/Friday-Censimento.md) and [CSV](docs/Friday-Censimento.csv)
- [Display protocol](docs/Friday-Display.md) and [CSV](docs/Friday-Display.csv)
- [Native contracts, evidence and limits](docs/Friday-Contratti-diretti-2026-12-13.md)
- [VAD provenance](docs/WEBRTC-VAD-PROVENANCE.md)
- [Vendor inventory — metadata only](docs/VENDOR-APK-INVENTORY.md)
- [Attributions](NOTICE)

Research documents describe historical checkpoints and are not rewritten as claims of new device validation. The original source repository is unchanged.
