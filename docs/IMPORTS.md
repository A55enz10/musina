# Importazioni, copertura e riconciliazione

Confermati: adapter modulari, parsing deterministico, anteprima, validazione, provenienza, idempotenza e annullamento. L'utente ha confermato che tutti i campioni sono MPS e ha richiesto una classe importer per ciascun tracciato con interfaccia condivisa. Implementato il primo flusso XLSX/QIF; report, riconciliazione e confronto avanzato delle sovrapposizioni restano futuri.

Campioni ampliati dall'utente: quattro XLSX, due QIF e un PDF in `docs/examples/`, tutti ignorati e nessuno tracciato. I sei XLSX/QIF sono stati verificati localmente in sola lettura con gli importer, senza persistenza di dati reali o stampa di descrizioni/importi/identificativi. PDF non implementato: il suo uso come riferimento o formato importabile resta da definire.

## Implementazione attuale

`BankFileImporter` espone descrittore stabile (ID/versione/estensione/date) e analisi delle righe. `ImporterRegistry` registra le implementazioni Spring, rifiuta ID duplicati e seleziona esplicitamente l'importer. Nessuna scelta dal nome del file. Ogni classe possiede mapping e parsing; infrastruttura XLSX comune per lettura e controlli, senza flag che selezionino il formato.

| Classe | Layout osservato e conversione |
| --- | --- |
| `MpsAccountXlsxImporter` | B `DATA CONT.`, C `DATA VAL.`, D `CAUSALE`, E `DESCRIZIONE`, G `IMPORTO(€)`; date seriali Excel distinte e importo numerico con segno |
| `MpsQuickardXlsxImporter` | B `DATA OP.`, C `DESCRIZIONE`, D `CATEGORIA MERCEOLOGICA`, E `IMPORTO(€)`; data testuale gg/MM/aaaa, solo operazione. Categoria merceologica preservata nella fonte, senza classificazione economica automatica |
| `MpsQifImporter` | `!Type:Bank`, campi D/P/M/T e terminatore `^`; UTF-8, data gg/MM/aaaa, importi italiani con virgola decimale; D conservata come data operazione, nessuna data contabile inventata |

Risultato immutabile: righe valide, informative o errate, localizzatore e posizione sorgente, date separate, descrizione, importo decimale esatto e campi osservati. Nessun `double` per gli importi: il valore numerico OOXML è letto come stringa e convertito in `BigDecimal`, con scala 2 senza arrotondamento e limite NUMERIC(19,2). Righe identiche restano distinte. I riepiloghi finali riconosciuti sono informativi, non movimenti o prove di riconciliazione.

Flusso implementato: upload → anteprima persistita senza movimenti → conferma conto e batch atomica → movimenti paginati. Originale `BYTEA`, righe sorgenti JSONB e movimenti/collegamenti distinti in PostgreSQL, con FK composite della famiglia/conto; nessuna copia derivata per gruppo. Digest SHA-256 univoco per famiglia/conto; lock del conto per upload/conferma/eliminazione, conferma ripetuta senza nuove righe. Errori su una riga bloccano tutto il batch. Classificazioni mancanti non bloccanti, indicate come da classificare.

Sovrapposizioni inclusive fra intervalli osservati di batch confermati rifiutate, senza matching data/descrizione/importo. Anche tracciati diversi sullo stesso conto già importato richiedono futuro confronto e vengono rifiutati. Gli intervalli sono solo protezione conservativa contro duplicazioni: non attestano copertura. Il filtro data non sostituisce una data mancante e segnala i movimenti non rappresentabili. API e dettagli operativi nel [contratto](api/CONTRACT.md).

Limiti implementati: file 5 MiB, 5000 righe/record; ZIP massimo 128 parti, 10 MiB/parte e 20 MiB totali espansi, testi e stili massimo 2 MiB ciascuno, un solo foglio. Espansione limitata prima di POI, contenitore temporaneo in memoria senza compressione per gestire export con componenti molto compressi. Originale invariato; nessun limite globale POI disabilitato. Formule, macro, link, oggetti incorporati e strutture sconosciute rifiutati; errori senza eco dei dati bancari.

