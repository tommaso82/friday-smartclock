# Friday · DisplayRequest e DisplayEvent sul Lenovo Smart Clock 2

**Aggiornamento incrementale del 13 dicembre 2026.** Consultare anche il [dossier originale sui contratti diretti](Friday-Contratti-diretti-2026-12-13.md), archiviato integralmente dopo questo checkpoint. Contiene nuove evidenze statiche su D4/ClientOp, ADD/RESET, snapshot timer, cronometro, stabilità Binder, quadranti e rendering, Cast e politica di riapertura del microfono. I collegamenti RPC residui, l'accessibilità effettiva e il collaudo restano aperti; non modifica le classificazioni di prova fisica o la build installata. Le proposte sui follow-up non sostituiscono il piano del proprietario ancora in discussione.

**13 dicembre 2026** · CD-24502F · Android 10 · ARMv7 · Analisi statica di Launcher, Core e libassistant.so

**Identificati tutti e 24 i rami rimasti aperti nel Launcher.** Ai 27 rami Java complessivi si aggiunge D28, riconosciuto dal parser nativo. Per il verso opposto risultano 22 alternative Java e una ulteriore alternativa nativa E24. Il metodo di callback si chiama onAssistantDisplayEvent, il messaggio nativo ricevuto si chiama AssistantEvent.

| Struttura | Launcher | Core | libassistant.so | Campo fuori dal oneof |
|---|---:|---:|---:|---|
| D · DisplayRequest | 27 | 27 | 28 | D1 intestazione |
| E · AssistantEvent | 22 | 22 | 23 | E17 accessorio nativo |
| R · DisplayRequestResult contenuto in E4 | 6 | 6 | 6 | R1 intestazione e R2 stato, quest’ultimo visibile in Core e nativo |

**Come usare il dossier.** I simboli D, E e R identificano campi protobuf locali a ciascun messaggio. R7 equivale a E4.7. I numeri non rappresentano transazioni Binder. Ogni oneof può contenere una sola alternativa attiva. Le tabelle includono i metadati per rendere conto di ogni numero. D4, D5 e D23 erano già parzialmente documentati. D2–D27 esclusi questi tre, più D29, costituiscono i 24 rami richiesti.

**Livello delle prove.** B per l’identità statica dei tipi. Le corrispondenze dedotte dal solo nome restano ipotesi C sull’effetto. Le osservazioni fisiche A citate per le liste sono storiche. Nessun comando inviato al clock, nessuna modifica dell’app, dei pacchetti o del repository. Il conteggio descrive i messaggi riconosciuti da questa build. Non misura il numero di comandi eseguibili da Friday.

### Risultati che cambiano il censimento

- **Sveglie.** E13.3 aggiorna le durate globali. L’ordine dei due campi è invertito rispetto alla richiesta D23.11. E20 è un aggiornamento parziale. Solo E4.7.1 ha la struttura che può contenere entrambe le liste.
- **Interfaccia.** Il Launcher dispone di un percorso per le schede grafiche ricevute. E16 va verso il client, D21 riporta l’esito. Rimane aperto come un’app esterna possa presentare una scheda.
- **Domotica.** D10 ed E11 includono messaggi distinti per la scoperta dei dispositivi e l’esecuzione di azioni. La corrispondenza dei sottotipi cambia fra Java e il backend.
- **Sleep timer.** D28 ed E23 riguardano la visualizzazione. Non è stato identificato in questi due messaggi un comando certo per impostare la durata o spegnere la riproduzione.
- **Non disturbare.** D19.1 trasporta un booleano DND. E13.1.5 lo riporta al Core. Si tratta di una proprietà diversa dalla modalità notturna del quadrante.

### Copertura dei riferimenti Java

Sono presenti riferimenti diretti esterni al tipo per **15 delle 28 richieste native** fra Launcher e Core. I due pacchetti ne condividono quattro. Per gli eventi sono **13 su 23**. Questo criterio individua punti di codice da esaminare, senza contare come utilizzo il solo descrittore protobuf.

| Verso | Launcher | Core |
|---|---|---|
| Richieste | D2, D3, D4, D5, D7, D9, D10, D11, D13, D15, D21, D23, D27 | D2, D5, D9, D19, D20, D21 |
| Eventi | E1, E2, E4, E6, E11, E13, E14, E15, E16, E20, E21 | E1, E3, E4, E8, E13, E16 |

L’assenza di riferimenti diretti è particolarmente importante per D14, D24, D28 e D29. Le rispettive funzioni restano piste di ricerca anche quando il nome nativo è esplicito.

## 1. DisplayRequest · da UI a backend

