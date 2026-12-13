# Inventario forense APK stock — Lenovo Smart Clock 2

**Supplemento:** [dossier del secondo agente](https://github.com/tommaso82/helios-ai/blob/3f808ae8aaefe8b076a257c9584318855d2e7e45/docs/RESEARCH-FRIDAY-HELIOS-DOSSIER-2026-12-12.md) e [consolidamento](https://github.com/tommaso82/helios-ai/blob/3f808ae8aaefe8b076a257c9584318855d2e7e45/docs/INTEGRATION-NATIVE-FINDINGS-2026-12-12.md). Ricalcolati SHA256 dei tre APK e due ELF disponibili: corrispondono ai riferimenti, ELF identici per hash alle entry ARMv7 MediaShell. OEM hash storico, non ricontrollato in questa sessione. Il dossier non riporta la sua tabella hash promessa; non confondere i nostri hash con un'identificazione indipendente dei file del collega.


Checkpoint 12 dicembre 2026. Firmware 1.2.2_627_LenovoCD-24502F_ROW_2201050321. I quattro APK originali allegati sono stati riaperti in questa sessione: hash SHA-256 calcolati sui byte, dimensioni effettive e ZIP entries verificati. Consultati anche i quattro dump dumpsys package allegati. I file proprietari e i dump completi restano presso il proprietario, non nel repository pubblico. Non confondere i metadati verificati con un'analisi completa DEX/ELF: i simboli qui sotto sono stati ricercati come stringhe, non equivalgono a una decompilazione completa.

| File locale | Byte | SHA-256 | DEX |
|---|---:|---|---|
| mediashell.apk | 147956297 | 8ce279e52b7506baf204351b0b33b18724bf6849958d6442ff6f3b977fc07a40 | classes.dex, classes2.dex, classes3.dex, classes4.dex |
| assistant-launcher.apk | 33126600 | 1e5b52f356ef7c078619dc369cccf704060aca484754cef454fa921598ed8c21 | classes.dex, classes2.dex |
| assistant-core.apk | 3489565 | 3986ae875d59c2f30a419524d6084f15b09bd050e6b7a980ebcbf48565a92e7c | classes.dex, classes2.dex |
| assistant-oemapp.apk | 2263793 | ad07a76b6aa18e2b62a0ba787acf702f2b46df47fa6983fb997cdb3c88a8563f | classes.dex |

| APK | Package | Versione / code | UID osservato | Path ADB |
|---|---|---|---|---|
| mediashell | com.google.android.apps.mediashell | 1.56.285116 / 2851161 | 10048 | /product/priv-app/com.google.android.apps.mediashell/com.google.android.apps.mediashell.apk |
| assistant-launcher | com.google.assistant.launcher | 11.51.6.416171605 / 111706 | 10048 condiviso MediaShell | /product/app/com.google.assistant.launcher/com.google.assistant.launcher.apk |
| assistant-core | com.google.assistant.core | 11.51.6.416171605 / 286206 | 10044 | /product/priv-app/com.google.assistant.core/com.google.assistant.core.apk |
| assistant-oemapp | com.google.assistant.oemapp | 10 / 29 | android.uid.system / 1000 | /product/priv-app/com.google.oem/com.google.oem.apk |

Dump di riferimento: mediashell-package.txt, assistant-launcher-package.txt, assistant-core-package.txt, assistant-oemapp-package.txt. MediaShell/Launcher condividono UID e permessi privilegiati CAPTURE_AUDIO_HOTWORD, MODIFY_AUDIO_ROUTING, RECORD_AUDIO. MediaShell dichiara CAST_MANAGER/REMOTE_CONTROL_MANAGER normal, CAST_AUTH signature|privileged. Core: HOME SystemLauncherShim; MODIFY_AUDIO_SETTINGS, WRITE_SECURE_SETTINGS, SET_MEDIA_KEY_LISTENER tra permessi. OEM: UID sistema, ScoriaAssistantOemService, ScoriaAssistantOemAccessoryService, ScoriaAssistantOemLocaleService, ScoriaAssistantOemOtaService; nessuna modifica OTA.

## Contenuto ZIP e stringhe DEX verificate
- MediaShell ARMv7: libassistant.so, libcast_assistant_1.0.so, libcast_bluetooth_2.0.so, libcast_external_audio_pipeline_1.0.so, libcast_shell_android.so, libcrashpad_handler.so, libcrashpad_handler_trampoline.so, libduocore.so. IAssistantService in classes.dex; getHotwordEnabled/setHotwordEnabled in classes.dex e classes2.dex.
- Launcher ARMv7: libdart_ui_flutter_artifacts.so e libflutter.so. IAssistantUiClient, ClockFaceManager, AlarmRingerManager, TimerRingerManager presenti in classes.dex. Intent launch_quartz_action e classe AssistantLauncherActivity nel dump.
- Core: nessuna libreria lib/*.so nell'APK; classes.dex contiene getHotwordEnabled, setHotwordEnabled, onMicStateChanged, IAssistantUiClient, IAssistantService. Possibile pista per capire ripristino automatico hotword; non prova che Core sia il responsabile.
- OEM: nessuna libreria lib/*.so nell'APK; classes.dex contiene ScoriaAssistantOemService e micMuteState. Non prova da sola la semantica del GPIO.

## Interfacce e prove già disponibili (vedi NATIVE-BRIDGE-RESEARCH)
6 bind riusciti nel probe: Core IAssistantUiClient; MediaShell IAssistantService, ICastManager, IRemoteControlManager; OEM IAssistantOemService, IAssistantOemAccessoryService. Descrittori completi e classi in doc research e sorgenti probe. Core volume media tx23/22, alarm tx17/16, lettura luminosità tx15 double e tx14 int semantica non chiara; non scrivere luminosità non verificata. Core tx5 timed protocol, MediaShell tx1 callback sperimentale, tx5/6 hotword getter/setter booleano: comportamento runtime OFF→ON confermato 0.2. Nessun setter nuovo dedotto da nomi. OEM getter tx14 max output80, tx11 mic sensitivity -29, accessory tx6 LED0 osservati nel probe; nessuna scrittura OEM.
Funzioni riuscite: volume media, volume alarm con quantizzazione, creazione sveglia singola, elenco eventi, disabilita sveglia nel probe, pausa/riprendi/cancella timer esistente. Non validate: timer create, snooze, stop ringing, enable/delete alarm, offline, riproduzione media effettiva. Crash UI Google temporaneamente associati al bridge callback; non stabilita causalità. Non ripetere test invasivi.
Le precedenti ipotesi su classi interne, metodi AlarmTimerService/MediaService/ClientAudioService, endpoint e socket restano nel doc storico: non sono API pubbliche validate. Nessuna nuova decompilazione completa eseguita oggi. Le precedenti annotazioni di offset DEX devono essere riproducibili prima di nuovi comandi non testati. Non pubblicare APK, chiavi o dump interi. Per riprodurre recuperare con adb shell pm path e adb pull, confrontare hash.
