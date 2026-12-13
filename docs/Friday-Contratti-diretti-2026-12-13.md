# Friday sul Lenovo Smart Clock 2 · Contratti locali e limiti di accesso

13 dicembre 2026 · Helios 0.5.x · Analisi statica incrementale per il dispositivo esaminato

## Decisione

I cinque temi restano aperti a livello di prodotto. Sono però separabili in problemi verificabili. Il primo esperimento utile sulle funzioni temporali è osservare una pausa con ID noto, poi provare una singola estensione su un timer di prova. Il primo prerequisito comune è isolare la stabilità del canale eventi. Per un assistente che debba funzionare anche a servizi Google assenti, il motore temporale, il rendering e la riproduzione devono avere un percorso proprio. Le azioni D4 richiedono ancora i componenti stock, pur potendo evitare completamente il linguaggio naturale Google.

| Area | Cosa cambia con questa lettura | Cosa manca per Friday |
|---|---|---|
| Timer | Risolto il tipo nominale di D4.1. Individuati chiave, tipo, campi, unità e handler di ADD e RESET. Trovato il produttore degli snapshot | Autorizzazione ed effetto osservabile delle singole azioni. Collegamenti RPC dinamici incompleti |
| Cronometro | Flag specifico e ricerca obbligatoria di un oggetto preesistente | Creazione iniziale e recupero ID |
| Binder e UI | Due condizioni di null distinte, più una notifica sincrona possibile all'iscrizione | Ordine reale degli eventi e rapporto causale col client esterno |
| Display | Percorsi locali di selezione e configurazione separati dal protocollo di visualizzazione | Comando esterno consentito con persistenza e riscontro |
| Media | Separabili avvio di un'app Cast, caricamento di un contenuto e comando su sessione esistente | Accesso da UID ordinario, compatibilità del receiver e avvio da inattivo |
| Follow-up | Decisioni di riapertura, eventi vocali e trattamento acustico sono livelli distinti | Algoritmo effettivo di riconoscimento del destinatario e parametri attivi |

### Convenzioni e provenienza