| ID | Tipo nativo o campo | Funzione | Prova e limite |
|---|---|---|---|
| D1 | `bytes` | Intestazione | Bytes nel Launcher e nel Core. Nel percorso timed contiene l’ID serializzato da Lcyv.c a 0x1b9bfc. Campo esterno alla scelta del comando. |
| D2 | `SetCapabilitiesRequest` | Capacità del client | Il Launcher le dichiara alla connessione in Lceo.f. Anche il Core le sincronizza e verifica il risultato E4. I due schemi Java espongono campi complementari. |
| D3 | `SetConversationParamsRequest` | Parametri della conversazione | Lbvd.r costruisce una lista di parametri. Il tipo non indica da solo una funzione vocale utilizzabile da Friday. |
| D4 | `ExecuteLocalActionRequest` | Azione locale | Lcgl.onClick costruisce una richiesta per le raccomandazioni. La creazione timer via timer.CREATE_TIMER rimane una candidata diversa, provata solo offline. |
| D5 | `CallAssistantBackendRequest` | Richiesta al backend | Supporta input client. Il percorso testuale text.QUERY è documentato. Non è una prova di funzionamento offline. |
| D6 | `ResetRequest` | Reset interno | Nessun campo specializzato nel parser. Oggetto e portata del reset ignoti. Non attribuirgli il reset del timer o del dispositivo. |
| D7 | `StopAssistantInteractionRequest` | Fine interazione | Il Launcher usa questo tipo in dispatchTouchEvent. Campo 1 booleano. Distinto dallo stop dello squillo. |
| D8 | `StartAssistantInteractionRequest` | Inizio interazione | Il parser condivide il booleano di D7. Valore e condizioni necessari per l’avvio da app da verificare. |
| D9 | `SetDevicePropertiesRequest` | Proprietà del dispositivo | Il Launcher lo costruisce alla connessione. Core Lyq.j consulta il fornitore delle proprietà dello schermo. Controllo della luminosità non dimostrato. |
| D10 | `ExplicitAutomationRequest` | Automazione domestica | Il codice stock gestisce ricerca di dispositivi e richieste semantiche. Il ramo di risposta è E11. Le varianti Java e native divergono. |
| D11 | `SendHttpRequest` | Richiesta HTTP dello stock | Percorso usato anche da CustomNetworkImageView. Risposta E4.3. Valutato come componente interno. |
| D12 | `SetExperimentIdsRequest` | Identificativi degli esperimenti | Il nativo legge il campo 1 delimitato. Nei due DEX il messaggio è privo di campi leggibili. |
| D13 | `LogToClearcutRequest` | Registrazione diagnostica | Clearcut. Il Launcher conserva il campo 2 come lista di bytes e il 3 come stringa. Il parser nativo ne riconosce altri. |
| D14 | `PlayTtsRequest` | Riproduzione TTS | Il backend riconosce un campo 1 delimitato. Contenuto, voce e accettazione sconosciuti. E5 indica un evento TTS senza nesso causale provato. |
| D15 | `ModifyUserSessionRequest` | Modifica della sessione utente | Lbvu.run contiene il percorso di fine sessione. E15 descrive cambiamenti di sessione. Non implica gestione arbitraria degli account. |
| D16 | `UpdateAssistantSettingsRequest` | Aggiornamento impostazioni Assistant | Il parser riconosce un campo 1. E4.4 è la risposta compatibile per nome. Nessuna proprietà modificabile confermata. |
| D17 | `ContactRequest` | Contatti | Due campi delimitati nel nativo. E4.5 è il risultato omonimo. Nessuna disponibilità di dati personali accertata. |
| D18 | `FlushClearcutLogsRequest` | Invio dei log Clearcut | Messaggio senza campi specializzati nel parser. Funzione diagnostica interna. |
| D19 | `ConfigUpdateRequest` | Aggiornamento configurazione | Il Core costruisce il campo 1 booleano da dndEnabled. Controlla l’esito in E4. Anche il campo 2 è gestito dal nativo. Evento di configurazione E13. |
| D20 | `UploadFeedbackReportRequest` | Rapporto di feedback | Laau.run contiene la costruzione del rapporto. È un percorso di diagnostica, distinto dal semplice evento E8. |
| D21 | `CompleteExecutionRequest` | Completamento di un’operazione client | Il Launcher risponde a E16 con l’identificativo dell’operazione e il suo esito. Idoneo a comunicare il completamento, senza prova di avvio di una scheda. |
| D22 | `SetMicOpenAllowedRequest` | Permesso logico di apertura microfono | Campo 1 booleano. Distinguere il contratto dalla hotword, dall’acquisizione Android e dall’interruttore fisico. |
| D23 | `TimedEventsRequest` | Sveglie e timer | Undici alternative. Il ramo T1 restituisce la lista in E4.7. Il percorso asincrono E20 è distinto. Alcune operazioni hanno riscontri fisici storici. |
| D24 | `ShowVolumeAndGroupControlRequest` | Pannello volume e gruppo | Richiesta di visualizzazione. E18 ha un nome corrispondente. Non dimostra una variazione del volume. |
| D25 | `ConversationStateUpdateRequest` | Aggiornamento stato conversazione | Il parser tratta il campo 1 come sequenza di messaggi. Non equivale a una lettura dello stato attuale. |
| D26 | `GetAssistantSettingsRequest` | Lettura impostazioni Assistant | Candidato per E4.8. Nel Launcher esiste il lettore della risposta. Richiesta interna ancora opaca. |
| D27 | `PhenotypeRequest` | Configurazione Phenotype | Sei operazioni di configurazione software con risultati E21. Il Launcher contiene percorsi di registrazione, lettura e conferma. |
| D28 | `ShowSleepTimerRequest` | Pannello sleep timer | Solo nativo tra i tre schemi confrontati. Esiste anche E23. L’apertura del pannello e l’impostazione di un timer di spegnimento restano entrambe da dimostrare. |
| D29 | `ForegroundAppRequest` | App in primo piano | Il solo nome non risolve se il messaggio segnala, richiede o cambia l’app attiva. Distinto dallo stato del receiver Cast. |

## 2. DisplayEvent · dal backend al client

| ID | Tipo nativo o campo | Funzione | Prova e limite |
|---|---|---|---|
| E1 | `DeviceStateEvent` | Stato Assistant | Tre enum nel Launcher. Stato, origine dell’ascolto e conclusione del turno. Mappa numerica riportata sotto. |
| E2 | `RecognitionEvent` | Riconoscimento vocale | Il Launcher usa la stringa al campo 2 come testo riconosciuto. Il nativo accetta altri campi. Per il censimento basta il tipo di evento. |
| E3 | `ServerResultEvent` | Risultato del server | Core Lyp.run lo tratta. Il Launcher conserva una struttura con operazioni e mappa. Contenuto dipendente dal backend. |
| E4 | `DisplayRequestResult` | Risultato di DisplayRequest | Intestazione, stato e sei possibili famiglie di contenuto. Riscontro storico per risposte timed correlate. |
| E5 | `TtsEndpointEvent` | Evento TTS | Quattro campi rilevati nel parser. Il nome non identifica con certezza la fine della riproduzione. |
| E6 | `SpeechLevelEvent` | Livello del parlato | Float al campo 1. Lceo.h lo legge a +0x600. Scala e disponibilità durante la sessione da verificare. |
| E7 | `ConnectionSetupEvent` | Preparazione della connessione | Campo 1 delimitato nel nativo. Distinguere dal callback separato IAssistantReadyCallback. |
| E8 | `SendFeedbackEvent` | Richiesta di feedback | Il Core la tratta in Laab.d. Il Launcher conserva un messaggio senza campi propri. |
| E9 | `TimersUpdateEvent` | Aggiornamento timer | Percorso distinto da E20. Il parser nativo accetta il campo 1. Nessuna equivalenza acquisita con la lista completa. |
| E10 | `AlarmsUpdateEvent` | Aggiornamento sveglie | Il Core dichiara Luw al campo 1, lo stesso tipo usato per le sveglie in E20. La frequenza e l’effettiva consegna restano aperte. |
| E11 | `ExplicitAutomationResponse` | Risposta di automazione | Lceo.h la instrada alla gestione domotica. Il Launcher controlla l’identificativo della richiesta. Schema diverso dai risultati E4. |
| E12 | `MicMuteEvent` | Stato mute del microfono | Booleano nel nativo. Non è dimostrato che segua ogni cambio fisico o che sia equivalente ad AudioManager. |
| E13 | `ConfigUpdateEvent` | Aggiornamento configurazione | Configurazione Non disturbare, accessibilità, sottotitoli e durate globali della sveglia. Quarto campo nativo ancora non identificato. |
| E14 | `UserAuthenticationEvent` | Autenticazione utente | Il Launcher gestisce una lista di stringhe per aggiornamenti di identità. Nessun valore personale necessario all’inventario. |
| E15 | `UserSessionEvent` | Sessione utente | Enum e stringa. Gestione stock di avvio, fine e stato sconosciuto. Distinto dalla sessione Cast. |
| E16 | `ExecuteClientOpEvent` | Esecuzione ClientOp | Percorso dal backend alla UI. Il Launcher riconosce operazioni grafiche specifiche e può inviare D21 a completamento. |
| E17 | `bytes / stringa opaca` | Campo accessorio | Nel nativo è letto dallo stesso helper di D1. Non è una variante evento. Il significato del contenuto resta aperto. |
| E18 | `ShowVolumeAndGroupControlEvent` | Pannello volume e gruppo | Corrispondenza nominale con D24. Core usa il termine CONFIG nell’enum e il nativo Control nel tipo. |
| E19 | `ConversationFocusUpdateEvent` | Focus conversazione | Struttura delimitata al campo 1. Non implica controllo del focus audio Android. |
| E20 | `TimedEventsUpdateEvent` | Aggiornamento asincrono timed | Un solo ramo per messaggio, sveglie oppure timer. Il Launcher li consegna a gestori diversi. |
| E21 | `PhenotypeResultEvent` | Risultato Phenotype | Sei alternative, coerenti con D27. Gestione del Launcher visibile in Lceo.h. |
| E22 | `GcmEvent` | Evento GCM | Due campi delimitati nel nativo. Formato applicativo non ricostruito. |
| E23 | `ShowSleepTimerEvent` | Visualizzazione sleep timer | Presente anche nei DEX. Nessuna prova che compaia sul modello o che confermi la creazione di un timer. |
| E24 | `ZwiebackUpdateEvent` | Aggiornamento Zwieback | Solo nativo tra i tre schemi confrontati. Ruolo del campo 1 ignoto. Nessun uso funzionale attribuito. |

