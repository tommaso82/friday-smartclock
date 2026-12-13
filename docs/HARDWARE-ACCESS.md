# Accesso e inventario Lenovo

Modello LenovoCD-24502F / Helios, MT8167 ARM32 armeabi-v7a, RAM1GB storage8GB, Android10/API29 kernel4.14.141+, 800×480, stock density240. Firmware osservato 1.2.2_627_LenovoCD-24502F_ROW_2201050321. Bootloader locked verified green. No dock disponibile. Preservare firmware e app stock.

## Accesso al proprio dispositivo

Friday è un'app Android separata; non richiede root per il proprio funzionamento e non modifica il firmware, le app stock o l'OTA. Il sideload richiede che il proprietario abbia già predisposto un accesso ADB consentito sul proprio Lenovo. Usare una rete fidata, non esporre ADB a Internet. Per accesso e recupero consultare la documentazione dei tool upstream e conservare credenziali e dettagli di rete esclusivamente in locale.

Strumenti di riferimento: [SmartClock2Tool](https://github.com/SychPL/smartclock2tool), [scrcpy](https://github.com/Genymobile/scrcpy). Gli eventuali launcher, tastiera e mapper già installati dal proprietario vanno preservati.

## Installazione e controllo

Con ADB già connesso al proprio dispositivo, verificare la presenza del clock con `adb devices`, aprire `scrcpy` e installare l'APK di Friday con `adb install -r friday-0.6.0.apk`. Per questa migrazione il package è `tom.friday`, distinto da `pl.mateusz.helios.ai`: non avviare entrambi gli assistenti contemporaneamente. Inserire nuovamente chiave API e preferenze tramite l'interfaccia, senza trasferirle al repository.

Nessun clear-data o uninstall vendor. Nessuna modifica alla densità durante i confronti audio.

## APK vendor osservati
| Package | Path | Versione |
|---|---|---|
| com.google.android.apps.mediashell | /product/priv-app/com.google.android.apps.mediashell/com.google.android.apps.mediashell.apk | 1.56.285116 |
| com.google.assistant.launcher | /product/app/com.google.assistant.launcher/com.google.assistant.launcher.apk | 11.51.6.416171605 |
| com.google.assistant.core | /product/priv-app/com.google.assistant.core/com.google.assistant.core.apk | 11.51.6.416171605 |
| com.google.assistant.oemapp | /product/priv-app/com.google.oem/com.google.oem.apk | 10 |
| com.google.assistant.display.android.updater | pm path | stock |
| com.tonly.helios.ota | pm path | stock |

Recuperare per analisi con adb pull e adb shell dumpsys package PACKAGE. Registrare SHA256. APK, dump completi, token e dati personali fuori dal Git pubblico. Analisi precedente riportava libassistant.so, libcast_shell_android.so, assistant.api.AlarmTimerService/MediaService/ClientAudioService, socket libassist_grpc.socket, assistant_to_cast_browser.socket, assistant_to_cast_utility.socket; local HTTP8008 rispondeva403, HTTPS8443 401: non aggirare auth. Non assumere che queste interfacce siano API pubbliche. Dettagli provati nei documenti Research. dumpsys soundtrigger vuoto, voiceinteraction mEnableService false, nessun soundtrigger HAL file osservato; non prova assenza DSP assoluta.
AudioFlinger: Google mic continuo 48k stereo, richieste app mono16k; AdaptiveDecimator Helios affronta sample flood. Google force-stop riparte automaticamente. Non disabilitare.

## Inventario verificato 12 dicembre
Vedi [VENDOR-APK-INVENTORY.md](VENDOR-APK-INVENTORY.md): APK riaperti, SHA-256, dimensioni, DEX, librerie, package dump. Il package updater compare nei dump come aggiornato, ma il suo APK non è uno dei quattro analizzati. Nessun binario proprietario pubblicato.