- **S** evidenza statica nei file della build, con distinzione fra chiamata diretta, slot virtuale candidato e interpretazione dei dati. **P** risultato già riportato dal progetto, incluse osservazioni hardware storiche. **I** inferenza o proposta. **H** verifica futura sul clock. Nessuna nuova prova fisica, richiesta Binder, registrazione microfono, modifica del firmware o del codice applicativo.
- **LA** = `libassistant.so`, **LC** = `libcast_shell_android.so`. ELF ARMv7 little endian. Numeri esadecimali nativi come VA di link, senza base ASLR. Nei puntatori a codice Thumb il bit basso vale 1. Le vtable sono indicate alla base del gruppo, salvo indicazione di address point. Gli offset di oggetto sono in byte e non sono numeri protobuf.
- **L**, **C**, **M** = DEX principale di Launcher, Core e MediaShell. Notazione `metodo@code_item +delta` con delta in byte dall'inizio delle istruzioni. **D** = campo DisplayRequest, **E** = campo dell'evento, **tx** = numero Binder. LEN è wire type 2, VAR wire type 0. I nomi descrittivi dei campi sono ricostruzioni, i nomi di tipo e le chiavi fra apici di codice sono letterali ove indicato.
- Riferimenti a versione fissata del [lavoro precedente su trasporto, timer e test sintetici](https://github.com/tommaso82/helios-ai/blob/05b9add5a6bdf0846696c81f97fd0382bf967974/docs/INTEGRATION-NATIVE-FINDINGS-2026-12-12.md#L71-L245), al [censimento display](https://github.com/tommaso82/helios-ai/blob/05b9add5a6bdf0846696c81f97fd0382bf967974/docs/Friday-Display.md) e agli [incidenti storici](https://github.com/tommaso82/helios-ai/blob/05b9add5a6bdf0846696c81f97fd0382bf967974/docs/NATIVE-BRIDGE-RESEARCH.md#L86-L91). Le deduzioni sotto integrano il dossier precedente. Un test sintetico del wire non esercita il dispatcher stock.

## 1. Azioni strutturate e confine Android

### 1.1 Percorso e accesso

**P/S** Il launcher ha un produttore reale di D4. `Lcgl.onClick@168c20` passa da `Lbuu.a@138e74` e costruisce `scheduler.SET`. Imposta il discriminante 4 a `+212`, aggiunge header a `+220`, serializza a `+230` e invia a `+238`. Questo prova un uso stock dell'involucro. Il relativo editor può sostituire sveglie e non è un test innocuo.

```text
Launcher Lbmv.e → Core tx5 → C Lyq.k@148a08 → MediaShell G12 → JNI
LC 1e5e700 → 1e5e7ac [case 4] → 1e5e7c6 confronto opal.UPDATE_DISPLAY_SETTINGS
  nome diverso → 1e5e86c → 1e45564 copia → 1e5ebf8 → 1e5efce
  selezione per stato → 1e5f00c [oggetto +20, slot +110] oppure 1e5f054 [+28, slot 0]
  ... trasporto e accodamento dipendenti dall'istanza ...
LA delegate → 50d03c → 6df000 → 50d058 → 6df018 → 50d060 → 6df15c
  50d0c0 → ExecuteAction → ActionProcessor → modulo specifico
```

**S** tx5 è il trasporto. D5 è una query testuale esclusa dal progetto. Il ramo diverso da `opal.UPDATE_DISPLAY_SETTINGS` prosegue a questo stadio, restano possibili controlli a valle. L'azione locale usa `ExecuteAction`. La classe del messaggio contenuto da sola non determina il metodo di dispatch. L'unico ingresso da considerare è il normale servizio accessibile all'app. I riferimenti nativi e i nomi RPC sono evidenze del cammino interno.

### 1.2 Nuova risoluzione di ImplicitWeakMessage

**S** LA `abe240` legge tag `22` a `abe320`, `abe720` costruisce il caso 4. `abe6fe → ab883a`, tag `0a` a `ab886a`, `ab8894 → ab8754`, poi `ab889e → ba13b0`. Il punto dirimente è il valore del default. `ab8764..ab876a` usa il literal `ab87c0` con ADD a `ab8766`. Seguendo GOT, puntatore al default e primo word dell'istanza si ottiene la catena seguente.

| Oggetto | Catena delle celle nella build | Base vtable | Parser |
|---|---|---|---|
| `assistant.api.ClientOp` | `c66c20 → c74cec → c74cc8 → c51414` | `c5140c` | `add4a4` |
| `ClientOp_Args` | `c64498 → c74cc4 → c74ca8 → c513c8` | `c513c0` | `914b84` |
| `assistant.api.ProtobufMapEntry` | `c64f94 → c78ad4 → c78abc → c579c0` | `c579b8` | `b49762` |
| `assistant.api.Protobuf` | `c611a0 → c78ab8 → c78aa0 → c57974` | `c5796c` | `4e0d72` |

**S** Per D4.1 i tre riferimenti sono relocazioni `R_ARM_RELATIVE` tipo 23, simbolo 0. L'RTTI `c5144c` rimanda a `4a41eb`, `N9assistant3api8ClientOpE`. Con tale default `cbz r5` a `ab876e` lascia eseguire lo slot `+10` della vtable, `c51424 = add7af → add7ae → add760`. Il costruttore installa la stessa vtable tramite `c67134`. `ab87b8` salva il risultato a `+10`. L'allocazione generica a `ab8780` rimane possibile con default nullo. Questa è una risoluzione positiva nel file collegato, senza aver letto memoria del processo.

**S** `add4fa → 4e0e66` legge il nome, `add508..add50e → add2f8` risolve Args a `add30a`. `914ba0` tratta le entry ripetute. `b497e4` legge la chiave e `b497d2 → b46a44` risolve il valore a `b46a56`. `4e0db4/4e0ddc` riconoscono i due tag LEN. Riscontro indipendente nei tipi DEX.

```text
DisplayRequest.1 LEN  bytes di Lcyv { .1 VAR int64 request_id }
DisplayRequest.4 LEN  ExecuteLocalActionRequest
  .1 LEN  ClientOp (Lbib)
    .1 LEN  nome azione
    .2 LEN  Args (Lbia)
      .1 LEN ripetuto  entry (Lbin)
        .1 LEN  chiave
        .2 LEN  Protobuf (Lbim)
          .1 LEN  nome completo di tipo
          .2 LEN  bytes serializzati del messaggio argomento
```

**S** L’intestazione è esterna al oneof. In L `Lcgl.onClick +17c` ottiene il contatore, `+184 → Lcyv.c@1b9bfc +28` assegna l’int64, `+18c` serializza e `+220` scrive `Lbrx.d`. Anche il TimedProtocol di Friday usa questa forma. In C `Lalw.a +428/+444` passa i bytes a `Lyq.k` che prepara il wrapper, lo scrive a `+1cc` e chiama tx12 a `+1d6/+1da`, con lettura dell’eccezione a `+1e0`.

**S** Sottoinsieme rilevante. `8862c8` ricava il nome di tipo a `8862e8`, cerca a `8862f6` e deserializza a `886310 → ba06fa` solo su successo. L'oggetto argomenti costruito dal delegate ha slot `c14470 → 6dee8c → 6deea8`. Richiede entrambi i bit dell'entry, confronta chiave a `6deeda` e tipo a `6deef2`, copia bytes a `6def0e`. Nessuna base per aggiungere un prefisso URL al tipo. Conservare l'header di correlazione già usato da Friday.

### 1.3 RPC residui

**P** LC `1ca2cbe → 1cac230`, slot `+cc → 141af1c` legge `this+a0` e il risultato finisce in `client+490` a `1ca2ce2`. Separatamente `38666c0 → 1cc70d0` prepara `/assistant.api.DisplayService/OnDisplayRequest` a `1cc7106..1cc710a` (VA `454911`). Resta da attribuire la scrittura di `+a0` all'istanza effettiva.

**S nuova** Sul server LA `55cb44 → 55d220 → 55d650`, `55d704 → 55da20 → 55fbe2 → 55fc14`. Wrapper nel gruppo a `+28`, riferimenti a `+4/+8`. Costruzione `55fc68`, `55fc6c → 709154` registra `OnDisplayRequest` (`7091a2`, stringa `1997d9`, chiamata `7091b4 → 4ffdf8`). `55fc74..7a` installa tabella derivata tramite `c5fd3c → c05e74`, `55fc7e → 52d7e4` tratta indice zero. Collegamento del servizio `55fc58 → 98e174`. Lato delegate `4cab86 → 510f00 → 50b484` a `510f3a`, salvataggio a `+d70` fra `4cab8c..94`. `50b49e` risolve `c5f1d0 → c03268`, `50b4b2..b4` installa `c03270` il cui primo slot vale `50cbd9`.

**I/H** Sono identificati registrazione e destinatario candidato. Mancano identità effettiva del client LC, consegna dalla coda asincrona al delegate LA e ritorno al chiamante Android. Il servizio separato `/assistant.api.AlarmTimerService/CreateTimer` (`LC 4c5718`, riferimenti `1cc1798/1ccd27a`, LA `5aceb4`) usa un'altra struttura, con .1 stringa candidata ID, .2 durata positiva obbligatoria, .3 seconda stringa. Il nome RPC non dimostra un endpoint accessibile da Friday. Nessuna dipendenza da una chiamata RPC diretta nella proposta.

## 2. Timer e cronometro

**P** `AssistantCoreService` esportato, `IAssistantUiClient` tx5 (`Lbmv.e@11eb74`, byte array). Il progetto ha precedenti di bind ordinario e richieste timed. L'accesso a D23 non concede automaticamente tutte le azioni D4. Vanno distinti bind riuscito, scrittura sul trasporto, risultato correlato e modifica dell'oggetto.

### 2.1 Dizionario D4 verificabile

| ClientOp | Chiave | Tipo esatto dei bytes | Campi rilevanti |
|---|---|---|---|
| `timer.CREATE_TIMER` | `timer_params` | `assistant.api.params.TimerParams` | .1 LEN ripetuto Timer |
| `timer.ADD_TIME_TO_TIMER` | `timer_add_time_to_timer_args` | `assistant.api.client_op.TimerAddTimeToTimerArgs` | .1 LEN ID, .2 VAR delta in secondi |
| `timer.RESET_TIMER` | `timer_reset_timer_args` | `assistant.api.client_op.TimerResetTimerArgs` | .1 LEN ID |
| `timer.MUTATE_TIMER` | `mutate_timer_args` | `assistant.api.client_op.MutateTimerArgs` | Parziale, vedere sotto |
| `stopwatch.START_STOPWATCH`, `stopwatch.PAUSE_STOPWATCH`, `stopwatch.RESET_STOPWATCH` | `stopwatch_args` | `assistant.api.params.StopwatchArgs` | .1 LEN ID già noto, altri campi sotto |

**S** Il dizionario attesta la forma accettata dai moduli locali. La semantica dei tempi deriva dai consumatori. Mancano ancora prove di raggiungibilità dal client terzo.

### 2.2 Creazione

**P/S** `5c695e → 510944 → ad182c`, tipo da `ad1d34` (VA `19246e`). Lookup `5c697a → 8862c8`, confronto `5c698a..98`, puntatore a membro `c6101c = 5c6d79`. Wrapper `5c69c2 → 5c7a5c`, `5c69cc → 5c7ae4`, action `5c69d0 → 8863ec`. Chiamata nominale nell'activity `5f08de..e4 → 8864ca → 4edf0e`. Slot `c0d364 → 5c7bc6 → 5c7c82 → 5c7c90 → 5c7ca0`, invocazione membro a `5c7cd6 → 5c6d78`. L'argomento è distinto da CreateTimerRequest.

```text
TimerParams   parser ad1964
 .1 LEN repeated Timer   .2 VAR bool   .3 VAR word   .4 LEN repeated   .5 LEN
Timer         parser ad21a4, vtable c50a4c
 .1 LEN id             +10
 .2 VAR stato          +38     1 in esecuzione, 2 in pausa nei producer osservati
 .3 VAR int64 durata   +30     ms
 .4 VAR int64 residuo  +40     ms                  ┐ oneof, case +48
 .5 VAR int64 scadenza +40     ms da epoca Unix    ┘
 .6 LEN stringa        +14     probabile etichetta
```

**S** `5c6dc6..ee` itera .1. `5c7034` esige maschera `81` e discriminante 4 o 5. La presenza dei campi non garantisce validità dell'ID. Il ramo non valido a `5c6e2a..5a` può avanzare, quindi non assumere atomicità. Nel ramo valido `5c6ebe..e2` divide .3 per 1000, passa le due stringhe e il quoziente allo slot `+2c`. Il valore della scadenza non è usato in quella chiamata. `5d10f0 → bc6d4c` converte il clock, sottraendo 11644473600000000 e dividendo per 1000 nel caso ordinario. `5d1116..20` moltiplica i secondi per 1000, `5d115c → 5ddd2a → 5d76e6` genera stato 1 e .5. Precisione utile del ramo in secondi interi. Nessun massimo di prodotto deducibile dalla sola aritmetica.

**I/H** Candidato prudente per un singolo timer in marcia con ID di test univoco conforme agli ID stock, durata positiva multipla di 1000 ms, .5 coerente con ora del clock più durata, .4 assente. Esempio dimensionale per due minuti, .3 = 120000 e .5 = adesso in ms + 120000. Verificare regole di generazione e conservazione dell'ID, collisioni, eventuale stato richiesto e visibilità. La presenza del caso 4 nel validatore non prova che si possa creare in pausa.

### 2.3 Estensione, nuova prova dai gestori

**S** Stringhe `216416` e `216466` lette a `5c668a` e `5c66a0`. `5c6698 → 5c6bb2 → 5c9ae0`, GOT `c61084`, tabella `c0d710`. Nome `5c9ca0 → 1efe69`, parser `5c9b72`, writer `5c9c38`. Tag `0a` a `5c9bba`, tag `10` a `5c9be2`, lettura su 64 bit `4e1438`, memorizzata a `+18` a `5c9bec`. Lookup `5c66ae → 8862c8`.

**S** Wrapper `5c66d2`, tabella `c0d298`, slot `c0d2b8 → 5c76ce`. ID a `+20` del wrapper, word bassa del delta a `+28`. `5c76e2` invoca slot `+38`, nella tabella manager `c0dac8 → 5d18b8`. Richiede delta positivo, ricerca ID e tipo interno 2 (`5d1900`). `5d1906..0e` moltiplica per 1000. **Il delta è in secondi**, ad esempio 30 per mezzo minuto. Il consumatore opera a 32 bit anche se il parser legge 64 bit.

| Ramo ordinario | Lettura manager e calcolo | Messaggio generato |
|---|---|---|
| In marcia | `5d198c..5d19b4` aggiorna scadenza `+68` e durata `+70` di delta × 1000 | `5d1a12 → 5ddd2a`, stato 1 |
| In pausa | `5d19b6..5d19ce` conserva durata `+70` e aumenta residuo `+78` | `5d1a2c → 5dddba`, stato 2 |

**I/H** Confrontare separatamente i due casi. Non generalizzare al ramo speciale precedente associato allo squillo. Evitare estensioni su timer scaduti. La callback dopo la chiamata non dimostra persistenza.

### 2.4 Reset e mutazione

**S** `216441/21649b` a `5c67d4/5c67ea`. `5c67e2 → 5c6be6 → 5ca338`, GOT `c61090`, vtable `c0d7f4`, getter `5ca3c4 → 198b91`, parser `5889cc` con tag `0a`. `5c67f8 → 8862c8`, wrapper `5c681c`, tabella `c0d2e0`, slot `c0d300 → 5c783a`. ID a `+18`, `5c784c` invoca slot `+3c`, `c0dacc → 5d1e08`. Durata a `+70` letta vicino a `5d1e4e`, somma con ora corrente a `5d1ebc..c4`, stato 1, `5d1ed6 → 5ddd2a`. ADD e RESET proseguono verso `4e1f70`.

**I/H** Un reset successivo a un'estensione in marcia potrebbe quindi ripartire dalla durata aumentata. Dopo estensione in pausa potrebbe ripartire dalla durata precedente. Verificare che gli aggiornamenti prodotti siano stati effettivamente riassorbiti dal manager prima di confrontare.

**S parziale** `timer.MUTATE_TIMER`, chiave a `5c68de`, lookup a `5c68ec`, tabella `c0d75c`, getter `5ca19c → 163c65`, parser `5c9e68`. .1 LEN, .2 VAR64, .3 enum validato da `54b86c`, .4 e .5 VAR64, .6 LEN. `5c690a` seleziona `5c6c08`, cerca contesto a `5c6c3c` e ha un invio virtuale `+70` a `5c6cf8`. Rami diagnostici `5c6d00/12/30`. Semantica dei campi e contesto insufficienti per proporre un comando generico.

### 2.5 Snapshot ed eventi, nuovo collegamento del residuo

**P/S** Pausa `5d12b4` verifica tipo 2 e stato 1, `5d1312` legge il tempo, `5d136e..76` calcola scadenza meno ora, `5d138a → 5dddba → 5c756c` genera stato 2 e case 4. Ripresa `5d1630` verifica stato 2, `5d1686` legge residuo, `5d16d8..dc` aggiunge ora, `5d16f8 → 5ddd2a` genera case 5.

**S nuova** Il ramo di elenco D23 op 1, risposta E4.7.1, usa `5101a0 → 51082c` per le sveglie e `5101ae → 5108d0` per i timer. Anche l'aggiornamento E20 converge sulle stesse routine. `50c314 → 511cc8`, `50c318 → 511cee → 51082c` e `50c3c8 → 511cc8`, `50c3cc → 511d14 → 5108d0`. Serializzazione `50c3e0 → ba0be0`, invio indiretto `50c3ec`.

**S** `5108d0` usa `this+238`, virtuale `+10` a `5108e0`, temporaneo TimerParams da `510944`, parsing `510900 → ba06fa` dai dati a `+18`. `510910..12` legge il repeated .1, `51091e..2e → 511bf0` aggiunge l'elemento e `ad2630` trasferisce Timer (RTTI `4a362d`). `ad26ac → 5209e8`, `ad26b0..c6` trasferiscono anche il oneof. DEX `Lbhm@110000` corrisponde per .1 string, .2 enum, .3 int64, .4/.5 oneof int64, .6 e .10 string.

**S** Il percorso completo di lettura del singolo elemento è `E4.7.1.2.1` (ramo timer di Lbpa, poi repeated .1 di Lbhn). In D23 le operazioni già usate da Friday sono .1 per elenco, .7 per il cambio di stato timer con ID e booleano e .2 per rimozione con ramo timer. Distinguere il timer serializzato dall’identificativo usato nel comando di cambio stato.

**I forte** Nessuna conversione di scala individuata in questo passaggio. Per snapshot in pausa `alternateTimeMs` è quindi un ottimo candidato al residuo in ms. **H** Due letture in pausa separate di qualche secondo devono dare .4 stabile e .5 assente. Dopo ripresa .5 meno il tempo sul clock deve approssimare il residuo precedente. Conservare traccia delle presenze dei campi, incluso il caso di zero esplicito.

**P/S** Risultato semplice `50ca98 → 50c0f6 → ab5fe0`, selettore `5115ae`, `50cab2..c8` copia correlazione, `50cad2..dc` scrive scalare, `50cae2..f2` inoltra. Parser `abb08c` riconosce E4.1 LEN e E4.2 VAR. Un ID di richiesta non è l'ID del timer. L'ack non sostituisce D23 prima/dopo.

### 2.6 Cronometro, nuovo vincolo di esistenza

**S** `5c5e0c → 5c5c80` consulta `Productivity__enable_on_device_stopwatch` (`c0d1d4 → 1ca4b9`) a `5c5c96`, inverte il booleano a `5c5c9c`. Il ramo `5c5e12 → 5c5eea` porta al messaggio `Stopwatch is disabled`. Il valore sul dispositivo è sconosciuto. `5c5e18 → 5c6018 → 93d378` risolve `c6576c → c36be0`, getter `93d700 → 1cce93`. `5c5e20` legge `stopwatch_args` (VA `3d1786`), `5c5e30 → 8862c8`, `5c5e38..42` esige bit 0 di presenza, errore `5c5e90`.

**S** Parser `93d4aa` con .1 stringa ID (`93d4f8/93d554`), .2 LEN (`93d53c → 93d304`), .3 VAR64 (`93d520/26`). Il default .2 è `c65768 → c709d0 → c70990 → c36c80`, RTTI `assistant.api.params.Stopwatch`, parser `93da18`. Quest'ultimo accetta .1 LEN, .2 VAR enum, .3 e .4 VAR64, .5 LEN ripetuto. I tre wrapper analizzati estraggono l'ID. Non si può dedurre che inserire .2 crei l'oggetto.

| Azione | Nome VA e confronto | Slot wrapper → handler | Slot manager → funzione |
|---|---|---|---|
| START | `3d1795`, `5c5e46` | `c0d1fc → 5c60ee`, `5c6100` | `+40`, `c0dad0 → 5d2084` |
| PAUSE | `3d17af`, `5c5eac` | `c0d220 → 5c6188`, `5c619a` | `+44`, `c0dad4 → 5d2348` |
| RESET | `3d17c9`, `5c5f36` | `c0d244 → 5c6210`, `5c6222` | `+48`, `c0dad8 → 5d24d8` |

**S** START cerca per ID nella struttura `manager+a8` a `5d2098..a0 → 5d104c`. Se assente `5d20a8 → 5d2154` e diagnostica `5d2168`. Se stato 1 rifiuta a `5d20b2`. Altrimenti memorizza ora a `+38` e stato 1 a `+48` (`5d20ca..d0`). PAUSE ripete lookup a `5d2364`, richiede stato 1, imposta 2 e aggiorna `+40` con accumulato + ora − partenza (`5d2394..5d23b4`). RESET cerca a `5d24f4`, azzera `+38` e `+40`, imposta 2 a `5d250e..16`. Questi sono offset interni dell'oggetto gestito.

**Decisione** START realizza avvio/ripresa di un oggetto presente. Restano aperti popolamento di `+a8`, ID e canale di lettura. Non inventare un ID. Se non emerge una sorgente stock autorizzata, un cronometro autonomo è la soluzione più semplice.

## 3. Stabilità Binder e crash della UI originale

### 3.1 Tre meccanismi di notifica da tenere separati

**P/S** In MediaShell `AssistantCallbackDispatcher@43e4e8` conserva una CopyOnWriteArrayList. `registerCallback@43e660` aggiunge a `+8`, chiama `linkToDeath` a `+22`, rimuove a `+3a` in caso di eccezione. Anche il cammino di rollback può raggiungere il log a `+40`. Il messaggio di registrazione da solo è un riscontro debole. `binderDied@43e184 +10` rimuove quel callback. `notifyCallbacks@43e510 +4/+24` acquisisce iteratore e invoca `accept`. L'iterazione già iniziata può consegnare ancora un evento. `onAssistantDisplayEvent@43e564` usa il dispatcher. Nessuna deduplicazione vista nel metodo o unregister equivalente nell'interfaccia Assistant esaminata. Le transazioni callback 1–9 e 11 sono oneway, 10 è getApiVersion sincrono, valore 1 nel client Core stock.

**S nuova** Il contratto UI del Core ha una politica diversa. `Lalw.a@77b34` con packed switch `+1a`, payload `+49c`. C19 a `+114` legge il binder e `+146` chiama `Lalw.b@7808c`. Log `registerCallbackWithClientOps` a `+28`. Il metodo può postare lavoro a `+46` e produrre aggiornamenti iniziali `Lalx.g` a `+68`, `f` a `+12a/+160` e `h` a `+20c/+23a`. Nel ramo `attachCallback` di `Lgv.run@11662c`, `+6d8` notifica uno stato, `+6ee` collega la morte, `+6f4..700` recupera e sgancia il precedente riferimento tramite `Lbhj.c@bce10 +12 unlinkToDeath`, `+706` sostituisce `Lzj.e`. Si vede un singolo riferimento corrente per questo gestore. Non estendere tale proprietà alla lista M o a tutti i callback di Core.

**S** C13, già classificato genericamente nella famiglia UI, è un `CoreRequest`. `Lalw.a +22a` legge binder, `+25a` byte array e `+262..26e` Bundle. `+28a` deserializza `Lama` (oneof .1–.8, tipi Lami, Lamh, Lamk, Lamn, Lamf, Lame, Lamg, Lamj). `+296..2ae` richiede corrispondenza con il binder corrente `Lzj.e`. `+2b4..2c2` posta il lavoro, altrimenti `+2e6` segnala client non registrato. `Lgv.run +594..620` passa per `CoreRequestHandlerRepository` e `Lyi.d`. Nessuna prova che C13 accetti un DisplayEvent o renda una scheda. Usare il percorso ordinario C5 per le richieste documentate. Evitare di occupare il ruolo UI stock.

**S** Il terzo meccanismo è locale al launcher. `AlarmRingerManager.a@195364 +4 → Lbus.a@137a88` aggiunge il listener a `+4` ed esamina lo stato già presente. Può invocare immediatamente `o` a `+12` nella stessa chiamata. Altri rami notificano `q/p/r` a `+22/+32/+3c`. Una UI in avvio può quindi ricevere lo stato della sveglia anche senza una nuova notifica IPC in quel momento.

### 3.2 Due percorsi compatibili con le eccezioni storiche

**P** Incidenti del 12 dicembre. Alle 01:45:00 e 01:58:58 errore su getChildCount. Alle 01:58:32 errore su bwa.d durante avvio di AssistantLauncherActivity. Nel progetto sono riportate ripartenze del processo. La prima eccezione precede la prova della sveglia successiva. Le due condizioni di controllo con Probe arrestata o in primo piano senza callback non hanno mostrato la stessa anomalia nelle prove riportate. Campione insufficiente per dedurre causalità.

| Pista | Percorso DEX L | Condizione che spiega lo stack |
|---|---|---|
| Contenitore assente | `ClockFaceHandler.v@18fba8 +ba → ViewManager.F@18c4a0 +0 → G@18c508 +0/+4` | G legge `c` e invoca getChildCount prima del controllo successivo a `+22`. Un holder nullo basta a spiegare l'eccezione |
| Ultimo elemento assente | `AlarmRingerManager.o@195458 +22` consulta F, nel ramo a `+b2 → A@18c838 → B@18c854 +a4 → l@18c6ac +0 → n@18c708` | `n +4/+c/+10` chiama getChildAt(count − 1), `+18/+1c` restituisce il risultato del cast. `l +8` legge `Lbwa.d`. Un holder presente ma vuoto è una spiegazione sufficiente del secondo null |

**S/I** `ViewManager.a@18cc58 +28/+5a` assegna contesto e holder. `b@18ccd8 +2/+6` li azzera, poi `+12` rimuove un listener e `+1c` pulisce la coda del relativo Handler. Un aggiornamento esterno al suo Handler, un replay durante inizializzazione o una transizione tra viste possono quindi trovare stati differenti. Non è dimostrata simultaneità fra thread, né che un callback M causi l'ordine osservato. Anche `B +d6` usa `l`. Un errore del parser Friday e una NullPointerException della UI restano incidenti distinti.

### 3.3 Test discriminante prima delle scritture

**P** Nel ramo analizzato, `:timed` usa coda da 16 con massimo 262144 byte per elemento e lettura correlata. Il timeout di 3,5 s parte dopo il ritorno della chiamata sincrona. Unbind e conclusione del processo non certificano la rimozione già completata lato M.

**H** Mantenere densità stock e nessuna sveglia importante imminente. Prima confrontare UI stock senza Friday, poi sola connessione al servizio, poi un solo listener M con UI stock davanti e nessuna scrittura, infine la stessa condizione con una lettura D23. Ripetere dopo ritorno alla home, cambiando una sola variabile. Nessuna registrazione come UI Core sostitutiva. Rilevare tempi monotoni di bind, prima/ultima notifica, invio, ritorno, ack, unbind e cambi PID. Registrare solo codici, lunghezze e conteggi. Un evento spontaneo può essere un replay e due snapshot identici non provano duplicazione.

**Criterio** A eccezione, riavvio, timeout, ack ambiguo o stato incoerente interrompere le mutazioni e conservare la sequenza. Non ritentare automaticamente CREATE o ADD. Il solo esito positivo di queste letture non certifica sveglie incustodite. Un eventuale test in squillo va isolato e presidiato.

## 4. Quadranti, luce notturna e schede

### 4.1 Selezione e persistenza del quadrante

**S nuova** `Lbts.onClick@133bac +b0/+150` e `Lbtw.onDestroyView@1346f0 +b2` sono punti d'uso del selettore del launcher. `Lchu.h@171da8` confronta l'enum corrente (`+10/+14/+24`), copia il messaggio, scrive `Ldei.m` in `Ldeh.b` (`+60/+64`), aggiorna la presenza e pubblica su `Lchu.c` a `+84`. Schema `Ldeh@1d0fc4` con .1 enum e .2 map (descrittore `Ldeg.a`). `Lchs.a@170088 +186/+18e/+196/+19a` serializza in bytes e Base64, scrive `shPref_clockFaceSettings`. `Lchu.<init>@170914 +162/+28e` legge e fonde queste impostazioni. Esiste anche `shPref_clockFaceIdx` a `+5de`. La sola chiave legacy è una descrizione incompleta del modello attuale.

| Ldei, inizializzatore `1d1220` | | |
|---|---|---|
| 0 DIGITAL | 4 FLIP | 8 ABSTRACT_CLOCK |
| 1 MOVING_DIGITS | 5 WORD | 9 MONO |
| 2 WEATHER | 6 DIGITAL_ANALOG | 10 FEATURED_PHOTO |
| 3 ANALOG | 7 RAINBOW | 11 PERSONAL_PHOTO |

**I/H** Valori interni candidati alla visualizzazione. La selezione è filtrata dal launcher (`ClockFaceManager@188e04`). Le preferenze appartengono al launcher. Nessun setter esportato verificato per questi valori. `launch_quartz_action` torna al launcher. Per provare un setter occorrerebbe osservare il quadrante scelto e la sua permanenza dopo uscita e rientro, distinguendo la disponibilità dei modelli foto.

### 4.2 Modalità scura, soglie e isteresi

**S nuova** `Ldee.<clinit>@1d0cd4` assegna LIGHT=0, DARK=1, LOW_LIGHT=2. `Lchu.<init>@170914` associa `k` a `shPref_clockMode` (+798..7bc), `m` a `shPref_minimumBrightnessLevel` (+7c2..7de), `n` a `shPref_lowLightSetting` (+802..81e). `Lchs.a +1f0/+492` contiene le chiavi di modo e bassa luce. `ClockFaceHandler.v@18fba8 +18/+2c` consulta `k/n`. Il percorso di cambio automatico usa `Lbsq.a@12f354 +37a..498` e `Lchu.e@171898`.

Chiamando x il Double osservato e g la funzione `BrightnessModeManager.g@188c70`, il ramo `+1c..46` restituisce la soglia più 5 se `m=2` e `n≠0`, altrimenti la soglia invariata. Un input negativo salta le transizioni. Il literal 15 è a `Lbsq.a +a`, 80 a `+3aa`, 10 a `+408`, 70 a `+47a`.

| Modo corrente | Prima condizione | Seconda, se la prima è falsa | Invii a Lchu.e |
|---|---|---|---|
| LOW_LIGHT | x > g(80) → LIGHT | x > g(15) → DARK | `+3cc/+3f0` |
| DARK | x < g(10) → LOW_LIGHT | x > g(80) → LIGHT | `+42a/+44e` |
| LIGHT, ramo residuo | x < g(10) → LOW_LIGHT | x < g(70) → DARK | `+472/+498` |

**S** In assenza di transizione il modo resta invariato. Le disuguaglianze sono strette. L'isteresi 10/15 e 70/80 limita l'oscillazione. Unità fisica del Double da verificare. Non attribuire automaticamente lux o percentuale.

**S** `Lbsq.a +4ce` switch sul modo (payload `+790`, target relativi in code unit 10, 4, 4). LIGHT va a `+4e2` con false, DARK e LOW_LIGHT a `+4d6` con true. `Lbvd.q@13dfcc +16/+1c/+20` invia booleano C20. In C `Lalw.a@77b34 +b0/+e8/+f2/+104` legge il valore, logga `setIsInDarkMode`, assegna `SilentRebootService.e` e pianifica un Runnable. La direzione osservata è **cambio UI → notifica a Core**. C20 non è un candidato per forzare il tema. Le operazioni di luminosità C14/C15 non provano controllo del tema.

### 4.3 Rendering, struttura effettiva

**P/S** E16 `ExecuteClientOpEvent` (LA `ab6608`, parser `ab2148`) arriva al launcher, `Lbpf` con .1 stringa, .2 Lbii, .3 Lbik. Lo schema LA riconosce anche .4. D21 `CompleteExecutionRequest` (`Lbqf` .1 stringa, .2 Lbic) è una risposta. `Lceo.f@15e814` registra capacità. `Lceo.h@15efc4 +bf4/+c08/+c1c` confronta `ui.SHOW_DIALOG_PROGRESSION`, `ui.SHOW_RENDERED_CARD`, `ui.SHOW_IMAGES`. `+c6a/+c76/+c82` istanziano Lbxx, Lcgh e Lcen, `+c90` interroga `ck`, `+ca0` passa a `ViewManager.A`. Errori per operazione ignota e proto non valido a `+c58/+cd2`.

- **S nuova** `Lcgh.ck@167914 +36/+5a/+62` cerca `show_images_args`, deserializza Lbke. .1 ripetuto Lbka con .1 Lbgh, .3 Lbjx, .10 Lbjz, .12 Lbjy.
- **S nuova** `Lcen.ck@15e1d4 +34/+58/+60` cerca `show_rendered_html_card_args` etichettato qui secondo il literal del parser. Lbkf .1 bytes porta un altro protobuf. `Lcen.h@15e328 +2c/+30/+78/+88` risolve Lcwh .1 Ldgn. `Ldgp.<clinit>@1d6440 +18/+20/+26/+2e` registra su Ldgn l'estensione **119417111** di tipo Ldgp. Ldgp .1 ripetuto Lcsd, .3 ripetuto Ldfi, .5 ripetuto Lcsh. Ldfi .4 enum, .5 stringa, .9 Lcsf. `Lcen.h +2de/+2e6/+2ee` converte l'HTML costruito in Base64 e usa WebView.loadData. Gestisce errori di costruzione e parsing a `+324/+3ce`.

**Decisione** Il formato di presentazione è strutturato. Il percorso grafico condivide ViewManager.A con la UI di squillo. Nessun ingresso Android legittimo confermato per pubblicare E16 in quella UI. D4, C13 e D21 non sono sostituti dimostrati. Per le schede di Friday usare una superficie propria, tenendo separato il ritorno al quadrante stock.

## 5. Musica, radio e Cast

### 5.1 Avvio locale del receiver

**P/S** I servizi `CastManagerService` e `RemoteControlManagerService` risultano esportati in M con permessi rispettivi `com.google.android.apps.cast.manager.CAST_MANAGER` e `com.google.android.apps.cast.manager.REMOTE_CONTROL_MANAGER`, dichiarati senza livello privilegiato esplicito nel manifest esaminato. Richiedere solo quello necessario. Il bind K è riportato nel progetto, la capacità di ciascuna azione è da misurare con l'UID effettivo. `CastManagerService.onBind@30d068` se privo del binder inizializza il browser a `+38`, crea il manager a `+42`, costruisce l'implementazione a `+4a` e restituisce il binder a `+72`. Anche l'inizializzazione può alterare i tempi della prima lettura.

```text
K21 launchApp(String) → boolean
M Proxy 300b3c → ICastManagerImpl 30d540 → NativeCastManager 30ddf0
→ NativeCastManagerJni 30db24 → classes2.dex GEN_JNI 2837fc
LC Java_J_N_MPe4ifgG 1d7a17e → 1d7be28 → 1d7be32 → 1d7c8f8
```

**S nuova** Il messenger costruisce un oggetto con `appId` (GOT `3a3f098 → 904c75`, `1d7c93a..95a`) e `silentLaunch` (`3a3f0b0 → 904f21`, costante 1 a `1d7c960`, inserimento `1d7c96c..972`). `1d7c98c..98e` identifica `LaunchApp` in `cast_manager_messenger.cc`. Il wrapper attende un risultato a `1d7be4c → 1d7bd70` e `1d7be58..64` dà false per 2 o 5. La singola stringa rappresenta un ID applicazione Cast. In questo tratto non compare un URL di contenuto. Non dedurre da `silentLaunch` che l'intero avvio sia invisibile.

**H** A dispositivo inattivo, con ricevitore già verificato per il modello e nessuna sessione altrui, confrontare K6 CastStatus, K7 MediaStatus e K15 identificativo sessione. `APP_ID` corrispondente identifica il receiver. Per riproduzione serve anche stato PLAYING con progresso coerente o audio effettivo per una diretta. `BUFFERING`, app aperta e booleano true sono risultati intermedi. Per i comandi su tracce verificare `SUPPORTED_MEDIA_COMMANDS`. Il seek locale K non eredita automaticamente il formato del seek remoto R10.

### 5.2 RemoteControlManager, nuova ricostruzione dei tre ingressi

| Metodo | DEX M, poi classes2 | Export LC e chiamata |
|---|---|---|
| R1 launchRemoteControlApp | `3042fc → 30eb60 → 30e478 → 30e2d8 → 2838dc` | `Java_J_N_MySMXB0d 1d7ac80 → 1d7acc6 → 1d7f354` |
| R7 sendMessage | `304780 → 30ec20 → 30e570 → 30e418 → 285524` | `Java_J_N_M641N38T 1d7ae20 → 1d7ae70 → 1d7fca4` |
| R10 sendMediaControlCommand | `3046d8 → 30ec04 → 30e54c → 30e400 → 28550c` | `Java_J_N_MpvljL2R 1d7aeb0 → 1d7aede → 1d7ff30` |

**S/I** R1 passa tre stringhe in r1/r2/r3, salvate a `1d7f35e..362`. Le etichette diagnostiche a `1d7f380/3c8/3d4` indicano dispositivo, app e sessione rispettivamente. R7 riceve tre stringhe e un booleano. Il significato completo e il canale consentito dal receiver restano aperti. R8/R9 riguardano scoperta e sottoscrizioni. Nessuna prova che il clock sia un destinatario locale ammesso a se stesso.

**S nuova** R10 è `void`. `1d7ff40..42` discrimina esecuzione nel contesto corretto o accodamento (`1d7ff9a..cc`). `1d7ff46 → 1d80258 → 1afaafc → 37a3820` inizializza l'oggetto a `sp+c8`, `1d7ff4c → 231a2ec` tenta parsing e `1d7ff52` scarta in caso negativo. `1d7ff56..5c` verifica la stringa a `sp+e0`, cioè oggetto `+18`. `1d7ff80` segnala `MediaControlCommand missing session ID`. Il riferimento è quindi una stringa di sessione remota. Non assumere che coincida col numero intero K15.

Prefisso dei tre nomi nativi `assistant.gallium.dragonglass.platform_services.media_session.`. Nomi da `37a3d60 → 587317`, `37a408c → 5a777b`, `37a431c → 53fb8c`.

```text
MediaControlCommand    vt 396b798   parser 37a391c
 .1 LEN     session ID string       +18   37a396c → 37a3a50
 .2 LEN     MediaControlPayload     +1c   37a39de → 37a3ab0 → 37a610a → 37a3d6c
 .3 LEN*    stringhe ripetute             37a39a0..39d6, candidate destinazioni
MediaControlPayload    vt 396b7d8   parser 37a3e18
 .1 VAR     codice operazione       +0c   37a3e60 → 37a3efc
 .2 LEN     MediaControlValue       +08   37a3e90 → 37a3f2a → 37a3f40
MediaControlValue                   parser 37a40e4
 .1 VAR     intervallo relativo     +08   37a412e..38
 .2 VAR     salto coda              +0c   37a413e..48
 .3 wire 1  double volume           +10   37a414e..5a
 .4 VAR     word, ruolo aperto      +18   37a4164..6e
 .5 VAR     booleano candidato      +1c   37a4174..84
```

**S** Il dispatcher `1d810ee..f8` sottrae 1, accetta gli indici 0–5, e usa TBB. Tabella a `1d810fc` in esadecimale `03 0d 1f 42 7f a8`. I rami successivi sono confronti distinti.

| Codice di Payload.1 | Azione trovata | Riscontro LC |
|---|---|---|
| 1 | PLAY | ingresso `1d81102`, stringa `1d81112` |
| 2 | PAUSE | ingresso `1d81116`, stringa `1d81126` |
| 3 | SEEK relativo positivo | `1d8113a`, `1d81164`, valore assoluto diviso per 1000 |
| 4 | SEEK relativo negativo | `1d81180`, `1d811aa`, valore assoluto diviso per −1000 |
| 5 | QUEUE_UPDATE, jump diretto | `1d811fa`, `1d8121c`, `1d81234..46` |
| 6 | QUEUE_UPDATE, jump negato | `1d8124c`, `1d8126e`, `1d81286..98` |
| 7 | OPEN_CAST_WINDOW | `1d800ae`, `1d800d2` |
| 8 | OPEN_GROUP_CONTROL_WINDOW | `1d800aa`, `1d8010c` |
| 9 | STOP_COMMAND | `1d7ffe2..e6`, `1d80008` |
| 10 | UPDATE_VOLUME | `1d800a6`, `1d8014e` per singoli destinatari, `1d801c4` per sessione intera |

**S** Seek usa `1d8114e/194` per leggere Value.1, `1d8117a → 1ae7c3c` e `1d811be → 1ae7c48` per la divisione. Trampolini ARM a `3809a50/60`, relocazioni PLT `3a4bab0/4` per `__aeabi_uidiv` e `__aeabi_idiv`. A `1d811ca` il quoziente intero diventa double, chiave `relativeTime` a `1d811c8`. **I** Millisecondi in ingresso e secondi interi in uscita sono coerenti. La perdita di frazioni avviene prima del double. Volume di sessione a `1d801ee` carica il double di Value.3. Senza unità e range verificati, evitare scritture di volume. L'elenco è riferito a questa funzione della build.

### 5.3 Decisione per i contenuti da fermo

**S** Il ramo R10 ricostruito controlla una sessione esistente. Nessuno dei dieci codici tradotti è LOAD. LA contiene `tap.PLAY_MEDIA` (`1a7e18`) con confronto a `5afd24..26`, consultazione di `Tap__enable_tap_to_play` (`c0c6dc → 158720`) a `5afd46..48`. Non è stato identificato un argomento media URI accettato da quel ramo. Resta aperto se esista un diverso servizio di caricamento compatibile. Le stringhe di dominio media e i metadati ricevuti non provano un comando di avvio.

**I/H** Per radio e stream di cui Friday possiede un URL riproducibile, la strada più indipendente è il player Android di Friday, con audio focus e verifica di rete, formato, decodifica, sospensione e ripristino dopo allarme. Per musica di catalogo serve un canale autorizzato del provider. Per Cast servono receiver compatibile e successiva operazione di caricamento supportata dal receiver. Verificare su hardware ciascun percorso separatamente. Non attribuire a Friday accesso automatico ad account, sessioni o servizi Google.

## 6. Follow-up, rumore e falsi risvegli

### 6.1 Il launcher rende una decisione già classificata

**S** E1, DeviceStateEvent, LA `ab6484 → 511922`, parser `92fd32`, DEX `Lbou@1265e8`. Tre enum VAR nel launcher. Il tipo Core `Lajh@7251c` riconosce direttamente solo il primo. Per osservare i tre valori va preservato il messaggio completo, senza presupporre che ogni normale callback li esponga.

| Campo | Valori wire noti nella build |
|---|---|
| .1 stato | 0 UNKNOWN, 1 IDLE, 2 LISTENING, 3 THINKING, 4 TTS_PLAYING, 5 ERROR, 7 START_OF_SPEECH, 8 END_OF_SPEECH, 9 EXECUTING. Il 6 resta sconosciuto |
| .2 origine | 0 UNKNOWN_SOURCE, 1 HOTWORD, 2 MICROPHONE_TAP, 3 MIC_REOPEN, 4 MAGIC_MIC, 5 STORYBOOKS, 6 NONINTERRUPTING, 7 HOT_QUERIES |
| .3 risoluzione | 0 UNKNOWN_RESOLUTION, 1 COMPLETE_TURN, 2 REOPEN_MICROPHONE, 3 REOPEN_MIC_FOR_MAGIC_MIC, 4 LONGFORM_KEEP_MIC_OPEN |

**S nuova** `Lceo.h@15efc4 +ffc..1014` porta IDLE, ERROR e un ramo TTS_PLAYING alla lettura dell'esito. `Lfd.k@20df20` trasforma il valore wire 3 nel codice interno 4. `+1026/+1028` confronta con 4, `+102c` sceglie CORNER e `+1038` HIDDEN negli altri casi del ramo. `+1064..1084` esamina anche l'origine tramite `Lfd.l@20df6c`, codice interno 5 per MAGIC_MIC, e un'ulteriore condizione. Gli stati `Lcip@1743ec` sono HIDDEN, CORNER, FULL_SCREEN, applicati da `Lciq.a@1746b4`. La macchina osservata appartiene alla VoicePlate. Un indicatore nascosto non dimostra microfono fisicamente spento. La tabella nativa LA `c263ec..c2640c` contiene anche `CONTINUED_CONVERSATION` e `ALWAYS_ON`. Non sovrapporre gli indici a E1.2.

### 6.2 Riapertura, rifiuto e frequenza

**S nuova** LA `speech_processor.cc` (VA `15d550`), `ScheduleReopenMicrophone` (`1bbf60`) contiene verifiche esplicite prima dell'operazione.

| Posizione | Evidenza |
|---|---|
| `5e529c` | Possibile annullamento della richiesta precedente per una nuova |
| `5e52ca..da` | Rifiuto hold-to-talk |
| `5e5354` | Listening disabilitato |
| `5e5358..72` | Lookup del tracker da `+37c`. Campo `+4` per presenza ASR e byte `+8` per arresto in corso |
| `5e5378/5e5392` | ASR attivo impedisce una nuova apertura. Il ramo in arresto può proseguire |
| `5e53a0 → 5e553a` | Controllo di frequenza con rifiuto a `5e53aa`, messaggio `1691bd` |
| `5e542e → c61280 → 5e55c4` | Callback con diagnostica di timeout a `5e55cc` e percorso di gestione `5e55d8 → 5e3870` |
| `5e5452` | Ramo di ripianificazione che dichiara di non usare il guadagno dinamico |
| `5f6512/5f6524` | Riapertura immediata specifica per barge-in. `Speech__eager_reopen_ms` riferito a `5f54a0/5f54bc` |

**S** L'inizializzazione `5e3112..20` seleziona la configurazione tramite `76cf50` e `4cd3d8`. `5e3134` legge la quantità a config `+a8`, `5e3144 → 5e188c` inizializza la cronologia a `+490`, `5e314c` azzera l'indice a `+49c`. `5e3152..5e315e` carica config `+ac` e moltiplica per `0xf4240` (1 000 000) nel campo a 64 bit `+4a0`. I literal `enable_limit_mic_reopen`, `max_mic_reopen_requests`, `mic_reopen_window_size` compaiono in sequenza a `943556/94356a/94357e` con valori di tipo booleano e due interi. **I forte** Corrispondono rispettivamente ad abilitazione, capacità N e finestra T, verosimilmente secondi convertiti in microsecondi. I valori attivi N e T non sono ricavati.

**S** A `5e5552..58` se il byte config `+a4` è zero, la funzione restituisce zero. Altrimenti `5e555c` prende l'ora, `5e556c → bc6a9e` sottrae ora dalla finestra e `5e55a6..ae` nega il risultato. `5e5574..8e` sostituisce la vecchia marca temporale con quella corrente. `5e5590..aa` aggiorna l'indice con resto rispetto al numero di elementi da 8 byte. `5e55b2..ba` confronta la marca sostituita con ora meno finestra.

**I forte** In regime ordinario, se il timestamp di N tentativi prima è ancora nella finestra, la nuova richiesta è respinta. La scrittura avviene prima del verdetto, quindi anche un tentativo respinto in questo controllo pesa sul successivo. Questo limita riaperture ripetute. Non classifica il destinatario della voce e non determina la durata di ascolto dopo ogni apertura.

### 6.3 Falsi positivi, Hotmatch ed endpoint

**S** La diagnostica LA conserva distinti più indicatori relativi all'oggetto in r6.

| Offset | Lettura | Etichetta |
|---|---|---|
| `+a8` | `60509a` | ricevuti tutti gli output |
| `+ac` | `6050a6` | confronto con COMPLETE_TURN |
| `+b0` | `6050b8` | reopen_mic_immediately |
| `+b1` | `6050c4` | has_conversation_terminated |
| `+b2` | `6050d0` | has_hotword_timeout |
| `+b3` | `6050dc` | has_hotword_mistriggered |
| `+b4` | `6050e8` | is_suppressed_by_hotmatch |
| `+d0/+d1` | `605102/60510e` | gestione output occupata, attesa di risultato follow-on dal motore sul dispositivo |

**S** `63342a` in `audio_input_processor.cc` indica disattivazione di Hotmatch se manca il database di fingerprint. `6378c6/6393c2` trattano il risultato di match. Altri riscontri sono `resource_hotmatch.pak` a `2758af`, `resource_hotmatch_blacklist` a `275957`, `HotmatchEvent_VideoIdToMatchStrengthEntry` a `3d215c`, configurazioni `enable_hotmatch` e `enable_hotmatch_with_streaming` a `94352e/943542`. `51a428` tratta la dicitura hotword mistrigger. `84ac82/84ad3c` registrano eventi S3 di inizio parlato e fine enunciato.

**I** Fingerprint e correlazione con video sono coerenti con il filtraggio di contenuti noti. Non emerge una prova che Hotmatch riconosca la voce del proprietario, che sia attivo su questo clock o che separi due persone nella stanza. La presenza dei rami S3 impedisce di attribuire ogni decisione all'elaborazione offline. Non identificati pesi, soglia o classificatore Google per «sta parlando a me?».

### 6.4 Profilo audio WebRTC trovato in MediaShell

**S nuova** LC contiene un JSON valido a `914dd0` fino a `915bca` escluso. Sono 3578 byte, SHA-256 `ed752229c38b8ca355ce93fcb55e5c64ed28ac519fbbb4127e446f5a74d1b7f7`. `1ddd16c → 3a40d44 → 914dd0` riferisce il profilo. `1ddd21e → 3a40d40 → 915bcb` riferisce `/etc/webrtc_audio.json`. `1ddd124..132` verifica e tenta la lettura, `1ddd144..160` segnala fallimento ignorato in `audio_processing_config_util.cc`. `1ddd184/19c` effettuano parsing separato, `1ddd1a4..b2` applica il secondo oggetto al primo se valido e `1ddd1ca` serializza. **I forte** È un profilo di base con possibile personalizzazione esterna. Il file di sistema attivo non è fra gli allegati.

| Chiave nel JSON incorporato | Valore |
|---|---|
| `noise_suppression_level` | 3 |
| `aec3.delay.default_delay` | 26 |
| `aec3.delay.fixed_capture_delay_samples` | 800 |
| `aec3.delay.delay_headroom_samples` | 32 |
| `aec3.delay.delay_candidate_detection_threshold` | 0,6 |
| `aec3.delay.delay_estimate_smoothing` | 0,7 |
| `aec3.delay.delay_selection_thresholds` | converged 10, initial 5 |
| `aec3.echo_model.min_noise_floor_power` | 1638400 |
| `aec3.echo_model.noise_floor_hold` | 50 |
| `aec3.echo_model.noise_gate_power` | 27509,42 |
| `aec3.echo_model.noise_gate_slope` | 0,3 |

**S** Un consumatore di configurazione LC tratta `gain_control_compression_gain_db` a `3114daa`, `pre_amplifier_fixed_gain_factor` a `3114dda`, `noise_suppression_level` a `3114dfc → 3114dfe/3114e06`. LA contiene anche `ResetEchoCanceller` a `5e5628` e riferimenti a `speech/aec/echo_canceller.cc` da `66067e`. La coesistenza di codice LC e LA non stabilisce quale percorso usi il microfono Android di Friday. Il profilo LC appartiene al componente communication/audio_processing. Non trasferire i numeri a soglie VAD, né convertire 800 campioni in millisecondi senza conoscere la frequenza dello stadio effettivo.

### 6.5 Conseguenze per il sorgente Friday

**S sul sorgente** [GeminiLiveClient](https://github.com/tommaso82/helios-ai/blob/05b9add5a6bdf0846696c81f97fd0382bf967974/app/src/main/java/pl/mateusz/helios/GeminiLiveClient.java#L104-L113) può reiterare fino a 20 turni entro la scadenza, con 250 ms dopo il playback. La [cattura condivisa](https://github.com/tommaso82/helios-ai/blob/05b9add5a6bdf0846696c81f97fd0382bf967974/app/src/main/java/pl/mateusz/helios/GeminiLiveClient.java#L279-L355) attende fino a 6000 ms in follow-up, la variante separata a riga 189 fino a 7000 ms. [SpeechTurnGate](https://github.com/tommaso82/helios-ai/blob/05b9add5a6bdf0846696c81f97fd0382bf967974/app/src/main/java/pl/mateusz/helios/SpeechTurnGate.java) richiede 8 frame vocali su 12 da 10 ms e termina dopo 90 frame quieti. È evidenza di voce, senza informazione su chi stia parlando a chi.

**I, proposta architetturale** Assegnare al controllore del dialogo una sola decisione al termine di ogni risposta. Chiudere per azione conclusa o risposta informativa completa. Consentire una finestra breve e consumabile una sola volta se Friday ha chiesto un dato o una conferma. Separare interruzione esplicita, ascolto esteso richiesto e nuovo risveglio. Conservare una sola sorgente PCM e una sola finestra attiva. Applicare limite di frequenza prima della riapertura, scadenza monotona prima del VAD, filtro di eco dopo il TTS e ripristino del trigger dopo scadenza. Nessun rinnovo basato sul semplice rumore. Un comando ambiguo o distruttivo richiede evidenza aggiuntiva dell'intento. Evitare doppi stadi aggressivi di cancellazione finché il trattamento Android reale è ignoto.

**H** A parità di distanza e volume confrontare silenzio, ventola, TTS di Friday, musica, TV italiana, dialogo fra altre persone, risposta breve e risposta lenta dopo domanda. Separare falsi risvegli per ora, riaperture per 100 risposte concluse, false accettazioni per 100 finestre, risposte valide perse e latenza al primo fonema. A/B iniziale con comportamento corrente e finestra sperimentale di 2 secondi solo dove è attesa risposta. I 2 secondi sono una proposta di prova. Registrare tempi e contatori aggregati, senza contenuto vocale. Non applicare insieme variazioni a sensibilità wake word, guadagno e finestra.

## 7. Piano di convalida e condizioni di arresto

| Priorità | Prova futura isolata | Evidenza positiva richiesta | Motivo per fermarsi |
|---|---|---|---|
| 0 | Stabilità, matrice §3.3 | Stessa UI e PID, esito ripetibile, eventi correlati | Eccezioni, ricollegamenti anomali, stato incerto |
| 1 | D23 op 1, timer di prova esistente e pausa | E4.7.1 con ramo .2 timer, .4 stabile in pausa, .5 coerente in marcia | Campo mancante, tempo incoerente o ID ambiguo |
| 2 | Una ADD di 30 s su timer controllato in marcia, poi su oggetto separato in pausa | In marcia .3 e .5 aumentano di 30000 ms. In pausa .4 aumenta di 30000 e .3 rimane invariato | Ack senza effetto o mutazione di altro ID |
| 3 | RESET singolo dopo lettura di conferma | Stato 1 e nuova .5 vicina a ora + .3 riletta | Cambio di durata inspiegato, oggetto duplicato |
| 4 | CREATE singolo di 120 s, solo con ID conforme e rimozione disponibile | Un solo nuovo oggetto, durata, scadenza e UI coincidenti, poi rimozione verificata | Nessun retry cieco dopo timeout |
| 5 | Osservazione UI notturna, senza invii C20 | Transizioni ripetibili con isteresi e impostazioni annotate | Qualsiasi alterazione indipendente del display |
| 6 | Cast con receiver noto e confronto con player autonomo | Distinguere app attiva, sessione valida e audio udibile | Receiver incompatibile o sessione estranea |
| 7 | Prova conversazione §6.5 | Meno accettazioni involontarie senza perdere le risposte attese | Aumento dei comandi persi o cattura inattesa |

**Regole di lettura** E20 può aggiornare un sottoinsieme. Nel risultato E4.7.1 distinguere ramo omesso, lista presente vuota e oggetto osservato. Usare l'ora del clock per le deadline assolute, il tempo monotono per latenze e timeout. Verificare anche la pulizia del solo oggetto di prova. Le prove sono proposte, nessun invio o test di squillo eseguito.

**Accesso** Nei manifest C `com.google.assistant.core.AssistantCoreService` e M `com.google.assistant.AssistantService` risultano esportati senza permission esplicita sul singolo servizio. `G1 registerCallback@440ae0` è il canale osservatore M. `G7 displayRequest@440a38` riceve bytes, `G12 sendDisplayRequest@440c50` riceve un wrapper. Non scambiarli. Il percorso scelto per l'invio resta C5 attraverso Core. Se il servizio nega l'operazione, registrare il caso come indisponibile a Friday. Nessuna modifica di UID, preferenze private, flag, permessi di sistema o firmware.

## Appendice · Identità dei file verificati

Hash SHA-256 ricalcolati sui dieci file e confrontati con l'inventario iniziale. Il nucleo delle nuove prove riguarda C, L, M, LA e LC. OEM e dump package sono inclusi per la tracciabilità della build. Un aggiornamento può cambiare VA, transazioni, flag e schemi.

| File | Byte | SHA-256 |
|---|---:|---|
| `assistant-core.apk` | 3489565 | `3986ae875d59c2f30a419524d6084f15b09bd050e6b7a980ebcbf48565a92e7c` |
| `assistant-launcher.apk` | 33126600 | `1e5b52f356ef7c078619dc369cccf704060aca484754cef454fa921598ed8c21` |
| `assistant-oemapp.apk` | 2263793 | `ad07a76b6aa18e2b62a0ba787acf702f2b46df47fa6983fb997cdb3c88a8563f` |
| `mediashell.apk` | 147956297 | `8ce279e52b7506baf204351b0b33b18724bf6849958d6442ff6f3b977fc07a40` |
| `libassistant.so` | 13083872 | `3ea4247230041adacb8500367a3987af9059cfca2d78763b19d2d77b2b0a7f18` |
| `libcast_shell_android.so` | 61407844 | `83ca4fb1300259ca4f121f3a5fd814a843aa9ad9936fbcd69c2faa5a8d3292a7` |
| `assistant-core-package.txt` | 7926 | `a05b69dd87348a8c22aae8e9d7c5e81127cad55147178ead542b3cb27113bd9d` |
| `assistant-launcher-package.txt` | 9896 | `029135c928482059b60dd5a75c666e5fb10058ce5e1a379a137b576afa7a7f02` |
| `assistant-oemapp-package.txt` | 32467 | `776c7b90bb684c30fb847c81e5d7f2be6ee4eebe873de4276f63e2b80ba63578` |
| `mediashell-package.txt` | 15884 | `1fd220fbbb5f5eae1f9106e24bdbaf9ae555f07e234ce2988499b8243198a440` |

### Ripetibilità

Per i DEX il file offset di una istruzione ordinaria è `code_item + 0x10 + delta`. I salti packed-switch sono espressi in unità da due byte relative allo switch. Per ELF convertire la VA usando sezione o segmento della build, ricostruire riferimenti PC-relative, leggere le relocazioni e distinguere vtable e address point. Una stringa isolata è un indizio. Le conclusioni sul significato dei dati richiedono un secondo riscontro nel produttore, nel consumatore o nel ramo di errore. I comparatori e le chiamate indirette riportati descrivono i cammini selezionati. La presenza di codice non prova il caricamento del modulo né l'attivazione del flag.