## 3. E4 · risultato di una richiesta

| ID | Tipo nativo o campo | Funzione | Prova e limite |
|---|---|---|---|
| R1 | `bytes` | Intestazione risultato | Bytes. Nel ramo timed il campo interno 1 permette di correlare la richiesta. Da distinguere dall’ID della singola sveglia. |
| R2 | `enum` | Stato risultato | Enum 0…4 nel Core e nel validatore nativo. Il valore 1 è trattato come successo per capacità e configurazione. Manca una semantica generale per gli altri valori. |
| R3 | `HttpResponse` | Risposta HTTP | Due interi e bytes nel Launcher. Il risultato è letto anche dai gestori di rete stock. |
| R4 | `UpdateSettingsUiResponse` | Risposta aggiornamento impostazioni | Il parser nativo accetta un messaggio in 1. Associazione nominale con D16. |
| R5 | `ContactResponse` | Risposta contatti | Il parser nativo accetta un messaggio in 1. Associazione nominale con D17. |
| R6 | `AssistantRequestInfo` | Informazioni richiesta Assistant | Un campo delimitato. Nessun collegamento univoco a D5 dimostrato. |
| R7 | `TimedEventsResponse` | Risposta timed | Il campo 1 contiene la coppia delle liste. Il Launcher può inoltrare entrambe ai rispettivi gestori. |
| R8 | `GetSettingsUiResponse` | Risposta lettura impostazioni | Il Launcher distingue nel sottotipo 1 il campo 2 bytes e il campo 3 stringa di errore. |

## 4. Come riconoscere una risposta e un aggiornamento

Il percorso già ricostruito va da Core IAssistantUiClient, transazione 5, a Lyq.k 0x148a08 e MediaShell IAssistantService, transazione 12. Il ritorno usa IAssistantCallback, transazione 9, con byte array. Core Lyp.run 0x147a18 legge il vettore in Lakh a +0x1c e ha un percorso di inoltro onDisplayEvent a +0x94c. Il Launcher legge Lbqd in Lceo.h 0x15efc4 a +0x3e. Il client Friday può ricevere la callback da MediaShell separatamente. L’analisi dei gestori stock non prova che lo stesso insieme di messaggi sia consegnato a ogni client.

| Passaggio | Riscontro | Implicazione per Friday |
|---|---|---|
| D1 → E4.1 | Lbvd.e 0x13cebc controlla l’ID di risposta. Core confronta intestazioni in Lyp.run +0x7b0 e +0x85e | Accettare come risposta alla richiesta solo il risultato correlato. |
| E4.2 | Il parser 0xabb08c tratta il tag 0x10 a 0xabb0f4. Il validatore 0x549dd8 ammette 0…4 | Distinguere campo assente, zero esplicito, valori riconosciuti e sconosciuti. |
| E4.7.1 | Lbpb → Lbpa, con Lbhd al campo 1 e Lbhn al 2. Lceo.h chiama Lbus.e a +0x1142 e Lbws.c a +0x1170 | Per una fotografia completa servono entrambi i rami. Una lista presente e vuota è diversa da un campo assente. |
| E20.1 o E20.2 | Lbpy seleziona Lbhd o Lbhn. Lceo.h chiama Lbus.e a +0x1a2 oppure Lbws.c a +0x180 | Non azzerare la lista assente. Manca l’ID correlato di E4. Un aggiornamento può suggerire una rilettura. |
| E9 o E10 | I due tipi esistono separatamente. I parser 0x906c22 e 0x9054ee riconoscono ciascuno il campo 1 | Conservare i tipi separati da E20 fino a riscontro reale. |

**Significato di R2.** Il Launcher Lbpd conserva il campo 1 e i campi 3–8. Il Core Lajp dichiara anche il 2. Llm.f a 0x128260 converte 0…4 in 1…5. In Lyp.run +0x114 il confronto usa 2 e i rami +0x7d2 e +0x880 arrivano ai messaggi di sincronizzazione riuscita per capacità e configurazione. Il valore wire 1 rappresenta quindi successo in questi due contesti. Lo stesso valore in una risposta timed non prova da solo la persistenza dell’evento né lo squillo.

**Distinzione nativa E20.** Il parser 0xab3002 passa per 0x511cee o 0x511d14. Entrambi scrivono il discriminante a +0x10, rispettivamente 1 o 2, e memorizzano l’oggetto a +8. Per contro, nella risposta alla lista sono due campi indipendenti. Anche quando il programma riceve eventi fuori ordine, E20 non deve completare un’operazione rimasta senza E4.

## 5. Impostazioni, durata delle sveglie e pannelli

### La stessa proprietà cambia numero

| Proprietà | Modifica dalla UI stock | Aggiornamento asincrono | Destinazione Launcher |
|---|---|---|---|
| Durata snooze | D23.11.1.1.1 · Lbhf.1 | **E13.3.2** · Lbon.2 | Lchu.d · shPref_snoozeDuration |
| Durata squillo | D23.11.1.1.2 · Lbhf.2 | **E13.3.1** · Lbon.1 | Lchu.e · shPref_ringingDuration |