La migrazione V3 è nuova e non altera V1/V2. Prove sintetiche, reali in sola lettura e limiti in [verifica importazioni](verification/imports.md). Le proposte dei paragrafi successivi descrivono anche sviluppi futuri: copertura, riconciliazione e risoluzione avanzata non sono implementate per il solo fatto di essere specificate.

## Prima di implementare un adapter

### Primo flusso UI — proposta del 27 novembre 2026

Flusso definito dopo le prove manuali positive delle anagrafiche e successivamente implementato con il nuovo incarico. Lo stato verificato corrente e descritto sopra.

Proposta per la prima tranche: XLSX MPS, mantenendo la priorità prevista nel backlog. Confermare prima la provenienza dell'XLSX con `DATA CONT.` e `DATA VAL.`: le intestazioni erano state osservate, ma l'associazione a MPS non era stata validata. Nessuna inferenza della banca dal solo nome del file o da due colonne.

1. Nuova sezione **Importazioni** nel menu, con elenco dei caricamenti della famiglia e filtro per conto. Azione **Importa estratto** anche dal singolo conto; la destinazione resta sempre un conto, mai una persona o un gruppo.
2. Scelta del conto, fonte supportata e file. Il riconoscimento del layout verifica che il file sia supportato; non certifica automaticamente che appartenga al conto selezionato. Dati bancari sempre trattati dall'adapter deterministico.
3. Anteprima dei dati canonici (date disponibili, descrizione e importo), riepilogo righe valide/informative/errori e motivi localizzabili. Sono campi della UI proposta, non intestazioni bancarie inventate. Errori bloccanti o identità ambigua impediscono la conferma dell'intero batch; mancanza di classificazione non la impedisce.
4. Conferma esplicita atomica, sicura rispetto a retry e doppio click. File esattamente già confermato per quel conto riconosciuto come già importato; due movimenti identici legittimi non vengono fusi. Sovrapposizioni non risolvibili automaticamente restano da verificare, senza scartare righe in silenzio.
5. Esito con collegamento all'elenco **Movimenti** filtrato sul conto e sull'importazione. I movimenti validi non classificati rimangono visibili e completabili in seguito. Conservazione protetta dell'originale e provenienza riga–movimento, secondo i requisiti confermati sotto.

L'incarico successivo include anche gli importer Quickard e QIF MPS. Limiti e storage sono ora implementati come descritto sopra; restano futuri report, IA, riconciliazione e confronto fra osservazioni. Le decisioni confermate sotto rimangono vincolanti.

Analizzare i campioni nel percorso locale protetto autorizzato, senza inviarli ai provider IA; preferire percorsi esterni al repository per acquisizioni future. Documentare versione del layout, fogli, intestazioni reali, tipi celle, date contabili/valuta/operazione disponibili e loro significato, segni, separatori numerici, valuta, eventuali identificativi, intervallo dichiarato e tipi di saldo. Verificare esportazioni ripetute e sovrapposte, righe identiche legittime, casi senza movimenti, eventuali storni e formule. Creare fixture sintetiche equivalenti alla struttura osservata e revisionate, senza copiare dati personali.

La validazione del tracciato MPS precede il completamento dell'incremento 2; quella di Quickard precede il relativo adapter nell'incremento 4. I campioni presenti non costituiscono ancora una validazione e potrebbero richiedere esportazioni aggiuntive. Questo lavoro non blocca il bootstrap. Non costruire un finto «adapter MPS» su colonne ipotetiche per dichiarare completo l'import.

## Contratto concettuale dell'adapter — proposto

Rilevazione della fonte/versione, lettura sicura del workbook, estrazione di righe osservate e metadati con evidenze, conversione deterministica nel modello intermedio e diagnostica localizzabile. L'adapter non scrive direttamente movimenti, non sceglie categorie e non consulta IA. Il servizio applicativo gestisce confronto, conferma e persistenza. Layout sconosciuti o più adapter compatibili richiedono selezione/risoluzione esplicita, non tentativi silenziosi.

