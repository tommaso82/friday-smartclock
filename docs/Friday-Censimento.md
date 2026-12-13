# Friday · Censimento delle funzioni native del Lenovo Smart Clock 2

**Aggiornamento incrementale del 13 dicembre 2026.** Consultare anche il [dossier originale sui contratti diretti](Friday-Contratti-diretti-2026-12-13.md), archiviato integralmente dopo questo checkpoint. Contiene nuove evidenze statiche su D4/ClientOp, ADD/RESET, snapshot timer, cronometro, stabilità Binder, quadranti e rendering, Cast e politica di riapertura del microfono. I collegamenti RPC residui, l'accessibilità effettiva e il collaudo restano aperti; non modifica le classificazioni di prova fisica o la build installata. Le proposte sui follow-up non sostituiscono il piano del proprietario ancora in discussione.

**Aggiornamento del 13 dicembre 2026.** Il [dossier DisplayRequest e DisplayEvent](Friday-Display.md) identifica i 24 rami rimasti aperti nella prima ricognizione e distingue le alternative Java da quelle native. Il [registro tecnico CSV](Friday-Display.csv) contiene i riferimenti per ogni campo. Le 106 voci funzionali qui sotto restano il punto di partenza. [Consulta la matrice delle funzioni in CSV](Friday-Censimento.csv).