Le durate sono in millisecondi nei due messaggi. Sul lato richiesta, Lchn.onStop 0x16e9bc scrive Lbhf.b e Lcgq.onStop 0x16a500 scrive Lbhf.c, entrambi a +0x9e. Lbhf.b corrisponde al campo 1 e Lbhf.c al 2. Per l’elenco, Lbhd.7 → Lbhe.1 → Lbhf è un’altra possibile lettura delle proprietà, se presenti.

Sul lato evento, Lbop 0x125c58 associa il suo campo 3 a Lbon 0x125a0c. In Lceo.h +0x376 il codice legge Lbon.c, lo converte con MILLISECONDS.toMinutes e aggiorna Lchu.d a +0x3ac. A +0x3e0 legge Lbon.b, lo converte nello stesso modo e aggiorna Lchu.e a +0x416. Lchu 0x170914 collega i due osservabili alle chiavi di preferenza a +0x6ae e +0x6d4. I valori sono globali. Non presumere che arrivino insieme o che un aggiornamento sia causato dall’ultima richiesta di Friday.

### E13 ha più usi

- **Non disturbare.** Core Lyo.run 0x147588 collega dndEnabled a Lakk.b a +0x246 per D19.1. Nel percorso inverso Lyp.run +0x436…+0x45a verifica la presenza del booleano Lajd.b corrispondente a E13.1.5 e lo passa a Lyq.o. Il Launcher legge Lboo.b a +0x448. D19 non è un comando generico per tutte le impostazioni del display.
- **Accessibilità e sottotitoli.** Core E13.2 ha campi per inversione dei colori, contrasto, ingrandimento, correzione colore e TalkBack. Sul Launcher lo stesso ramo conserva i campi 8–17 di Lbom. Lceo.h aggiorna Lchu.v a +0x4c8. ClosedCaptionView si registra a 0x18d8cc e si rimuove a 0x18d908. Lbux.a 0x13adfc +0x624…+0x74e usa il valore numerico 11, il carattere 9, le coppie 10/12, 14/15, 16/17 per i colori, il campo 13 e il booleano 8. ClosedCaptionView.c 0x18d7f4 applica lo stile. È un percorso della UI locale distinto dalla selezione della traccia sottotitoli Cast.
- **Pannelli.** D24/E18 e D28/E23 hanno nomi compatibili con comandi di visualizzazione. La condivisione del parser 0x5889cc dimostra solo un campo 1 delimitato. Lo stesso parser è riutilizzato da D14, D16, D26, D29, E7, E24 e R6. Non si può desumere da ciò che il contenuto o l’effetto siano uguali.

## 6. Stato Assistant e operazioni grafiche

### E1 · numeri effettivi sul filo

| Campo | Valori ricostruiti nel Launcher |
|---|---|
| 1 · stato | 0 UNKNOWN, 1 IDLE, 2 LISTENING, 3 THINKING, 4 TTS_PLAYING, 5 ERROR, 7 START_OF_SPEECH, 8 END_OF_SPEECH, 9 EXECUTING |
| 2 · origine ascolto | 0 UNKNOWN_SOURCE, 1 HOTWORD, 2 MICROPHONE_TAP, 3 MIC_REOPEN, 4 MAGIC_MIC, 5 STORYBOOKS, 6 NONINTERRUPTING, 7 HOT_QUERIES |
| 3 · esito del turno | 0 UNKNOWN_RESOLUTION, 1 COMPLETE_TURN, 2 REOPEN_MICROPHONE, 3 REOPEN_MIC_FOR_MAGIC_MIC, 4 LONGFORM_KEEP_MIC_OPEN |

Il valore **6 dello stato** non ha un’associazione in Lbot.b. Conservarlo come sconosciuto. La numerazione Java per ordine di dichiarazione darebbe risultati errati. Prove in Lbou 0x1265e8, Lbot 0x1264cc e 0x1263d8, conversioni Lfd.l 0x20df6c e Lfd.k 0x20df20 e salti di Lceo.h +0xf5e e +0xfa4. Gli ultimi valori di origine ed esito cadono nel rispettivo ramo di default dopo la conversione degli interi validi.

E1 descrive l’Assistant stock. E2 contiene testo, E6 un valore float, E12 un booleano. Questi eventi hanno finalità diverse e nessuno dei quattro dimostra la disponibilità dell’audio del microfono per Friday. Per misurare la copertura basta contare i tipi ricevuti, evitando di registrare conversazioni, immagini e dati utente.

### E16 → D21

Lceo.f 0x15e814 registra capacità grafiche e cita ui.SHOW_RENDERED_CARD, ui.SHOW_IMAGES, ui.SHOW_DIALOG_PROGRESSION, ui.REMOVE_TIMER e quartz.QUARTZ_MEDIA_ACTION. La dichiarazione di una capacità da sola non è prova di rendering. Lceo.h a +0x9b4 legge Lbpf, esamina l’operazione e contiene percorsi per le prime tre voci grafiche e per operazioni sconosciute. A +0xd2c legge la stringa identificativa e a +0xd30 chiama Lbvd.i 0x13d538, che costruisce D21. E16 è quindi una richiesta del backend al client, D21 un completamento nel verso opposto. Questi dati non promuovono a funzione verificata l’inserimento di schede arbitrarie nel quadrante.

## 7. Varianti interne di automazione e Phenotype

La tabella segue i salti dei parser D10, E11, D27 ed E21 e risolve i sottotipi dalle rispettive vtable. Il campo 3 di D10 ed E11 è accessorio. Le alternative Java 4, 5, 6 e 7 dell’automazione raggiungono il ramo generico per campi ignoti in questi due parser nativi. Questo indica una divergenza fra schemi, senza dimostrare il rigetto dell’intero messaggio o l’assenza di altri percorsi.