Ogni riga conserva batch, posizione (foglio/riga, come localizzatore e non identità bancaria), dati necessari della fonte, valori interpretati, versione parser e diagnostica. Ogni movimento canonico può avere più collegamenti a righe sorgenti di diversi batch; una riga può contribuire anche a osservazioni saldo o essere esclusa con motivo. Le quote di split restano derivate dal movimento, senza moltiplicare righe sorgenti.

Date seriali o testuali, sistema date del workbook e importi devono essere interpretati solo secondo il layout verificato; non affidarsi alla lingua del sistema operativo. Valori ambigui o scale inattese producono errori, mai tentativi IA o arrotondamenti. Non eseguire macro, formule o link esterni; se una formula contiene dati necessari senza un valore attendibile, rifiutare o richiedere un export supportato. Limiti su dimensione compressa/decompressa, numero di fogli/righe, tempo e tipo di file proteggono da file ostili. Mostrare descrizioni come testo, senza HTML attivo.

## Flusso e stati — proposto

1. Utente autenticato sceglie conto/fonte e carica il file. Verifica autorizzazioni, limiti, formato e appartenenza del conto; il nome del file non prova l'identità del conto.
2. Stato bozza/analisi: crea batch e righe in staging, senza effetti sui report. Valida mapping del conto, tipi, date, importi, saldo se presente, numero di righe e anomalie.
3. Anteprima: nuovi movimenti, osservazioni già note, candidati duplicati, differenze, righe escluse e motivi; mostra copertura e riconciliazione come indicatori separati. **Confermato durante la revisione:** errori bloccanti anche su una sola riga impediscono la conferma dell'intero batch; nessuna importazione parziale delle sole righe valide. Mostrare le righe e i motivi, risolvere gli errori e ripetere la validazione prima di confermare. Categoria o natura ancora ignote non bloccano la conferma se i dati bancari sono validi; i movimenti entrano nei totali di cassa e nella sezione «Da classificare» con quantità e importi, completabili in seguito. Non confondere classificazione incompleta con parsing errato o ambiguità di identità.
4. Risoluzione: per ogni sovrapposizione ambigua distinguere «stesso movimento» da «movimento distinto» con evidenza/decisione tracciata. Un periodo sovrapposto non è automaticamente un errore.
5. Conferma esplicita atomica: ricontrolla versione dell'anteprima, idempotenza e concorrenza per conto; salva righe, collegamenti e movimenti una volta sola. La conferma ripetuta restituisce lo stesso risultato. Report leggono solo dati confermati.
6. Batch confermato o fallito con autore/istante/esito. Un errore tecnico non deve lasciare mezzo batch; retry sicuro. **Confermato durante la revisione:** annullare significa eliminare l'importazione e i suoi dati esclusivi, non conservarla con stato «Annullata»; vedere le dipendenze sotto.

**Confermato durante la revisione:** l'applicazione conserva anche gli estratti originali caricati, collegati al relativo batch, con accesso protetto e inclusione nei backup. Restano fuori da Git, log e richieste IA. La conservazione permette controlli sulla fonte e un eventuale riprocessamento con adapter migliorato; non autorizza modifiche automatiche dello storico, che richiedono confronto e conferma. Conservare l'originale non sostituisce righe sorgenti, movimenti canonici e provenienza.

Archiviazione protetta e persistente, senza esposizione via static resources; ogni accesso verifica famiglia e permessi. Archiviazione implementata in BYTEA PostgreSQL, nella stessa transazione di batch e righe sorgenti, senza servizi aggiuntivi. La conservazione riguarda le importazioni presenti: eliminare un'importazione elimina anche l'originale dall'archivio applicativo. Le anteprime sono eliminabili esplicitamente; file illeggibili o oltre i limiti vengono rifiutati prima della persistenza. I temporanei multipart sono gestiti dal framework per la richiesta. Nessuna scadenza automatica degli originali delle importazioni presenti è stata decisa. Backup manuali gestiti dall'utente, senza pianificazione o rotazione automatica; il ripristino di una copia precedente riflette i dati che essa contiene, senza sincronizzazione retroattiva delle cancellazioni.

## Idempotenza e identità

