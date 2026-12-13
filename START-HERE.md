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