| Percorso | Tipo abbreviato | Caso | Helper | Vtable | Parser |
|---|---|---|---|---|---|
| D10.1 | FrontendDiscoverSmartHomeDevicesRequest | 0xabf960 | 0xabfa44 | 0xc4f930 | 0xac0bd0 |
| D10.2 | FrontendSemanticExecutionRequest | 0xabf978 | 0x5576ce | 0xc4fb44 | 0xac2878 |
| D10.9 | FrontendClientUpdateRequest | 0xabf9a6 | 0xabfade | 0xc4f800 | 0xac031e |
| E11.1 | FrontendDiscoverSmartHomeDevicesResponse | 0xabfeb6 | 0xabff9a | 0xc4f97c | 0xac1058 |
| E11.2 | FrontendSemanticExecutionResponse | 0xabfece | 0x557616 | 0xc4f898 | 0xac0670 |
| E11.8 | FrontendClientUpdateResponse | 0xabfefc | 0xabfffa | 0xc4f84c | 0x505e50 |
| D27.1 | RegisterPackageRequest | 0xabd5f2 | 0xabd70a | 0xc4f3d8 | 0x92693a |
| D27.2 | BulkRegisterRequest | 0xabd60a | 0xabd76a | 0xc4f424 | 0x92789e |
| D27.3 | UnregisterPackageRequest | 0xabd622 | 0xabd790 | 0xc4f470 | 0x5889cc |
| D27.4 | GetConfigurationRequest | 0xabd63a | 0xabd7b6 | 0xc4f4bc | 0x4e0d72 |
| D27.5 | CommitToConfigurationRequest | 0xabd652 | 0xabd7dc | 0xc4f508 | 0x59d2dc |
| D27.6 | GetCommittedConfigurationRequest | 0xabd66a | 0xabd802 | 0xc4f554 | 0x4e0d72 |
| E21.1 | RegisterPackageResult | 0xab5a0e | 0x513cb2 | 0xc4e4b4 | 0xab53e6 |
| E21.2 | BulkRegisterResult | 0xab5a26 | 0x513de6 | 0xc4e36c | 0xab4efc |
| E21.3 | UnregisterPackageResult | 0xab5a3e | 0x5143ae | 0xc4e500 | 0xab53e6 |
| E21.4 | GetConfigurationResult | 0xab5a56 | 0x5144e8 | 0xc4e54c | 0xab55a6 |
| E21.5 | CommitToConfigurationResult | 0xab5a6e | 0x51461a | 0xc4e598 | 0xab53e6 |
| E21.6 | GetCommittedConfigurationResult | 0xab5a86 | 0x514754 | 0xc4e5e4 | 0xab55a6 |

D10.1 ed E11.1 riguardano il rilevamento dei dispositivi domotici. D10.2 ed E11.2 formano la coppia per l’esecuzione semantica. L’aggiornamento del client usa **D10.9 ed E11.8**, quindi gli indici di richiesta e risposta possono differire. Il Launcher contiene riferimenti in Lceg.a 0x15cd90 e Lcei.a 0x15d32c, oltre al ramo Java 5 in Lced.a 0x15c4c0. Il nome di un metodo domotico non dimostra l’accesso da Friday.

Per Phenotype i sei numeri coincidono invece nei due versi. I percorsi di registrazione, ottenimento della configurazione e conferma sono referenziati rispettivamente in PhenotypeManager.g 0x18b750, Lbvu.run 0x1410e8 e Lbwj.b 0x142448.

## Appendice A · Confronto dei tre schemi

LA riporta le coppie numero campo/tipo wire riconosciute nel parser del sottotipo. 0 indica varint, 2 dati con lunghezza, 5 blocco a 32 bit. Il tipo 2 può contenere testo, bytes, campi packed o un altro messaggio. Sono confronti rilevati nel codice compilato, senza garanzia di esaustività per codifiche alternative. Le colonne Java riportano classe, offset del descrittore e campi del sottotipo. ∅ indica zero campi dichiarati o specializzati in quel parser. Il trattino indica un campo assente dallo schema considerato o un livello interno non applicabile. Una classe Java priva di campi leggibili può conservare dati ignoti.

### DisplayRequest

| ID | LA | Launcher | Core |
|---|---|---|---|
| D1 | — | bytes | bytes |
| D2 | 2/2, 3/2, 4/0, 5/0, 8/0, 9/0, 10/0, 11/2, 12/0, 13/2, 14/2, 15/2, 16/2, 17/0, 18/0 | Lbrb 0x12afc0 · 3 msg repeated Lbhx, 9 bool, 11 msg Lbiq, 15 msg Lbhq | Laky 0x75ddc · 2 msg Lvj, 3 msg repeated Lvm, 4 enum, 8 bool, 10 bool |
| D3 | 1/2 | Lbrc 0x12b110 · 1 msg repeated Lbin | Lakz 0x75f4c · ∅ |
| D4 | 1/2 | Lbqj 0x1299e4 · 1 msg Lbib | Lako 0x7531c · ∅ |
| D5 | 1/2, 2/2, 3/0, 4/0, 5/2, 6/2, 7/0 | Lbqe 0x129448 · 1 msg Lbii, 3 enum, 5 bytes | Laki 0x74838 · 1 msg Lvy, 3 enum |
| D6 | ∅ | Lbqy 0x12ab94 · ∅ | Lakw 0x75bc4 · ∅ |
| D7 | 1/0 | Lbri 0x12b790 · 1 bool | Lalf 0x7659c · ∅ |
| D8 | 1/0 | Lbrh 0x12b688 · ∅ | Lale 0x76494 · ∅ |
| D9 | 1/2, 2/0, 3/2, 4/2, 5/2, 6/2 | Lbrd 0x12b238 · 1 msg Lbhg, 2 enum | Lala 0x76058 · 1 msg Lva |
| D10 | 1/2, 2/2, 3/2, 9/2 | Ldfn 0x1d3f14 · 1 msg oneof Ldft, 2 msg oneof Ldgk, 3 bytes, 4 msg oneof Ldfy, 5 msg oneof Lddv, 6 msg oneof Ldfw, 7 msg oneof Ldgf, 9 msg oneof Ldfp | Lbqg 0xdd758 · 1 msg oneof Lbqm, 2 msg oneof Lbqw, 4 msg oneof Lbqr, 5 msg oneof Lblv, 6 msg oneof Lbqp, 7 msg oneof Lbqt, 9 msg oneof Lbqk |
| D11 | 1/2, 2/0, 3/0, 4/2, 5/2, 6/2, 7/0, 8/0, 9/2 | Lbra 0x12add4 · 1 string, 2 enum, 4 string, 5 bytes, 6 msg repeated Lbqz, 7 bool, 8 bool, 9 string | Lakx 0x75ccc · ∅ |
| D12 | 1/2 | Lbre 0x12b36c · ∅ | Lalb 0x76178 · ∅ |
| D13 | 1/2, 2/2, 3/2, 4/0, 5/2 | Lbqn 0x129e20 · 2 bytes repeated, 3 string | Laks 0x75740 · ∅ |
| D14 | 1/2 | Lbqx 0x12aa88 · ∅ | Lakv 0x75a5c · ∅ |
| D15 | 1/2 | Lbqp 0x12a068 · 1 msg oneof Lbqo | Lakt 0x7584c · ∅ |
| D16 | 1/2 | Lbrv 0x12c75c · ∅ | Lals 0x77414 · ∅ |
| D17 | 1/2, 2/2 | Lbqh 0x1297cc · ∅ | Lakl 0x74bc4 · ∅ |
| D18 | ∅ | Lbqk 0x129b04 · ∅ | Lakp 0x75424 · ∅ |
| D19 | 1/0, 2/2 | Lbqg 0x1296c4 · ∅ | Lakk 0x74aa4 · 1 bool |
| D20 | 1/2, 2/0, 3/2, 4/0 | Lbrw 0x12c9d0 · ∅ | Lalu 0x77658 · 1 string, 2 bool, 3 msg Lalt |
| D21 | 1/2, 2/2 | Lbqf 0x129590 · 1 string, 2 msg Lbic | Lakj 0x74970 · 1 string, 2 msg Lvt |
| D22 | 1/0 | Lbrf 0x12b478 · ∅ | Lalc 0x76284 · ∅ |
| D23 | 1/2, 2/2, 3/2, 4/2, 5/2, 6/2, 7/2, 8/2, 9/2, 10/2, 11/2 | Lbru 0x12c5a4 · 1 msg oneof Lbrm, 2 msg oneof Lbrp, 3 msg oneof Lbrs, 4 msg oneof Lbrr, 5 msg oneof Lbrj, 6 msg oneof Lbrl, 7 msg oneof Lbrn, 8 msg oneof Lbrk, 9 msg oneof Lbrq, 10 msg oneof Lbro, 11 msg oneof Lbrt | Lalr 0x7725c · 1 msg oneof Lalj, 2 msg oneof Lalm, 3 msg oneof Lalp, 4 msg oneof Lalo, 5 msg oneof Lalg, 6 msg oneof Lali, 7 msg oneof Lalk, 8 msg oneof Lalh, 9 msg oneof Laln, 10 msg oneof Lall, 11 msg oneof Lalq |
| D24 | 1/2 | Lbrg 0x12b580 · ∅ | Lald 0x7638c · ∅ |
| D25 | 1/2 | Lbqi 0x1298d8 · ∅ | Lakm 0x74cd0 · ∅ |
| D26 | 1/2 | Lbqm 0x129d14 · ∅ | Lakr 0x75634 · ∅ |
| D27 | 1/2, 2/2, 3/2, 4/2, 5/2, 6/2 | Lbqw 0x12a920 · 1 msg oneof Lbqu, 2 msg oneof Lbqq, 3 msg oneof Lbqv, 4 msg oneof Lbqt, 5 msg oneof Lbqr, 6 msg oneof Lbqs | Laku 0x75954 · ∅ |
| D28 | 1/2 | — | — |
| D29 | 1/2 | Lbql 0x129c0c · ∅ | Lakq 0x7552c · ∅ |