Il digest crittografico del file può riconoscere il ricaricamento esatto **per famiglia e conto**, non identificare un movimento. Identità della richiesta e vincoli database impediscono doppie conferme concorrenti. Dopo l'eliminazione, caricare lo stesso file avvia una nuova importazione con normale anteprima e conferma, senza ripristinare un batch nascosto; confrontare comunque i movimenti rimasti da altre importazioni. Un retry tardivo della precedente conferma non deve ricreare il batch eliminato.

Se esistono ID bancari attendibili, usarli solo dopo aver verificato unicità, stabilità e ambito (conto/fonte). In assenza di ID affidabili, data/descrizione/importo sono indizi per il confronto, non una chiave univoca. Confrontare insiemi di occorrenze, sequenza e contesto disponibili; associare una riga a un canonico con corrispondenze uno-a-uno per ciascuna osservazione del file. Non collassare due occorrenze identiche nello stesso estratto.

Esempio sintetico: primo export contiene due addebiti identici da 10 euro; devono esistere due movimenti. Un export sovrapposto che ne mostra due può osservare gli stessi due eventi. Se ne mostra tre, non sopprimere la terza occorrenza: proporre un movimento nuovo solo con evidenza sufficiente, altrimenti richiedere revisione. Se l'export cambia una descrizione o riordina le righe, non creare automaticamente nuovi eventi né sovrascrivere quelli esistenti.

Nei casi indistinguibili non esiste una deduplicazione infallibile: rendere visibile l'incertezza e registrare la risoluzione. Conteggi e saldi aiutano, ma non provano da soli l'identità di ogni riga. Vincoli su hash di data/descrizione/importo sono vietati.

## Copertura temporale

Proposta: per conto e intervallo registrare stato **non noto**, **parziale** o **completo dichiarato**, fonte dell'evidenza e possibili lacune. Distinguere intervallo dichiarato dall'estratto, estremi osservati dei movimenti e intervallo atteso scelto dall'utente. La data minima/massima dei movimenti non dimostra la copertura completa; neppure un mese senza righe dimostra assenza di spese.

**Confermato durante la revisione:** mese iniziale di monitoraggio configurabile per ciascun conto. Esempio: da gennaio 2025 segnalare i periodi mancanti a partire da quel mese, senza chiedere estratti precedenti. Non inferire il mese iniziale dalla prima o ultima riga e non usarlo come filtro sui movimenti o come prova di copertura. È distinto sia dall'apertura effettiva del conto sia dall'appartenenza ai gruppi, che non ha decorrenza nei report.

L'utente riferisce che l'estrazione mensile è delimitata per data contabile e include due date: conservarle separatamente senza attribuire alla seconda un significato non verificato. Il cambio della data in visualizzazione non cambia il criterio di copertura dell'estratto. Esempio ipotetico: un movimento con valuta 31 gennaio e contabilizzazione 2 febbraio può comparire nella vista gennaio per valuta solo dopo aver importato anche l'export che include la contabilizzazione di febbraio. La copertura contabile completa di gennaio non dimostra la completezza di gennaio per valuta o per data operazione; niente margine fisso di giorni assunto sufficiente per completarla.

Quickard può includere operazioni del mese precedente: conservare le date effettivamente presenti e usare in visualizzazione quella selezionata, mai il nome/mese del file. Non interpretare `DATA OP.` come data contabile senza verifica. Non estendere la completezza al mese precedente solo perché compaiono alcune righe di quel mese. Un export parziale o sovrapposto può aggiungere evidenza senza completare un periodo.

Nei gruppi, mostrare il dettaglio di copertura e del mese iniziale per ciascun conto. I periodi anteriori al monitoraggio di un conto sono «Non monitorati», non «Completi» o «Mancanti». Non dichiarare completo tutto il gruppo se il periodo non è dimostrato per tutti i conti inclusi; l'assenza di avvisi per un conto non monitorato non certifica la sua completezza. Eliminare un'importazione ricalcola la copertura usando solo evidenze rimaste.

## Riconciliazione dei saldi

Conservare il tipo di saldo della fonte: **contabile**, **disponibile** o **non determinato**. Il disponibile può incorporare vincoli e operazioni non contabilizzate: non è un saldo contabile e non si usa nella stessa equazione. Se tipo o convenzione non sono verificati, stato «non verificabile», senza convertire il valore.