**13 dicembre 2026** · Lenovo CD-24502F · Android 10 ARMv7 · Helios [alpha-0.5.0, revisione 2676cc7](https://github.com/tommaso82/helios-ai/blob/2676cc7c0d4616149d3e3ae7c817f134a5ae7461/docs/INTEGRATION-NATIVE-FINDINGS-2026-12-12.md) · app Alpha 0.5.2, codice 57, commit applicativo 7c375bd.

**79 funzioni richieste e 27 voci aggiuntive.** La prima tabella conserva il perimetro originale. Le aggiunte includono dettagli di funzioni già raggruppate, segnali in ingresso e componenti interni. Il numero di righe non misura il numero di comandi disponibili.

Tra le 79 voci, **17** hanno un riscontro sul dispositivo per l’effetto descritto, **5** un riscontro limitato, **51** una prova statica e **6** restano ipotesi per l’uso richiesto. Le prove fisiche sono storiche. In questa sessione ho letto i binari e il repository senza collegarmi al clock.

## Come leggere la matrice

- **Orig.** conserva il colore fornito. **A** indica un effetto osservato in passato. **A*** limita la prova alla parte specificata. **B** indica codice, contratto o struttura statica. **C** indica che manca il collegamento essenziale con la funzione richiesta. Una stringa isolata sarebbe **D**. Nessuna riga dipende soltanto da una stringa.
- **Friday** riporta il nome del tool Gemini, **UI** per i pulsanti di AlphaActivity, **interno** per il trasporto usato dal bridge e **—** per le funzioni senza comando dedicato riscontrato in questi percorsi. L'app contiene anche codice Helios preesistente. La sua presenza da sola non rende una funzione disponibile a Friday.
- Nelle prime 79 righe, **16** sono coperte dai **12** tool dichiarati, **3** dalla UI, **3** dal trasporto e **57** non hanno un comando dedicato. I due tool di base coprono sei voci. I dieci tool per sveglie e timer richiedono l’attivazione del bridge sperimentale, disabilitato di default.
- Nella colonna **Percorso** la lettera seguita da numero indica una transazione del contratto sotto, salvo **D** per campo di DisplayRequest e **T** per operazione interna al campo 23. Gli ID di riga a due cifre sono semplici riferimenti di catalogo. **LA** indica un indirizzo virtuale in libassistant.so. Gli offset DEX indicano code_item nel classes.dex del componente.

## Copertura delle 79 richieste

| Area | Voci | A | A* | B | C | Coperte da tool |
|---|---|---|---|---|---|---|
| Sveglie e timer | 23 | 6 | 0 | 17 | 0 | 10 |
| Audio e assistente Google | 15 | 8 | 2 | 5 | 0 | 5 |
| Google Cast e multimedia | 21 | 0 | 0 | 19 | 2 | 0 |
| Display e interfaccia grafica | 11 | 3 | 2 | 2 | 4 | 1 |
| Hardware Lenovo e accessori | 9 | 0 | 1 | 8 | 0 | 0 |
| **Totale** | 79 | 17 | 5 | 51 | 6 | 16 |

## Contratti di riferimento

Il probe storico ha ottenuto il collegamento ai sei servizi seguenti. Il manifest di ciascun APK li dichiara esportati. Il collegamento è una prova separata dall’esecuzione di una singola funzione. Nella revisione letta il manifest sorgente Friday non dichiara i due permessi Cast. La disponibilità nella build installata va verificata.

| Sigla | Servizio | Interfaccia | Vincolo di componente |
|---|---|---|---|
| C | AssistantCoreService | IAssistantUiClient | Nessun permesso specificato |
| G | AssistantService | IAssistantService | Nessun permesso specificato |
| K | CastManagerService | ICastManager | CAST_MANAGER |
| R | RemoteControlManagerService | IRemoteControlManager | REMOTE_CONTROL_MANAGER |
| O | ScoriaAssistantOemService | IAssistantOemService | Nessun permesso specificato |
| H | ScoriaAssistantOemAccessoryService | IAssistantOemAccessoryService | Nessun permesso specificato |

**F** identifica IAssistantCallback, dal servizio verso il client. F3 setBrightness è una notifica ricevuta dal client. Non dimostra un setter per il pannello. D23 è il ramo temporizzato di DisplayRequest. Ad esempio, T7 indica la stessa operazione per pausa e ripresa, distinta dal valore booleano. K7 restituisce più proprietà in una sola risposta.

## 1. Sveglie e timer

| ID | Orig. | Funzione | Prova | Friday | Percorso | Riscontro o limite |
|---|---|---|---|---|---|---|
| TEM-01 | 🟢 | Elencare sveglie e timer | A | list_events | T1 | Entrambe le liste osservate. Nella 0.5.2 esito qualitativo sul timer attivo. |
| TEM-02 | 🟢 | Creare sveglie singole | A | create_alarm | T5 · data | Comparsa in lista alle 01:58. Affidabilità dello squillo aperta. |
| TEM-03 | 🟡 | Creare sveglie ricorrenti | B | create_recurring_alarm | T5 · ricorrenza | Giorni 0 domenica … 6 sabato. Serve riscontro del calendario sul clock. |
| TEM-04 | 🟡 | Modificare sveglie | B | edit_alarm | T8 | Solo ora e minuti. Verificare stesso ID, calendario e stato. |
| TEM-05 | 🟡 | Abilitare sveglie | B | enable_alarm | T6 · true | Manca prova isolata del passaggio 4 → 1. |
| TEM-06 | 🟢 | Disabilitare sveglie | A | disable_alarm | T6 · false | Stesso ID osservato in transizione 1 → 4. |
| TEM-07 | 🟡 | Eliminare sveglie | B | delete_alarm | T2 · sveglia | Da dimostrare la scomparsa del solo ID scelto. |
| TEM-08 | 🟡 | Saltare la prossima ricorrenza | B | — | T9 | Verificare che resti pianificata la ricorrenza seguente. |
| TEM-09 | 🟡 | Posticipare lo squillo (snooze) | B | — | T4 · Lbus.k 0x138608 | Serve un secondo squillo al momento previsto. |
| TEM-10 | 🟡 | Interrompere la suoneria | B | — | T3 | Risposta osservata in una prova con crash. Esito inconcludente. |
| TEM-11 | 🟡 | Cambiare suoneria | B | — | T8 singola / T11 predefinita | Lbgz distingue tipo e ID. L’elenco UI è più corto dell’enum. |
| TEM-12 | 🟡 | Ascoltare un’anteprima | B | — | T10 · PreviewAlarmSoundRequest | LA 0xabbcee legge anche il campo 8. Significato aperto. |
| TEM-13 | 🟡 | Impostare durata snooze | B | — | T11 · Lbhf.1 | Millisecondi. Lchn.onStop 0x16e9bc. Verificare il valore riletto. |
| TEM-14 | 🟡 | Impostare durata suoneria | B | — | T11 · Lbhf.2 | Millisecondi. Lcgq.onStop 0x16a500. Verificare il valore riletto. |
| TEM-15 | 🔵 | Creare timer | B | — | D4 · ExecuteLocalActionRequest → timer.CREATE_TIMER | Catena fino a scheduler.SET e 8/8 offline. Manca accettazione sul clock. |
| TEM-16 | 🟢 | Mettere in pausa timer | A | pause_timer | T7 · true | Stesso ID 1 → 2. Riscontro qualitativo anche nella 0.5.2. |
| TEM-17 | 🟢 | Riprendere timer | A | resume_timer | T7 · false | Stesso ID 2 → 1 nel probe. Da confermare nella build attuale. |
| TEM-18 | 🟢 | Eliminare timer | A | delete_timer | T2 · timer | Un timer → zero con sveglia invariata nel probe. |
| TEM-19 | 🔵 | Estendere timer | B | — | LA AddTimeToTimer 0x5d18b8 | Interno. Solo incremento positivo. Manca ingresso da Friday. |
| TEM-20 | 🔵 | Resettare timer | B | — | LA ResetTimer 0x5d1e08 | Interno. Riparte dalla durata originale. Ingresso aperto. |
| TEM-21 | 🔵 | Avviare cronometro | B | — | LA StartStopwatch 0x589866 | Registrazione RPC. Nessun avvio osservato da app. |
| TEM-22 | 🔵 | Mettere in pausa cronometro | B | — | LA PauseStopwatch 0x5898a0 | Registrazione RPC. Accesso esterno ignoto. |
| TEM-23 | 🔵 | Resettare cronometro | B | — | LA ResetStopwatch 0x5898da | Registrazione RPC. Accesso esterno ignoto. |

## 2. Audio e assistente Google

| ID | Orig. | Funzione | Prova | Friday | Percorso | Riscontro o limite |
|---|---|---|---|---|---|---|
| AUD-01 | 🟢 | Leggere volume multimediale | A | get_device_status | C23 | Valore intero multimediale osservato. |
| AUD-02 | 🟢 | Impostare volume multimediale | A | set_volume | C22 → C23 | 78 → 73 → 78 osservato. |
| AUD-03 | 🟢 | Leggere volume sveglia | A | get_device_status | C17 | Valore intero indipendente dal volume media. |
| AUD-04 | 🟢 | Impostare volume sveglia | A | set_volume | C16 → C17 | Richiesto 41, letto 40. Ripristino 45 rispetto a 46 iniziale. |
| AUD-05 | 🟢 | Leggere mute microfono Android | A | get_device_status | AudioManager.isMicrophoneMute | Stato Android. La disponibilità del flusso audio richiede altre prove. |
| AUD-06 | 🟢 | Leggere sensibilità microfono | A | — | O11 | −29 coincide con il valore di riserva. Unità da verificare. |
| AUD-07 | 🟢 | Leggere limite volume OEM | A | — | O14 | Costante 80 della build. Tenere separata dalla scala Core. |
| AUD-08 | 🟡 | Leggere ritardo audio multizona | B | — | O19 | Valore di riserva 10. Unità e ritardo reale ignoti. |
| AUD-09 | 🟢 | Leggere stato hotword Google | A | UI | G5 | Lettura storica, pulsante Leggi. |
| AUD-10 | 🟢 | Abilitare o disabilitare hotword | A* | UI | G6 → G5 | OFF temporaneo, poi ON. Persistenza e causa del ritorno ignote. |
| AUD-11 | 🟡 | Avviare conversazione Google | B | — | G2 | Assistant stock. Da verificare l’avvio effettivo. |
| AUD-12 | 🟡 | Interrompere conversazione Google | B | — | G3 | Verificare la fine della conversazione stock. |
| AUD-13 | 🟡 | Inviare richiesta testuale a Google | B | — | D5 · Lbuw.sendTextQuery 0x13ab74 | text.QUERY è asincrona. Esito e dipendenza dalla rete aperti. |
| AUD-14 | 🟡 | Identificare voce Assistant | B | — | G10 | Restituisce una stringa sul tipo di voce. Nessuna identificazione del parlante. |
| AUD-15 | 🟢 | Ricevere eventi Assistant | A* | interno | G1 → F9 | Confermato il ramo display. Gli altri eventi F richiedono prove distinte. |

## 3. Google Cast e multimedia

| ID | Orig. | Funzione | Prova | Friday | Percorso | Riscontro o limite |
|---|---|---|---|---|---|---|
| MED-01 | 🟡 | Leggere stato Cast | B | — | K6 · CastStatus | CAST_STATE, IDLE_SCREEN e LOCAL_PLAYBACK. Risposta reale da verificare. |
| MED-02 | 🟡 | Leggere versione Cast | B | — | K16 | Stringa versione del motore. |
| MED-03 | 🟡 | Identificare applicazione attiva | B | — | K6 · APP_ID, DISPLAY_NAME | App Cast attiva. Distinta dall’Activity Android in primo piano. |
| MED-04 | 🟡 | Leggere titolo, artista, album e copertina | B | — | K7 · MEDIA_INFO → METADATA | TITLE, ARTIST, ALBUM_NAME e IMAGES facoltativi. |
| MED-05 | 🟡 | Leggere durata e posizione riproduzione | B | — | K7 · DURATION, CURRENT_TIME | Double. Durata assente possibile con −1. Secondi da verificare. |
| MED-06 | 🟡 | Avviare receiver Cast | B | — | K21 | Richiede receiver ID compatibile. Controllare APP_ID risultante. |
| MED-07 | 🟡 | Interrompere receiver Cast | B | — | K11 | Verificare uscita dall’app Cast corrente. |
| MED-08 | 🟡 | Mettere in pausa riproduzione | B | — | K9 → K7 | Maschera 1. Confermare PAUSED. I tasti Android non provano Cast. |
| MED-09 | 🟡 | Riprendere riproduzione | B | — | K10 → K7 | Confermare PLAYING e avanzamento della stessa sessione. |
| MED-10 | 🟡 | Traccia successiva | B | — | K12 → K7 | Maschera 64. Verificare cambio di traccia. |
| MED-11 | 🟡 | Traccia precedente | B | — | K13 → K7 | Maschera 128. Verificare la coda effettiva. |
| MED-12 | 🟡 | Spostare posizione (seek) | B | — | K14 → K7 | Maschera 2. Unità del double da confermare. |
| MED-13 | 🟡 | Attivare sottotitoli | B | — | K22 → K7 | Verificare HAS_TEXT_TRACKS e IS_CAPTIONS_ENABLED. |
| MED-14 | 🟡 | Sospendere o riattivare Cast | B | — | K5 / K8 | Riguarda il servizio Cast. Differente dalla pausa del brano. |
| MED-15 | 🟡 | Modificare nome dispositivo Cast | B | — | K4 → K6 | Controllare DEVICE_NAME e persistenza. |
| MED-16 | 🟡 | Gestire sessioni e callback Cast | B | — | K15 / K17 / K18 | ID sessione e registrazione o rimozione callback. |
| MED-17 | 🟡 | Controllare dispositivi multimediali remoti | B | — | R1–R6 | Gestione app e sessione. Compatibilità dei destinatari ignota. |
| MED-18 | 🟡 | Scoprire sessioni multimediali remote | B | — | R8 / R9 | Sottoscrizioni distinte per dispositivi e sessioni attive. |
| MED-19 | 🟡 | Inviare messaggi e comandi a receiver remoti | B | — | R7 / R10 | Contratti stringa e byte distinti. Payload applicativo da verificare. |
| MED-20 | 🔵 | Riprodurre YouTube o video | C | — | K21 generico | Mancano receiver compatibile e riproduzione osservata sul display. |
| MED-21 | 🔵 | Avviare receiver grafico personalizzato | C | — | K21 / CastUiService | Manca prova di compatibilità con un receiver proprio. |

## 4. Display e interfaccia grafica

| ID | Orig. | Funzione | Prova | Friday | Percorso | Riscontro o limite |
|---|---|---|---|---|---|---|
| VIS-01 | 🟢 | Leggere luminosità | A | get_device_status | C15 / Settings.System | Doppia lettura. Scala stock non lineare e valori asincroni possibili. |
| VIS-02 | 🟢 | Leggere modalità luminosità | A* | — | C14 | Intero osservato. Correlazione con modalità reale da validare. |
| VIS-03 | 🟡 | Impostare luminosità tramite Android | B | — | Settings.System · Lzn.n 0x14a648 | WRITE_SETTINGS dichiarato. Concessione canWrite da verificare. |
| VIS-04 | 🟡 | Attivare luminosità automatica | B | — | Settings.System · Lzn.m 0x14a5d4 | Modalità distinta dal livello. Serve concessione e riscontro del sensore. |
| VIS-05 | 🟢 | Ripristinare quadrante originale | A* | UI | launch_quartz_action | Ritorno al launcher Google. Nessuna prova del ripristino di un design specifico. |
| VIS-06 | 🟢 | Inviare DisplayRequest native | A | interno | C5 → G12 | Trasporto provato sulle richieste timed. Ogni altro ramo va valutato a parte. |
| VIS-07 | 🟢 | Ricevere DisplayEvent | A | interno | F9 | Risposte correlate. Stabilità del ciclo di vita ancora aperta. |
| VIS-08 | 🔵 | Inviare ClientOp grafici | C | — | C13 · Lama | Esiste un percorso UI interno. Capacità grafica esterna generica ignota. |
| VIS-09 | 🔵 | Cambiare quadrante programmaticamente | C | — | ClockFaceManager 0x188e04 | Selezione interna filtrata. Manca comando esterno confermato. |
| VIS-10 | 🔵 | Controllare modalità notturna stock | C | — | C20 / O10 | Riguardano il riavvio. Nessun interruttore del tema identificato. |
| VIS-11 | 🔵 | Visualizzare schede personalizzate nel launcher Google | C | — | Nessun ingresso confermato | Una finestra Cast e una scheda del quadrante sono oggetti diversi. |

## 5. Hardware Lenovo e accessori

| ID | Orig. | Funzione | Prova | Friday | Percorso | Riscontro o limite |
|---|---|---|---|---|---|---|
| HW-01 | 🟡 | Rilevare supporto Hard Tap | B | — | O18 | Restituisce true costante. Verificare un gesto reale. |
| HW-02 | 🟡 | Registrare listener Hard Tap | B | — | O15 | ITapEventListener.onTap. Da verificare la consegna. |
| HW-03 | 🟡 | Rimuovere listener Hard Tap | B | — | O16 | Verificare che cessino le notifiche. |
| HW-04 | 🟡 | Rilevare connessione dock | B | — | H2 | Listener onConnect / onDisconnect. Stato iniziale ignoto. |
| HW-05 | 🟡 | Accendere LED dock | B | — | H3 | Conferma visiva con base collegata necessaria. |
| HW-06 | 🟡 | Spegnere LED dock | B | — | H4 | Serve base collegata e luce inizialmente accesa. |
| HW-07 | 🟡 | Regolare luminosità LED dock | B | — | H5 | Livelli salvati 1…10. La preferenza può cambiare anche senza base. |
| HW-08 | 🟢* | Leggere stato LED dock | A* | — | H6 | Solo 0 senza dock. Il valore false è ambiguo finché manca la conferma di connessione. |
| HW-09 | 🟡 | Ricevere eventi caricatore | B | — | H7 | IChargerStatusListener.onChargeStart / onChargeStop. Distinti dal collegamento del dock. |

## 6. Altre 27 voci emerse dal confronto

Le voci X dettagliano capacità, letture ed eventi assenti come righe autonome nella lista iniziale. Il conteggio è separato per evitare duplicazioni. L’unica già coperta in parte da un tool è X15.

| ID | Area | Voce | Prova | Riferimento | Limite |
|---|---|---|---|---|---|
| X01 | Eventi OEM | Tasti volume | B | O3 / O4 → onVolumeKeyEvent(int,int) | Nel DEX OEM esiste la chiamata al listener. Restano da interpretare i due interi. |
| X02 | Eventi OEM | Pressione lunga di volume + | B | O3 / O4 → onVolumeUpKeyLongPress(boolean) | Callback separato osservato nel codice. Verificare il significato del booleano. |
| X03 | Eventi OEM | Variazioni del mute | B | O6 / O7 → onMicMuteStateChanged(int) | Distinguere eventi OEM e lettura puntuale Android. Verificare il comportamento con il selettore fisico. |
| X04 | OEM | Prefisso del nome Cast | B | O1 | Costante Lenovo Smart Clock2 con spazio finale. Il nome configurato può differire. |
| X05 | OEM | Suffisso SSID Cast | B | O2 | Costante q003 della build. |
| X06 | OEM | Ultimo avvio silenzioso o al buio | B | O9 / O10 | Due getter di stato storico. Nessuna deduzione sul tema attivo. |
| X07 | Assistant | Verifica compatibilità del client | B | G8 | Esito booleano per la versione specificata. |
| X08 | Assistant | Notifica Assistant pronto | B | G9 → IAssistantReadyCallback.onReady | Può distinguere servizio collegato e motore pronto. Da osservare il momento di consegna. |
| X09 | Assistant | Segnalazione di un tocco | B | G4 touchTap | Ingresso verso Assistant. Tenere distinto dal sensore Lenovo O15. |
| X10 | Assistant | Cambiamenti hotword | B | F1 | Evento separato dalla lettura G5. Verificare se segnala il ritorno automatico a ON. |
| X11 | Assistant | Inizio e fine risposta, fine conversazione | B | F6 / F7 / F8 | Tre notifiche distinte. La presenza dei metodi non dimostra l’invio in ogni sessione. |
| X12 | Assistant | Notifica di azione eseguita | B | F11 | La semantica per i timer rimane aperta. Serve comunque la rilettura dell’evento. |
| X13 | Sveglie | Leggere impostazioni globali | B | T1 → Lbhd.7 → Lbhe | Snooze e durata in Lbhf, suoneria predefinita in Lbgz. La 0.5.2 estrae solo gli eventi. Presenza effettiva da controllare. |
| X14 | Sveglie | Elenco delle suonerie iniziali | B | Lcgw 0x16b87c / Lbgx 0x10e9cc | Sette voci UI iniziali con ID 0, 2, 3, 4, 5, 6, 7. Elenco statico, disponibilità da verificare. |
| X15 | Timer | Durata, scadenza e residuo in marcia | A* | T1 → Lbhm.3 e .5 | Già parzialmente in list_events. Riscontro qualitativo 0.5.2, precisione da misurare. |
| X16 | Timer | Residuo in pausa | B | LA 0x5d12b4 / Lbhm.4 | Nel modello interno il campo 4 rappresenta il residuo in ms. Da confermare la corrispondenza col messaggio display. |
| X17 | Timer | Configurazione del servizio | B | LA ConfigAlarmTimer 0x58982c | Registrazione RPC separata da UpdateAlarmSettings. Proprietà effettive e disponibilità ignote. |
| X18 | Cast | Leggere nome e capacità touch | B | K6 · DEVICE_NAME / TOUCH_ENABLED | Campi del Bundle. Validarne presenza e tipo. |
| X19 | Cast | Leggere stato player e causa di arresto | B | K7 · PLAYER_STATE / IDLE_REASON | Separare PAUSED, BUFFERING, IDLE e UNKNOWN. |
| X20 | Cast | Leggere operazioni supportate | B | K7 · SUPPORTED_MEDIA_COMMANDS | Maschera dipendente dalla sessione. Un bit da solo non dà accesso a un comando. |
| X21 | Cast | Leggere tracce testo e stato sottotitoli | B | K7 · HAS_TEXT_TRACKS / IS_CAPTIONS_ENABLED | Due booleani distinti, da confrontare con il contenuto. |
| X22 | Cast | Verificare versione del client | B | K20 | Compatibilità del client distinta dalla stringa di versione K16. |
| X23 | Cast | Impostare ritardo multizona | B | K3 | Parametro long. Nessuna equivalenza acquisita con le unità o la proprietà letta da O19. |
| X24 | Cast | Leggere nome Android dal receiver | B | ICastReceiverServiceImpl 0x303458 | Consulta device_name e ripiega su Build.MODEL. Collegamento da Friday da provare. |
| X25 | Cast | Versione contratto receiver | B | ICastReceiverServiceImpl 0x303444 | Costante intera 1. Distinta dalla versione Cast K16. |
| X26 | Cast UI | Registrazione e chiusura di una sessione host | B | ICastUiService.registerHost / ICastUiSession.unregister | AbstractCastUiService.onBind 0x3127c8 restituisce lo stub. Permesso CAST_MANAGER. Accettazione dell’host aperta. |
| X27 | Cast UI | Notifiche di apertura e chiusura finestre | B | ICastUiHost.onWindowOpened / onWindowClosed / onWindowEvent | Callback verso un host già ammesso. Nessuna prova per le schede Google. |

## 7. Decisioni da prendere dopo il censimento

1. **Completare la mappa in sola lettura.** Priorità a X13 e ai campi del timer in pausa. L’elenco già transita per Friday. L’analisi può partire dal parser e da dati sintetici. Il passaggio decisivo sarà rilevare quali campi lo stock restituisce veramente.
2. **Chiudere le quattro lacune della 0.5.2.** Ricorrenza, modifica dell’ora, abilitazione ed eliminazione della sveglia sono già nel codice. Per promuoverle serve evidenza sullo stesso evento di prova, con lista prima e dopo, UI integra e ripetibilità. Il precedente crash della UI stock rende inaffidabile il solo riscontro di un messaggio di risposta. La causa non è stata isolata. Tenere separati i test dalle sveglie importanti.
3. **Proseguire CreateTimer in parallelo alla lettura.** Il [consolidamento §§8–14](https://github.com/tommaso82/helios-ai/blob/2676cc7c0d4616149d3e3ae7c817f134a5ae7461/docs/INTEGRATION-NATIVE-FINDINGS-2026-12-12.md#L71-L245) aggiorna il dossier precedente. D4 → ExecuteLocalActionRequest → timer.CREATE_TIMER → TimerModule → HandleSetTimer → manager → scheduler.SET è la pista diretta. La suite riporta 8/8 su dati sintetici. Restano aperti la conversione nel tipo atteso dal backend, il collegamento RPC al gestore effettivo, l’ammissione della richiesta e la prova di un nuovo ID con durata, comparsa e squillo. Nessun tool create_timer nel codice esaminato. D5 text.QUERY resta un percorso diverso.
4. **Per Cast iniziare dai dati.** K6, K7, K15 e K16 chiarirebbero app attiva, stato, sessione e versione. Prima di considerare un controllo remoto o un receiver video serve una sessione reale compatibile.

Nessun test hardware proposto qui è stato eseguito. Per aggiornare il registro conservare ID, build, data, stato iniziale, risultato osservato e limite. Se una modifica ha esito incerto, riconciliare lo stato prima di un nuovo comando.

## Appendice A · Metodo e copertura

Nuova scansione delle definizioni di classe e metodo in tutti i DEX dei quattro APK. Ho confrontato i manifest, le firme dei contratti, gli stub e le implementazioni di interesse. Per G, F, K e R ho ricavato il numero dal Proxy e l’ho associato al metodo dell’interfaccia. Per O e H ho incrociato le costanti TRANSACTION con i metodi delle implementazioni Scoria. Il dispatch Core è offuscato e viene trattato separatamente. Le evidenze ELF provengono dal dossier originale e dal consolidamento successivo del repository.

| APK | DEX | Classi | Metodi definiti | Servizi nel manifest |
|---|---|---|---|---|
| assistant-core | 2 | 2429 | 13290 | 6 |
| assistant-launcher | 2 | 4486 | 25175 | 2 |
| assistant-oemapp | 1 | 2051 | 12418 | 4 |
| mediashell | 4 | 22802 | 127776 | 59 |

**9 DEX, 31.768 definizioni di classe e 178.659 metodi definiti** comprendono dipendenze, codice interno e duplicati tra pacchetti. Il conteggio dei servizi include componenti di processo e di sistema. Non è stato eseguito un esame semantico di ogni metodo. I 69 metodi dei cinque contratti G/K/R/O/H e gli 11 callback F sono elencati integralmente sotto. Core, protocolli annidati, altri listener e interfacce di libreria hanno conteggi separati.

**Confine di completezza.** Nel Launcher Lbrx a 0x12caf0 ha 27 alternative oneof. La prima ricognizione ha approfondito D4, D5 e D23. Il [supplemento Display](Friday-Display.md) assegna un nome alle altre 24 e documenta anche D28, presente nel parser nativo. Lbru a 0x12c5a4 contiene esattamente 11 alternative. La registrazione di AlarmTimerService in LA a 0x589330 comprende 23 nomi RPC. La differenza fra 23 e 11 non misura funzioni mancanti perché ad esempio una sola operazione T7 copre due azioni. Restano fuori dalla valutazione funzionale manutenzione, aggiornamenti, autenticazione, servizi di sistema e codice di terze parti.

**Lbrx** · D2 → Lbrb, D3 → Lbrc, D4 → Lbqj, D5 → Lbqe, D6 → Lbqy, D7 → Lbri, D8 → Lbrh, D9 → Lbrd, D10 → Ldfn, D11 → Lbra, D12 → Lbre, D13 → Lbqn, D14 → Lbqx, D15 → Lbqp, D16 → Lbrv, D17 → Lbqh, D18 → Lbqk, D19 → Lbqg, D20 → Lbrw, D21 → Lbqf, D22 → Lbrf, D23 → Lbru, D24 → Lbrg, D25 → Lbqi, D26 → Lbqm, D27 → Lbqw, D29 → Lbql.

**Lbru** · T1 → Lbrm, T2 → Lbrp, T3 → Lbrs, T4 → Lbrr, T5 → Lbrj, T6 → Lbrl, T7 → Lbrn, T8 → Lbrk, T9 → Lbrq, T10 → Lbro, T11 → Lbrt.

### Core · IAssistantUiClient

Dispatch Lalw.a a 0x77b34. Il trasporto C5 passa per Lyq.k a 0x148a08. I numeri non gestiti o che si limitano a confermare la ricezione restano esclusi dalle funzionalità.

| Transazioni | Ruolo ricostruito |
|---|---|
| C2, C11, C19 | Gestione callback dell’interfaccia stock |
| C3, C4 | Senza gestione nel dispatch esaminato |
| C5 | DisplayRequest |
| C6, C7, C10, C12, C18 | Conferma senza effetto applicativo dimostrato |
| C8 | Stato interno con semantica incompleta |
| C9, C20, C21 | Politiche di riavvio del sistema |
| C13 | Percorso UI ClientOp |
| C14, C15 | Modalità intera e livello double della luminosità |
| C16, C17 | Scrittura e lettura volume sveglia |
| C22, C23 | Scrittura e lettura volume media |

## Appendice B · Indice dei metodi

G, F, K, R sono in MediaShell, con offset del Proxy. O e H sono nell’APK OEM, con offset di ScoriaAssistantOemService$3 e ScoriaAssistantOemAccessoryService$5. Gli offset servono a ritrovare le prove nella stessa build. I nomi di metodi di sistema sono riportati solo per completezza del contratto.

### G · IAssistantService

| ID | Metodo e firma | Offset DEX |
|---|---|---|
| G1 | `registerCallback(IAssistantCallback) → void` | 0x440ae0 |
| G2 | `startConversation() → void` | 0x440e70 |
| G3 | `stopConversation() → void` | 0x440f10 |
| G4 | `touchTap() → void` | 0x440fb0 |
| G5 | `getHotwordEnabled() → boolean` | 0x4408a0 |
| G6 | `setHotwordEnabled(boolean) → void` | 0x440dc0 |
| G7 | `displayRequest(byte[]) → void` | 0x440a38 |
| G8 | `checkClientVersion(int) → boolean` | 0x4407e4 |
| G9 | `registerOnReadyCallback(IAssistantReadyCallback) → void` | 0x440b98 |
| G10 | `getAssistantVoiceType() → String` | 0x440954 |
| G11 | `setCameraState(boolean) → void` | 0x440d0c |
| G12 | `sendDisplayRequest(DisplayRequestWrapper) → void` | 0x440c50 |

### F · IAssistantCallback

| ID | Metodo e firma | Offset DEX |
|---|---|---|
| F1 | `onHotwordStateChanged(boolean) → void` | 0x43efbc |
| F2 | `setFrame(AnimationHint, int[]) → void` | 0x43f24c |
| F3 | `setBrightness(double) → void` | 0x43f1cc |
| F4 | `updateOrientation() → void` | 0x43f2e8 |
| F5 | `onSpeechRecognition(String, boolean) → void` | 0x43f13c |
| F6 | `onResponseStarted() → void` | 0x43f0c0 |
| F7 | `onResponseFinished() → void` | 0x43f044 |
| F8 | `onConversationFinished() → void` | 0x43eebc |
| F9 | `onAssistantDisplayEvent(byte[]) → void` | 0x43ee38 |
| F10 | `getApiVersion() → int` | 0x43ed54 |
| F11 | `onDeviceActionExecuted(String) → void` | 0x43ef38 |

### K · ICastManager

| ID | Metodo e firma | Offset DEX |
|---|---|---|
| K1 | `acquireControlLock(IBinder) → boolean` | 0x300900 |
| K2 | `releaseControlLock(IBinder) → void` | 0x3014c8 |
| K3 | `setMultizoneAudioOutputDelay(long) → boolean` | 0x30103c |
| K4 | `setDeviceName(String) → boolean` | 0x300f84 |
| K5 | `suspendCast(int) → void` | 0x3016cc |
| K6 | `getCastStatus() → CastStatus` | 0x3010f4 |
| K7 | `getMediaStatus() → MediaStatus` | 0x3011b8 |
| K8 | `unsuspendCast() → void` | 0x30182c |
| K9 | `pause() → boolean` | 0x300cac |
| K10 | `resume() → boolean` | 0x300e14 |
| K11 | `stopCurrentApp() → void` | 0x301628 |
| K12 | `nextTrack() → boolean` | 0x300bf8 |
| K13 | `prevTrack() → boolean` | 0x300d60 |
| K14 | `seek(double) → boolean` | 0x300ec8 |
| K15 | `getMediaSessionId() → int` | 0x30127c |
| K16 | `getCastVersion() → String` | 0x30132c |
| K17 | `registerCastManagerCallback(ICastManagerCallback) → void` | 0x301410 |
| K18 | `unregisterCastManagerCallback(ICastManagerCallback) → void` | 0x301774 |
| K19 | `setRebootDelegate(ICastRebootDelegate) → void` | 0x301570 |
| K20 | `checkClientVersion(int) → boolean` | 0x3009b8 |
| K21 | `launchApp(String) → boolean` | 0x300b3c |
| K22 | `enableCaptionMode(boolean) → boolean` | 0x300a74 |

### R · IRemoteControlManager

| ID | Metodo e firma | Offset DEX |
|---|---|---|
| R1 | `launchRemoteControlApp(String, String, String) → boolean` | 0x3042fc |
| R2 | `getRemoteControlSessionInfo(String) → RemoteControlSessionInfo` | 0x3043c0 |
| R3 | `stopRemoteMediaApp(String) → void` | 0x304844 |
| R4 | `registerRemoteControlManagerCallback(IRemoteControlManagerCallback) → void` | 0x304620 |
| R5 | `unregisterRemoteControlManagerCallback(IRemoteControlManagerCallback) → void` | 0x304a54 |
| R6 | `connectRemoteControlSession(String, String, String, String, String, int) → void` | 0x3044bc |
| R7 | `sendMessage(String, String, String, boolean) → void` | 0x304780 |
| R8 | `subscribeToMediaDevices(boolean) → void` | 0x3049a0 |
| R9 | `subscribeToActiveMediaSessions(boolean) → void` | 0x3048ec |
| R10 | `sendMediaControlCommand(byte[]) → void` | 0x3046d8 |

### O · IAssistantOemService

| ID | Metodo e firma | Offset DEX |
|---|---|---|
| O1 | `getCastNamePrefix() → String` | 0x115de8 |
| O2 | `getCastSsidSuffix() → String` | 0x115e00 |
| O3 | `registerVolumeKeyEventListener(IVolumeKeyEventListener) → void` | 0x115f54 |
| O4 | `unregisterVolumeKeyEventListener(IVolumeKeyEventListener) → void` | 0x116074 |
| O5 | `disableNextBootAnimation() → void` | 0x115e34 |
| O6 | `registerMicMuteStateListener(IMicMuteStateListener) → void` | 0x115ed4 |
| O7 | `unregisterMicMuteStateListener(IMicMuteStateListener) → void` | 0x116000 |
| O8 | `setNextBootParams(boolean, boolean) → void` | 0x115fa4 |
| O9 | `isLastBootSilent() → boolean` | 0x115cbc |
| O10 | `isLastBootDark() → boolean` | 0x115c9c |
| O11 | `getMicSensitivity() → int` | 0x115d48 |
| O12 | `enableNextBootAnimation() → void` | 0x115e84 |
| O13 | `takeScreenshot() → SharedMemory` | 0x115bc4 |
| O14 | `getMaxOutputVolume() → int` | 0x115d30 |
| O15 | `registerTapEventListener(ITapEventListener) → void` | 0x115f04 |
| O16 | `unregisterTapEventListener(ITapEventListener) → void` | 0x116024 |
| O17 | `setWifiEnabled(boolean) → boolean` | 0x115cdc |
| O18 | `isHardTapSupported() → boolean` | 0x115c88 |
| O19 | `getMultizoneAudioOutputDelay() → int` | 0x115d98 |

### H · IAssistantOemAccessoryService

| ID | Metodo e firma | Offset DEX |
|---|---|---|
| H2 | `registerConnectionListener(IAccessoryConnectionListener) → void` | 0x112b00 |
| H3 | `turnOnLed() → void` | 0x112d48 |
| H4 | `turnOffLed() → void` | 0x112c8c |
| H5 | `setLedBrightness(int) → void` | 0x112bc8 |
| H6 | `isLedOn() → boolean` | 0x1129f4 |
| H7 | `registerChargerStatusListener(IChargerStatusListener) → void` | 0x112a8c |

## Appendice C · Fonti e identificazione dei materiali

- [Build e prova fisica 0.5.2](https://github.com/tommaso82/helios-ai/blob/2676cc7c0d4616149d3e3ae7c817f134a5ae7461/docs/ALPHA-0.5.2-TIMED.md#L15-L18)
- [Prove storiche, valori e crash](https://github.com/tommaso82/helios-ai/blob/2676cc7c0d4616149d3e3ae7c817f134a5ae7461/docs/NATIVE-BRIDGE-RESEARCH.md#L54-L91)
- [Collegamenti e getter OEM](https://github.com/tommaso82/helios-ai/blob/2676cc7c0d4616149d3e3ae7c817f134a5ae7461/docs/VENDOR-APK-INVENTORY.md#L31)
- [Hotword e ritorno al quadrante](https://github.com/tommaso82/helios-ai/blob/2676cc7c0d4616149d3e3ae7c817f134a5ae7461/docs/SESSION-2026-12-12.md#L9-L11)
- [Mappa Core e Cast](https://github.com/tommaso82/helios-ai/blob/2676cc7c0d4616149d3e3ae7c817f134a5ae7461/docs/AUDIT-DEVICE-CAPABILITIES-2026-12-12.md#L48-L109)
- [Dossier e offset ELF](https://github.com/tommaso82/helios-ai/blob/2676cc7c0d4616149d3e3ae7c817f134a5ae7461/docs/RESEARCH-FRIDAY-HELIOS-DOSSIER-2026-12-12.md)
- [Consolidamento e prove offline](https://github.com/tommaso82/helios-ai/blob/2676cc7c0d4616149d3e3ae7c817f134a5ae7461/docs/INTEGRATION-NATIVE-FINDINGS-2026-12-12.md#L203-L245)
- [DeviceTools](https://github.com/tommaso82/helios-ai/blob/2676cc7c0d4616149d3e3ae7c817f134a5ae7461/app/src/main/java/pl/mateusz/helios/DeviceTools.java) · [AlphaActivity](https://github.com/tommaso82/helios-ai/blob/2676cc7c0d4616149d3e3ae7c817f134a5ae7461/app/src/main/java/pl/mateusz/helios/AlphaActivity.java#L77-L137) · [TimedProtocol](https://github.com/tommaso82/helios-ai/blob/2676cc7c0d4616149d3e3ae7c817f134a5ae7461/app/src/main/java/pl/mateusz/helios/TimedProtocol.java#L117-L128) · [Manifest](https://github.com/tommaso82/helios-ai/blob/2676cc7c0d4616149d3e3ae7c817f134a5ae7461/app/src/main/AndroidManifest.xml)

| File | SHA-256 |
|---|---|
| assistant-core.apk | `3986ae875d59c2f30a419524d6084f15b09bd050e6b7a980ebcbf48565a92e7c` |
| assistant-launcher.apk | `1e5b52f356ef7c078619dc369cccf704060aca484754cef454fa921598ed8c21` |
| assistant-oemapp.apk | `ad07a76b6aa18e2b62a0ba787acf702f2b46df47fa6983fb997cdb3c88a8563f` |
| mediashell.apk | `8ce279e52b7506baf204351b0b33b18724bf6849958d6442ff6f3b977fc07a40` |
| libassistant.so | `3ea4247230041adacb8500367a3987af9059cfca2d78763b19d2d77b2b0a7f18` |
| libcast_shell_android.so | `83ca4fb1300259ca4f121f3a5fd814a843aa9ad9936fbcd69c2faa5a8d3292a7` |