### AssistantEvent

| ID | LA | Launcher | Core |
|---|---|---|---|
| E1 | 1/0, 2/0, 3/0 | Lbou 0x1265e8 · 1 enum, 2 enum, 3 enum | Lajh 0x7251c · 1 enum |
| E2 | 1/0, 2/2, 3/2, 4/5 | Lbpr 0x128460 · 2 string | Lajv 0x73810 · ∅ |
| E3 | 1/2 | Lbpt 0x128694 · 1 msg Lbih | Lajy 0x73c30 · 1 msg Lvx |
| E4 | 1/2, 2/0, 3/2, 4/2, 5/2, 6/2, 7/2, 8/2 | Lbpd 0x1272dc · 1 bytes, 3 msg oneof Lboy, 4 msg oneof Lbpc, 5 msg oneof Lbow, 6 msg oneof Lbov, 7 msg oneof Lbpb, 8 msg oneof Lbox | Lajp 0x72df4 · 1 bytes, 2 enum, 3 msg oneof Lajl, 4 msg oneof Lajo, 5 msg oneof Lajj, 6 msg oneof Laji, 7 msg oneof Lajn, 8 msg oneof Lajk |
| E5 | 1/0, 2/0, 3/0, 4/2 | Lbqa 0x128ea4 · ∅ | Lake 0x742dc · ∅ |
| E6 | 1/5 | Lbpw 0x128a4c · 1 float | Lakb 0x73f60 · ∅ |
| E7 | 1/2 | Lboq 0x125d8c · ∅ | Lajf 0x72308 · ∅ |
| E8 | 1/2, 2/2, 3/2, 4/2, 5/0, 6/2, 9/2, 10/2, 11/0, 12/0 | Lbps 0x128588 · ∅ | Lajx 0x73a88 · 1 string, 2 string, 4 msg repeated Lajw, 5 bool, 6 string, 9 string, 10 string repeated, 11 bool, 12 int32 |
| E9 | 1/2 | Lbpz 0x128d9c · ∅ | Lakd 0x741d4 · ∅ |
| E10 | 1/2 | Lboi 0x1252d8 · ∅ | Laiz 0x71b94 · 1 msg Luw |
| E11 | 1/2, 2/2, 3/2, 8/2 | Ldfo 0x1d40b8 · 1 msg oneof Ldfu, 2 msg oneof Ldgl, 3 bytes, 4 msg oneof Ldfz, 5 msg oneof Lddw, 6 msg oneof Ldfx, 7 msg oneof Ldgg, 8 msg oneof Ldfq | Lbqh 0xdd8e0 · 1 msg oneof Lbqn, 2 msg oneof Lbqx, 4 msg oneof Lbqs, 5 msg oneof Lblw, 6 msg oneof Lbqq, 7 msg oneof Lbqu, 8 msg oneof Lbql |
| E12 | 1/0 | Lbph 0x127ad4 · ∅ | Lajt 0x73600 · ∅ |
| E13 | 1/2, 2/2, 3/2, 4/2 | Lbop 0x125c58 · 1 msg Lboo, 2 msg Lbom, 3 msg Lbon | Laje 0x721dc · 1 msg Lajd, 2 msg Lajc |
| E14 | 1/2 | Lbqb 0x128fac · 1 string repeated | Lakf 0x743e4 · ∅ |
| E15 | 1/0, 2/2 | Lbqc 0x1290cc · 1 enum, 2 string | Lakg 0x744f0 · ∅ |
| E16 | 1/2, 2/2, 3/2, 4/2 | Lbpf 0x127890 · 1 string, 2 msg Lbii, 3 msg Lbik | Lajr 0x733c4 · 1 string, 2 msg Lvy |
| E17 | — | — | — |
| E18 | 1/2 | Lbpv 0x1288bc · ∅ | Laka 0x73e58 · ∅ |
| E19 | 1/2 | Lbor 0x125e94 · ∅ | Lajg 0x72410 · ∅ |
| E20 | 1/2, 2/2 | Lbpy 0x128c4c · 1 msg oneof Lbhd, 2 msg oneof Lbhn | Lakc 0x74084 · 1 msg oneof Luw, 2 msg oneof Lvb |
| E21 | 1/2, 2/2, 3/2, 4/2, 5/2, 6/2 | Lbpq 0x1282f8 · 1 msg oneof Lbpn, 2 msg oneof Lbpj, 3 msg oneof Lbpp, 4 msg oneof Lbpm, 5 msg oneof Lbpk, 6 msg oneof Lbpl | Laju 0x73708 · ∅ |
| E22 | 1/2, 2/2 | Lbpg 0x1279cc · ∅ | Lajs 0x734f8 · ∅ |
| E23 | 1/2 | Lbpu 0x1287b4 · ∅ | Lajz 0x73d50 · ∅ |
| E24 | 1/2 | — | — |