Per due osservazioni contabili coerenti con valuta e confini noti: `saldo finale atteso = saldo iniziale + Σ importi canonici attivi nell'intervallo di riconciliazione`; `scarto = saldo finale osservato - saldo finale atteso`. La somma usa i movimenti bancari una sola volta, inclusi trasferimenti/commissioni, senza aggiungere anche gli split. Scarto zero con precisione monetaria esatta; nessuna tolleranza inventata.

Prima di applicare la formula, verificare se le osservazioni sono di apertura/chiusura e quali movimenti del giorno includono. Se la semantica della fonte non è nota o mancano saldi/intervallo attendibili, non dichiarare riconciliato. Un saldo iniziale inserito dall'utente è un'osservazione manuale etichettata, non un accredito o reddito; non generare movimenti per azzerare uno scarto.

Stati proposti: non verificabile, da verificare, riconciliato, scarto presente. Copertura completa e riconciliazione non sono equivalenti: saldi compatibili possono nascondere omissioni compensate; un periodo coperto può comunque avere uno scarto. Ricalcolare esito dopo import, annullamento e correzione dei collegamenti. Saldi previsionali/disponibili non vanno presentati come prova del saldo contabile.

## Eliminazione dell'importazione e dipendenze

**Confermato:** eliminazione completa dell'importazione, senza soft delete o batch «Annullato» conservato nell'applicazione. Eliminare batch, originale, righe sorgenti, evidenze di copertura/saldo e collegamenti esclusivi. Eliminare anche i movimenti che perdono l'ultima provenienza e i relativi split, classificazioni e suggerimenti; non mantenerli nascosti per un recupero successivo. La proposta precedente di conservare l'operazione annullata è stata respinta.

I movimenti sostenuti anche da altre importazioni restano, con i loro dati e la provenienza residua: non sono esclusivi del batch eliminato. Regole ed esercenti riutilizzabili non vanno cancellati a cascata. Ricalcolare report, copertura e riconciliazioni. Un trasferimento il cui lato viene eliminato diventa incompleto, senza contropartite fittizie; conservare il lato bancario ancora valido.

**Proposta tecnica:** operazione autorizzata e ripetibile, con gestione coerente della cancellazione DB e del file secondo lo storage scelto; nessun esito di completamento prima della rimozione dell'originale. Retry o risposte IA tardive non devono ricreare i dati eliminati. La correzione di un parser resta un distinto riprocessamento con confronto e conferma, non una cancellazione automatica dello storico.

## Scenari minimi di prova

File ripetuto; doppia conferma concorrente; due righe identiche legittime; sovrapposizioni parziali e totali; ordine cambiato; ID mancanti/non univoci; layout sconosciuto; date/importi ambigui; file ostile; Quickard con mese precedente; periodo senza righe; saldo disponibile distinto; scarto e confini giornalieri; rollback a metà conferma; annullamento con provenienza condivisa; lato trasferimento perso; report ricalcolati. Le fixture bancarie dipendono da tracciati osservati, non da intestazioni ipotizzate.

### Frontend implementato e verificato

La UI usa Material UI per scelta conto/tracciato, caricamento file, checkbox di conferma, avanzamento, errori e tabelle. Lo stepper distingue Carica estratto, Controlla anteprima e Conferma movimenti. Il pulsante Scegli file apre il selettore nativo e mostra il nome come testo; nessuna deduzione del conto dal file. ECharts riassume esclusivamente i conteggi di righe valide/informative/errate.

Zustand persist conserva sezione, conto e filtri data per utente/famiglia; nessun originale, riga sorgente, movimento o flag di conferma nel browser storage. Conti ripristinati riconvalidati sulle API correnti. Sono verificati 15 test frontend e 6 test browser sul JAR con PostgreSQL effimero, compresa importazione QIF sintetica completa, reload, isolamento preferenze, viewport mobile e CSP. Vedi [specifica UI](UI.md) e [decisione frontend](decisions/0007-frontend-libraries.md).