### E4

| ID | LA | Launcher | Core |
|---|---|---|---|
| R1 | — | bytes | bytes |
| R2 | — | — | enum |
| R3 | 1/0, 2/0, 3/2 | Lboy 0x126ce4 · 1 int32, 2 int32, 3 bytes | Lajl 0x72964 · ∅ |
| R4 | 1/2 | Lbpc 0x1271d4 · ∅ | Lajo 0x72cec · ∅ |
| R5 | 1/2 | Lbow 0x126abc · ∅ | Lajj 0x72754 · ∅ |
| R6 | 1/2 | Lbov 0x126740 · ∅ | Laji 0x72648 · ∅ |
| R7 | 1/2 | Lbpb 0x127090 · 1 msg oneof Lbpa | Lajn 0x72ba8 · 1 msg oneof Lajm |
| R8 | 1/2 | Lbox 0x126bc4 · 1 msg Lboz | Lajk 0x7285c · ∅ |

## Appendice B · Tracciabilità delle prove

In libassistant.so ARMv7 gli indirizzi sono virtuali esadecimali, con bit Thumb rimosso per il codice. Il parser seleziona il campo tramite il tag decodificato. Da ogni ramo ho seguito l’helper, la creazione dell’oggetto e il puntatore alla vtable. Il puntatore RTTI a +4 dalla base della vtable identifica il tipo. Lo slot a +0x34 individua il parser. Le factory di D2, D11, D13 ed E8 delegano rispettivamente a 0xab73bc, 0xab90b8, 0xab9614 e 0xab2758. D1 ed E17 usano entrambi 0x54edb4 e 0xba15a8. Nessun tipo di messaggio separato è stato attribuito a questi due campi.

Il CSV riporta le 61 righe principali con indirizzi, riferimenti Java e confronti fra schemi. Il valore esadecimale del tag è l’intero già decodificato, non la sequenza dei byte sulla linea. I riferimenti DEX elencano metodi esterni alla classe del messaggio che citano direttamente il suo tipo. Un riferimento può essere un costruttore, un consumatore o un adattatore. La sua assenza non esclude un percorso generico tramite bytes. Le lettere L e C nella colonna degli offset indicano rispettivamente Launcher e Core.

| Radice | Parser LA | Tabella di salto | Descrittori Java |
|---|---|---|---|
| D | 0xabe240 | TBH 0xabe294, base 0xabe298 | L Lbrx 0x12caf0 · C Lalv 0x777ac |
| E | 0xab63fc | TBH 0xab6450, base 0xab6454 | L Lbqd 0x129208 · C Lakh 0x745f8 |
| E4 | 0xabb08c | TBB 0xabb0d0, base 0xabb0d4 | L Lbpd 0x1272dc · C Lajp 0x72df4 |
| D10 / E11 | 0xabf914 / 0xabfe6c | TBB, basi 0xabf956 / 0xabfeae | L Ldfn / Ldfo · C Lbqg / Lbqh |
| D27 / E21 | 0xabd5a8 / 0xab59c4 | TBB, basi 0xabd5ec / 0xab5a08 | L Lbqw / Lbpq · C Laku / Laju |

| ID | Caso LA | Helper | Vtable | Parser interno | Primo riferimento per APK |
|---|---|---|---|---|---|
| D1 | 0xabe2d2 | 0x54edb4 | — | — | — |
| D2 | 0xabe2ea | 0xabe660 | 0xc4e6c8 | 0xab7654 | L Lceo.f@0x15e814 · C Lyq.n@0x148d4c |
| D3 | 0xabe304 | 0xabe6c0 | 0xc4e7f8 | 0x914b84 | L Lbvd.r@0x13e058 |
| D4 | 0xabe31e | 0xabe720 | 0xc4e844 | 0xab883a | L Lcgl.onClick@0x168c20 |
| D5 | 0xabe338 | 0xabe780 | 0xc4e890 | 0xab8b50 | L Lbvd.c@0x13cbf8 · C Laai.b@0x54430 |
| D6 | 0xabe352 | 0xabe7a6 | 0xc4f684 | 0x505e50 | — |
| D7 | 0xabe36c | 0xabe7cc | 0xc4e928 | 0x54d24a | L launcher/AssistantLauncherActivity.dispatchTouchEvent@0x192fd8 |
| D8 | 0xabe386 | 0xabe7f2 | 0xc4e8dc | 0x54d24a | — |
| D9 | 0xabe3a0 | 0xabe852 | 0xc4e7ac | 0xab82e4 | L Lceo.f@0x15e814 · C Lyq.j@0x1487e0 |
| D10 | 0xabe3ba | 0xabe8b2 | 0xc4f768 | 0xabf914 | L Lalt.onClick@0xc84b4 |
| D11 | 0xabe3d4 | 0xabe912 | 0xc4e9c0 | 0xab9130 | L Lff.n@0x20e6a0 |
| D12 | 0xabe3ee | 0xabe938 | 0xc4e760 | 0x62a98c | — |
| D13 | 0xabe408 | 0xabe998 | 0xc4eaa4 | 0xab975c | L Lbvg.run@0x13e55c |
| D14 | 0xabe422 | 0xabe9be | 0xc4eaf0 | 0x5889cc | — |
| D15 | 0xabe43c | 0xabea1e | 0xc4eb3c | 0xab9c22 | L Lbvu.run@0x1410e8 |
| D16 | 0xabe456 | 0xabea44 | 0xc4ebd4 | 0x5889cc | — |
| D17 | 0xabe470 | 0xabea6a | 0xc4ec6c | 0x4e0d72 | — |
| D18 | 0xabe48a | 0xabea90 | 0xc4f6d0 | 0x505e50 | — |
| D19 | 0xabe4a4 | 0xabeaf0 | 0xc4ed04 | 0xaba0fe | C Lyo.run@0x147588 |
| D20 | 0xabe4be | 0xabeb50 | 0xc4ede8 | 0xaba6dc | C Laau.run@0x56664 |
| D21 | 0xabe4d6 | 0xabebb0 | 0xc4eecc | 0xabab32 | L Lbvd.i@0x13d538 · C Lyp.run@0x147a18 |
| D22 | 0xabe4ee | 0xabebd6 | 0xc4f71c | 0x54d24a | — |
| D23 | 0xabe506 | 0xabec36 | 0xc4f25c | 0xabc2a4 | L Lbus.k@0x138608 |
| D24 | 0xabe51e | 0xabec5c | 0xc4ee34 | 0x5889cc | — |
| D25 | 0xabe536 | 0xabecbc | 0xc4f340 | 0xabcec4 | — |
| D26 | 0xabe54e | 0xabece2 | 0xc4ec20 | 0x5889cc | — |
| D27 | 0xabe566 | 0xabed42 | 0xc4f5a0 | 0xabd5a8 | L Lbvu.run@0x1410e8 |
| D28 | 0xabe57e | 0xabed68 | 0xc4ee80 | 0x5889cc | — |
| D29 | 0xabe596 | 0xabed8e | 0xc4f5ec | 0x5889cc | — |
| E1 | 0xab6484 | 0x511922 | 0xc4f38c | 0x92fd32 | L Lbwv.d@0x143fa0 · C Lacd.d@0x5d6dc |
| E2 | 0xab649e | 0x51196e | 0xc4da38 | 0xab1ce4 | L Lceo.h@0x15efc4 |
| E3 | 0xab64b8 | 0x511336 | 0xc4da84 | 0x91577a | C Lyp.run@0x147a18 |
| E4 | 0xab64d2 | 0x5115ae | 0xc4effc | 0xabb08c | L Lbvd.e@0x13cebc · C Lyp.run@0x147a18 |
| E5 | 0xab64ec | 0x511948 | 0xc4db68 | 0xab240c | — |
| E6 | 0xab6506 | 0x511994 | 0xc4db1c | 0x6d0d5e | L Lceo.h@0x15efc4 |
| E7 | 0xab6520 | 0x5119e0 | 0xc4dbb4 | 0x5889cc | — |
| E8 | 0xab653a | 0x511508 | 0xc4dc4c | 0xab27dc | C Laad.&lt;init&gt;@0x52e74 |
| E9 | 0xab6554 | 0x511562 | 0xc4dd7c | 0x906c22 | — |
| E10 | 0xab656e | 0x511588 | 0xc4ddc8 | 0x9054ee | — |
| E11 | 0xab6588 | 0x5531dc | 0xc4f7b4 | 0xabfe6c | L Lceh.call@0x15cedc |
| E12 | 0xab65a2 | 0x511388 | 0xc4d9ec | 0x54d24a | — |
| E13 | 0xab65bc | 0x510f54 | 0xc4e10c | 0xab46e0 | L Lceo.h@0x15efc4 · C Lyp.run@0x147a18 |
| E14 | 0xab65d6 | 0x511a2c | 0xc4e1a4 | 0x62a98c | L Lceo.h@0x15efc4 |
| E15 | 0xab65f0 | 0x5113d4 | 0xc4e2d4 | 0x916e16 | L Lceo.h@0x15efc4 |
| E16 | 0xab6608 | 0x511290 | 0xc4dad0 | 0xab2148 | L Lceo.h@0x15efc4 · C Lyp.run@0x147a18 |
| E17 | 0xab6620 | 0x54edb4 | — | — | — |
| E18 | 0xab6636 | 0x511b18 | 0xc4dc98 | 0x5889cc | — |
| E19 | 0xab664e | 0x511454 | 0xc4e288 | 0xab4bec | — |
| E20 | 0xab6666 | 0x511cc8 | 0xc4de14 | 0xab3002 | L Lceo.h@0x15efc4 |
| E21 | 0xab667e | 0x513c8c | 0xc4e630 | 0xab59c4 | L Lbcb.c@0x103a20 |
| E22 | 0xab6696 | 0x511310 | 0xc4e158 | 0x4e0d72 | — |
| E23 | 0xab66ae | 0x511b3e | 0xc4dd30 | 0x5889cc | — |
| E24 | 0xab66c6 | 0x511a52 | 0xc4e1f0 | 0x5889cc | — |
| R1 | 0xabb0dc | 0x4e0e66 | — | — | — |
| R2 | 0xabb0f2 | 0x4e1438 | — | — | — |
| R3 | 0xabb11e | 0x51166a | 0xc4d954 | 0x98433c | L Lbsn.b@0x12e0ac |
| R4 | 0xabb136 | 0x511a78 | 0xc4dce4 | 0xab2b86 | — |
| R5 | 0xabb14e | 0x511af2 | 0xc4e320 | 0xab2b86 | — |
| R6 | 0xabb166 | 0x5115d4 | 0xc4e714 | 0x5889cc | — |
| R7 | 0xabb17e | 0x511c24 | 0xc4ed50 | 0xaba36e | L Lceo.h@0x15efc4 |
| R8 | 0xabb196 | 0x511acc | 0xc4e028 | 0xab2b86 | L Lceo.h@0x15efc4 |

### Controlli di coerenza e limiti

Sono stati controllati i tag e i primi salti delle 61 righe D, E e R, le catene verso le vtable dei 57 messaggi e i 18 sottotipi della sezione 7. Le due tabelle DEX principali coincidono sui numeri delle alternative. Gli scarti esterni col nativo sono D28, E17 ed E24. R2 compare nel Core e nel nativo. Il controllo riguarda strutture, non prove sul dispositivo.

Per una verifica successiva, i casi più discriminanti sono un aggiornamento E20 contenente la sola lista timer, un risultato E4.7.1 con due liste presenti ma vuote, e un E13.3 con due durate diverse. Un parser dovrebbe distinguere i tre casi e conservare i campi ignoti. Non è stato eseguito alcun test di consegna o modifica fisica.

### File esaminati e riferimenti

| File | SHA-256 |
|---|---|
| assistant-core.apk | `3986ae875d59c2f30a419524d6084f15b09bd050e6b7a980ebcbf48565a92e7c` |
| assistant-launcher.apk | `1e5b52f356ef7c078619dc369cccf704060aca484754cef454fa921598ed8c21` |
| mediashell.apk | `8ce279e52b7506baf204351b0b33b18724bf6849958d6442ff6f3b977fc07a40` |
| libassistant.so | `3ea4247230041adacb8500367a3987af9059cfca2d78763b19d2d77b2b0a7f18` |

Materiali dell’utente. Gli schemi Java sono ricavati dai RawMessageInfo dei due APK. I riferimenti ai tipi sono stati cercati in classes.dex e classes2.dex di entrambi. Gli offset citati nelle analisi puntano al rispettivo classes.dex. MediaShell è la fonte della libreria nativa e del trasporto già analizzato. Il censimento non copre ogni versione del firmware.

[Inventario iniziale](Friday-Censimento.md) · [Dossier originale](https://github.com/tommaso82/helios-ai/blob/3f808ae8aaefe8b076a257c9584318855d2e7e45/docs/RESEARCH-FRIDAY-HELIOS-DOSSIER-2026-12-12.md) · [Matrice CSV](Friday-Display.csv) · [Consolidamento di progetto al commit 2676cc7](https://github.com/tommaso82/helios-ai/blob/2676cc7c0d4616149d3e3ae7c817f134a5ae7461/docs/INTEGRATION-NATIVE-FINDINGS-2026-12-12.md#L71-L245).
