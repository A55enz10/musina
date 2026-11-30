# Backlog per incrementi utilizzabili

## Report e natura delle categorie — 30 novembre 2026

**Completato:** CATEGORY-NATURE (natura sulla categoria) e prima parte dell'incremento 6: riepilogo con formule confermate, consumi per categoria, andamento mensile, drill-down. **Restano dell'incremento 6:** collegamento dei trasferimenti (incremento 4) e distinzione Tᵢ/Tₚ/T?, split, rimborsi collegati all'acquisto, grafici per categorie nette negative (NEGATIVE-CHARTS), confronto anno su anno. [Decisione](decisions/0023-category-nature-reports.md).

## Pulizia strutturale — 30 novembre 2026

**Completato:** passi 1–5 del refactoring (formattazione, correzioni piccole, divisione dei servizi, classificazione salvata, riordino documentazione), ricalcolo esplicito, Oxlint. **Restano:** 19 avvisi Oxlint sugli effect; package `categorization` separato dietro un'interfaccia per le righe sorgenti; ESLint quando typescript-eslint supporterà TypeScript 7. [Cronologia](HISTORY.md).

## Categorie di sistema e regole a parole chiave di famiglia — 30 novembre 2026

**Completato:** 9 categorie di sistema a DB non rimovibili; classificazione salvata sul movimento (V12) con filtri/paginazione/torta in SQL; ricalcolo dello storico all'avvio; regole a parole chiave applicate a tutta la famiglia e su ogni tipo bancario; gestione regole nel dizionario. **Verificato:** build completa, 73 backend, 29 frontend, 9 browser su DB effimeri. **Prossimo passo:** riavvio con V12 e prova utente. **Restano:** dividere `ImportService` (passo 3), comando esplicito «Ricalcola classificazione», ESLint, pulizia documentazione (passo 5). Passo 2 completato: helper `mutate` unico in `api.ts`, JSON degli errori di sicurezza serializzato con escape, ramo parole chiave inutilizzato rimosso da `similarRows`; `categoriesRequired` resta facoltativo per scelta dell'utente (ADR 0017). [Decisione](decisions/0022-system-categories-keyword-rules.md).

## Ricerca tramite parole scelte dall'utente — 30 novembre 2026

**Completato:** Parole chiave facoltative, conteggio dinamico e stesso criterio per il salvataggio multiplo; Salva singolo senza effetto sulle altre voci. V11 conserva le regole per famiglia; riconoscimento futuro con priorità alla maggiore specificità e nessuna scelta arbitraria in caso di conflitto. Politica causali/POS/bonifici e manuali protetti. **Verificato:** quattro test mirati unitari/PostgreSQL/HTTP e un browser, compilazione/JAR, screenshot sintetico, CSP e 320 px. DB locale invariato; nessuna suite completa. **Prossimo passo:** riavvio per V11 e prova utente. Gestione dedicata delle regole resta successiva. [Decisione](decisions/0021-manual-keywords.md).

## Salvataggi espliciti e menu allineato — 30 novembre 2026

**Completato:** nome esercente isolato dai metadati variabili; vecchie regole riutilizzabili. Salva singolo senza apprendimento e comando esplicito per tutte le occorrenze simili con conteggio e controllo concorrenza; ambiti anteprima/conto distinti e altre scelte manuali preservate. Sottovoci a sinistra e modale mobile corretta. **Verificato:** cinque test mirati unitari/PostgreSQL/HTTP e un percorso browser ripetuto per correggere overflow/asserzione CSS, poi passato; build/JAR e screenshot sintetici. DB locale letto solo con diagnostica protetta, nessuna modifica o migrazione. **Prossimo passo:** riavvio e ricalcolo dell'anteprima. Nessuna suite completa o commit. [Decisione](decisions/0020-explicit-similar-occurrences.md).

## Causali automatiche, affinamento POS e bonifici — 30 novembre 2026

**Completato:** eliminate le richieste obbligatorie per giroconti, stipendi e altri movimenti già descritti dalla causale. Conferma richiede la scelta soltanto per POS/carte e bonifici ordinari non risolti; causale o Altre operazioni per gli altri. Lista/tabella/torta condividono la categoria effettiva e i filtri coerenti; manuali prioritari, nessuna migrazione o riscrittura contabile. **Verificato:** tre test mirati unitari/PostgreSQL/HTTP e un browser con tutti i casi principali, similitudine e filtri base; build/JAR e screenshot sintetico. Suite complete non ripetute, DB locale invariato. **Prossimo passo:** riavvio e ricalcolo anteprima esistente. [Decisione](decisions/0019-bank-cause-and-refinement.md).

## Similitudine e rimozione sottocategorie — 30 novembre 2026

**Completato:** confronto approssimato conservativo degli esercenti e ricalcolo dell'anteprima anche dopo apprendimento, senza sovrascrivere scelte manuali o storico confermato. UI con sole categorie principali; V10 riporta movimenti, bozze e regole al genitore prima di rimuovere i sottolivelli. Dizionario sempre modificabile. **Verificato:** cinque test mirati unitari/PostgreSQL/HTTP/migrazione e un browser su refusi, varianti, apprendimento e dizionario piatto; build/JAR e screenshot sintetico. Nessuna suite completa o operazione sul DB locale. **Prossimo passo:** riavvio per V10 e Ricalcola riconoscimento. Archivio universale esercenti e gestione dedicata delle regole restano successivi. [Decisione](decisions/0018-similarity-flat-categories.md).

## Categoria unica e riconoscimento esercente — 30 novembre 2026

**Completato:** rimosso il secondo selettore del tipo bancario; categoria unica per lista/torta e tutti i movimenti. Tentativo automatico locale all'upload, richieste per ogni riga irrisolta prima della conferma UI, scelte persistenti in anteprima e associazioni ricordate per esercente. V8/V9 senza modificare migrazioni applicate. **Verificato a spot:** quattro test PostgreSQL/HTTP, test di risoluzione ripetuto per V9 e un browser con apprendimento/import successivo, build/JAR e screenshot sintetico; suite complete non eseguite. **Eseguito su ordine separato:** eliminati movimenti/importazioni del solo conto con storico, verificati zero residui e conto conservato. **Prossimo passo:** riavvio e reimportazione. Restano futuri archivio esercenti più ampio e gestione dedicata delle regole; nessun servizio esterno o IA in questo incremento. [Decisione](decisions/0017-unified-category-merchant-resolution.md).

## Avvio bloccato dal checksum V6 — 30 novembre 2026

**Corretto:** V6 ripristinata al checksum originale `977580091`; nuove modifiche esclusivamente in V7, senza repair/reset o interventi sul DB locale. **Verificato:** due test mirati di migrazione da V6 già applicata con assegnazione persistita e da V1, validazione Flyway, seconda migrazione senza operazioni, compilazione/JAR. **Prossimo passo:** riavvio IntelliJ per validare V6 e applicare V7 nel DB utente. Suite complete non ripetute; nessun commit.

## Dizionario merceologico e wordmark GOLD — 30 novembre 2026

**Completato:** catalogo utente di 15 macro e 54 sottocategorie a DB, API e UI Gestisci categorie per aggiunta/rimozione. Voce inutilizzata cancellata; voce assegnata disabilitata conservando storico e filtri, con gestione dei figli. V6 conserva categorie e assegnazioni esistenti, prepara anche le nuove famiglie. Scelta gerarchica nella modale POS. Wordmark GOLD condiviso per login/header. **Verificato a spot:** quattro test PostgreSQL/HTTP/migrazione e un browser, TypeScript/Java/JAR, hash asset e screenshot sintetico; DB temporanei rimossi, DB locale invariato. **Prossimo passo:** riavvio per V6 e revisione utente. Suite complete non ripetute, nessun commit. [Catalogo e decisione](decisions/0016-merchant-category-dictionary.md).

## Categorie merceologiche POS/carte — 30 novembre 2026

**Completato:** categorie personalizzate della famiglia, creazione e assegnazione/rimozione singola confermata, versione e autore; riferimento Quickard conservato. Torta per categorie POS o carta, Da categorizzare e filtro interattivo della lista con periodo condiviso. V5, API protette e JAR aggiornato. **Verificato a spot:** due test PostgreSQL/HTTP, un parser e un browser della vista conto, su soli dati sintetici; compilazione riuscita, DB locale invariato, nessuna suite completa. **Prossimo passo:** riavvio normale per V5 e revisione utente. Restano successive regole riutilizzabili, tassonomie/decodifiche bancarie documentate, natura economica e split; nessuna classificazione automatica merceologica dedotta dal nome esercente. [Decisione](decisions/0015-pos-merchant-categories.md).

## Scelta manuale e riconoscimento dei tipi — 30 novembre 2026

**Completato nell'ambito dei tipi bancari della torta:** classificazione singola confermata, persistente e protetta da versione; precedenza manuale, ripristino automatico, grafico e filtro coerenti. Riconoscimento ampliato alle causali per carte/giroconti/ricariche/tributi/rate. V4 con metadati, nessuna modifica a importi/date o regola creata implicitamente. **Verifiche mirate:** due test PostgreSQL/HTTP, due unit test e un solo browser con persistenza/ripristino, più analisi locale dei campioni con soli conteggi. Compilazione e JAR aggiornati; DB locale non utilizzato. **Prossimo passo:** riavvio normale per V4 e prova utente. Categorie economiche personalizzabili e regole riutilizzabili restano successive. [Decisione](decisions/0014-manual-bank-operation-type.md).

## Torta grande e filtro interattivo — 30 novembre 2026

**Completato su richiesta:** spicchi/legenda filtrano i movimenti del tipo selezionato, con stesso periodo/data e direzione Uscite; filtro applicato prima della paginazione, reset esplicito. Tipi stabili condivisi fra API e grafico. Torta 460/340 px, barra compatta, nessun Chiudi riepilogo o pannello Nuovo conto nella visualizzazione. Totali firmati e colorati. **Verificato a spot:** un test PostgreSQL/HTTP e un solo browser della vista conto, screenshot sintetici, compilazione e JAR. Nessuna suite completa, migrazione o modifica al DB locale; controlli finali minori solo ricompilati. Prossimo passo: prova visiva utente. [Decisione e limiti](decisions/0013-pie-drilldown.md).

Rifinitura del 30 novembre 2026: eliminato il comando Chiudi riepilogo, ritenuto superfluo dall'utente. Nessun test automatico ripetuto; nessuna modifica al DB o operazione Git mutante.

Navigazione mensile predefinita — 30 novembre 2026: implementata barra trasversale con nome e frecce/mese sopra grafico e lista. Pulsante Intervallo personalizzato per Dal/Al, ritorno tramite Navigazione mensile. Card grafico avviata dalle tre sottocard Entrate/Uscite/Variazione di cassa. Verificata compilazione TypeScript/Vite e packaging JAR; test automatici/browser non ripetuti. Prossimo passo: riscontro visivo utente; nessun accesso al DB locale o operazione Git mutante.

Correzione tipi bancari — 30 novembre 2026: riconoscimento ampliato per abbreviazioni POS, bonifici e prefissi SDD ripetuti. Due test mirati passati e JAR aggiornato; analisi in sola lettura di sei campioni supportati con soli conteggi, nessun valore/descrizione bancaria nei risultati. POS e SEPA ora riconosciuti sui campioni oltre a prelievi e commissioni. Un altro XLSX non supportato/leggibile preservato e segnalato; modalità ordinaria di verifica resta rigorosa. Prossimo passo: prova utente dopo riavvio, senza reimportare lo storico. Nessuna suite completa o browser ripetuti, DB locale non modificato, nessun commit/push/merge.

## Torta per tipi bancari e periodo condiviso — 30 novembre 2026

**Implementato su richiesta:** POS/SEPA/prelievi/bonifici/commissioni riconosciuti in sola lettura, resto Da classificare; colori e legenda coerenti, totali invariati. Selezione date trasversale a grafico e movimenti, con periodo e tipo condivisi anche al cambio mese; titolo Conti e descrizione rimossi dalla vista. Nessuna categoria economica o regola persistita. **Verifiche mirate:** due unit test sul riconoscimento, un test PostgreSQL/HTTP su gruppi/somme/date condivise e un solo test frontend su barra comune, filtri e conservazione del segno, più compilazione e JAR. Nessuna suite completa o browser rieseguiti. **Prossimo passo:** revisione visiva utente; nessuna migrazione, scrittura nel DB locale o pubblicazione. [Decisione](decisions/0012-bank-operation-summary.md).

Rifinitura workarea richiesta il 30 novembre 2026: implementata larghezza piena senza cap a 1160 px, margini desktop di 32 px e colonne conto/movimenti proporzionali (1,6:1). Controllo del diff, nessuna nuova build o suite automatica per questa piccola modifica CSS. Prossimo passo: riscontro visivo nell'app aggiornata; nessuna modifica al DB o operazione Git mutante.

## Colonna movimenti del conto — 30 novembre 2026

**Completato e verificato:** colonna a destra del riepilogo conto con tutto lo storico, scorrimento indipendente, caricamento progressivo e filtro Tutti/Entrate/Uscite (default Tutti). Data e tipo, importo esatto firmato con valuta, causale sorgente o Non disponibile e descrizione. Nessun filtro implicito sul mese del grafico; pagina e segno filtrati dal backend, nessuna elaborazione contabile con Number. Adattamento sotto il contenuto principale sui viewport ridotti. Nuova API read-only di famiglia, nessuna migrazione o scrittura nel DB locale. Build/JAR, 47 backend, 26 frontend e 8 browser passati con database temporaneo; flusso con 60 righe, filtri, date, CSP e screenshot sintetici verificati. [Decisione e limiti](decisions/0011-account-activity.md). **Prossimo passo:** revisione utente nel pacchetto riavviato; nessun commit/push/merge. Per richiesta esplicita successiva, eseguire le prossime suite automatiche a spot o per modifiche significative, senza ripeterle sistematicamente a ogni intervento minimo.

## Menu anagrafiche e cancellazione — 30 novembre 2026

**Completato e verificato su incarico esplicito:** dropdown per Conti/Persone/Gruppi, selezione, Aggiungi nuovo... e cestino con modale. Eliminazione fisica transazionale e protetta: conto e storico completi; gruppo senza cancellare conti/persone; persona solo dopo eliminazione dei conti di cui è titolare, inclusi archiviati/cointestati. Aggiornati contratto, dominio e [ADR 0010](decisions/0010-directory-deletion.md). Verificati 44 test backend, 22 frontend e 7 browser sul JAR con PostgreSQL effimero; rollback, isolamento famiglia/CSRF, originali eliminati, dati estranei conservati, blocco titolari, annullamento, focus e mobile. Screenshot sintetici esaminati. Nessun cambiamento a migrazioni/DB locale, nessun commit/push/merge. **Prossimo passo:** prova utente riavviando Musina Avvio Completo. [Evidenze e limiti](verification/directory-deletion.md).

## Marchio fornito — 30 novembre 2026

**Completato e verificato:** logo e wordmark SVG di `resources/` integrati nell'interfaccia; logo anche nel menu laterale e nella favicon. Originali preservati, copie pubbliche e compilate identiche. TypeScript, 18 test frontend, build Vite e 2 test browser con API simulate superati, screenshot desktop/mobile esaminati. Nessun accesso al DB o commit/push/merge. **Prossimo passo:** riscontro visivo nell'app; JAR da ricompilare e riavviare nel flusso Musina Avvio Completo. [Dettagli](UI.md#palette-colori).

## Palette richiesta — 30 novembre 2026

**Completato e verificato:** applicati i cinque colori forniti dall'utente a CSS, tema Material UI e grafici, con superfici derivate dal verde secondario, accento nella navigazione e testo scuro sui colori chiari. TypeScript, 18 test frontend, build Vite e 2 test Playwright layout con API simulate superati; screenshot desktop/mobile esaminati e contrasti testuali principali almeno 4,67:1. Nessun intervento su DB/backend, nessun commit/push/merge. **Prossimo passo:** riscontro visivo nell'app; ricompilazione e riavvio necessari nel flusso JAR. [Dettagli](UI.md#palette-colori).

Stato al 27 novembre 2026: bootstrap accettato al commit `4acc94d`, verificato su Windows e CI Linux. Nuovo incarico esplicito persone/conti/gruppi implementato e verificato localmente su `dev`, anticipando le sole anagrafiche degli incrementi 2 e 4. Il resto degli incrementi 2–8 rimane progettato. Campioni locali preservati e non usati. Le precedenti autorizzazioni Git riguardavano il bootstrap; nessun nuovo commit, push o merge autorizzato per le anagrafiche.

Per ordine dell'utente lo sviluppo prosegue su `dev`, ribasato su master (`4acc94d`), versione di bootstrap accettata e verificata anche in CI Linux. Modifiche locali preservate; nessun nuovo commit o push nel riallineamento. Ogni incremento richiede ambito circoscritto e aggiornamento di questo documento e di [STATUS.md](STATUS.md). «Completato» significa criteri soddisfatti e prove eseguite con esito registrato; mantenere separati progettazione, implementazione e verifica. Per tutte le nuove API: casi autenticato, non autenticato, permesso insufficiente e risorsa di altra famiglia. Le prove bancarie usano fixture sintetiche conformi a layout realmente osservati.

## 1. Bootstrap eseguibile

**Run/Stop Java richiesti dall'utente:** Musina Avvio Completo convertito da run Gradle a JAR Application, con preparazione Gradle finita prima del lancio e browser su evento di applicazione pronta. Stop agisce sul Java, DB e dati conservati; CLI start e compound di sviluppo rimangono disponibili. Verificati build (39 backend, 18 frontend), 6 browser su JAR/DB effimero e porta liberata dopo stop, XML e dipendenze di prepareRun. Click e browser visivo nell'IDE non automatizzati. **Prossimo passo:** fermare l'eventuale vecchia esecuzione Gradle e provare Run/Stop/Debug della configurazione JAR. Nessuna modifica al DB locale o pubblicazione. [Dettagli](verification/start.md).

**Rifiniture su `dev`:** configurazione composta IntelliJ **Musina** con preparazione PostgreSQL/dipendenze prima dell'avvio; DevTools 4.2.0 solo in sviluppo, riavvio dopo aggiornamento delle classi compilate. Build locale ripetuta: 8 test backend e 4 frontend passati; riavvio DevTools osservato e assenza nel JAR verificata. XML e riferimenti delle configurazioni validati; click e auto-build IntelliJ da verificare. Correzioni CI pubblicate su master: selettore Corretto `25`, cleanup senza `.env` e download checksum con redirect. CI remota **verificata con esito positivo** su master, commit `4acc94d`: [esecuzione 45992322463](https://github.com/A55enz10/musina/actions/runs/45992322463). Superati setup Java/Node, integrita del Wrapper, build e test su Ubuntu 24.04, PostgreSQL isolato, smoke browser del JAR e cleanup. Accettazione: avvio unico nell'IDE, riavvio backend dopo compilazione, pipeline completa verde; non considerare superata la CI prima dell'esito remoto.

**Stato:** completato e verificato su Windows: 8 test backend, 4 frontend, smoke browser del JAR e del proxy di sviluppo, build da copia pulita dei sorgenti con dipendenze bloccate. **Dipendenze:** autorizzazione ricevuta; JDK 25, Node e Docker disponibili, versioni verificate su registri ufficiali e nella build; nessun campione bancario necessario. [Evidenze e limiti](verification/bootstrap.md): CI remota/Linux verificata sul commit `4acc94d`; click IntelliJ non verificato, configurazioni condivise presenti e task corrispondenti provati da CLI.

**Risultato:** un utente accede e vede una pagina italiana che verifica il collegamento al backend; sviluppo e build riproducibili. Incarico operativo in [BOOTSTRAP_TASK.md](BOOTSTRAP_TASK.md).

**Accettazione:**

- Un progetto IntelliJ, `backend/`, `frontend/`, Wrapper radice e PostgreSQL locale tramite Compose; migrazioni Flyway all'avvio.
- Avvii backend/frontend separati da IntelliJ con configurazioni `.run/` condivisibili, senza segreti o percorsi personali; proxy `/api` funzionante.
- Accessi individuali persistenti, provisioning controllato senza signup pubblico, controlli di famiglia e CSRF, pagina protetta e logout; due famiglie sintetiche nei test.
- Ruoli membro/amministratore: gestione contabile condivisa per entrambi, gestione degli accessi riservata all'amministratore; nessun ruolo di sola consultazione. Il ruolo non limita la visibilità dei conti nella famiglia.
- Un comando radice esegue verifiche e produce il pacchetto Boot con React; avvio del pacchetto con UI/API allo stesso indirizzo senza dev server Node.
- Test essenziali e CI automatica; guida da ambiente pulito Windows e procedura Linux/CI, prerequisiti e versioni effettive registrati.

**Prove:** integrazione PostgreSQL reale e Flyway su DB vuoto e al riavvio; login/logout e autorizzazioni/CSRF, accesso del membro alle funzioni condivise implementate e diniego della gestione accessi ai non amministratori; frontend con backend disponibile/indisponibile; smoke browser del flusso autenticato; build e smoke del pacchetto completo, inclusi errori `/api` e rotta SPA. Nessuna prova può essere dichiarata eseguita solo perché è stata scritta in CI.

## Anagrafiche persone, conti e gruppi — incarico anticipato

### Avvio unico Gradle/IntelliJ — rifinitura richiesta

Implementati `gradlew.bat start` e **Musina Avvio Completo**: setup locale conservativo, Docker pronto, PostgreSQL avviato o riusato con attesa healthcheck, compilazione incrementale backend/frontend, avvio JAR e apertura automatica URL dopo risposta del server. Provato l'avvio reale su 8080 con DB già esistente e Docker disponibile; verificati task e configurazioni XML. Apertura GUI richiesta dall'utente; click IntelliJ e avvio del motore Docker da spento non verificati in questa prova. Server della prova successivamente arrestato su richiesta per liberare la 8080; PostgreSQL preservato. Nessun reset del database, commit o push. [Verifica e limiti](verification/start.md).

Preparata prova da tutto spento: PostgreSQL, Docker Desktop e daemon Gradle del progetto arrestati; porte 8080/5173/15432 chiuse, volume preservato. In attesa della prova utente con Musina Avvio Completo.

### Anagrafiche

**Struttura UI richiesta e implementata:** header con soggetto autenticato, famiglia e ruolo; navigazione laterale Conti/Persone/Gruppi; area centrale per contenuti e editor. Mobile con menu a cassetto, focus controllato ed Escape. Verificati 8 test frontend e 2 test Playwright del layout (API simulate), viewport desktop/mobile, TypeScript, build e JAR aggiornato. DB e API invariati. [Specifica UI](UI.md). Prossimo passo: revisione visiva dell'utente mediante riavvio di Musina Avvio Completo; nessuna pubblicazione autorizzata.

**Autorizzato esplicitamente il 27 novembre 2026**, oltre il bootstrap, con sviluppo su `dev` e senza commit/push/merge. Anticipa le sole anagrafiche degli incrementi 2 e 4; nessuna importazione, report o IA.

**Implementato:** persona distinta dagli accessi e appartenente alla famiglia; conti personali con un titolare, cointestati con almeno due; gruppi di persone e conti diretti; risoluzione dinamica backend dei soli personali tramite persona, cointestati solo espliciti, unione distinta. Composizione corrente su tutto lo storico, archiviazione reversibile senza perdita di associazioni. Migrazione V2 con FK composite e cardinalità differita dei titolari; V1 immutata. API protette e UI Conti/Persone/Gruppi con anteprima backend. [Decisione](decisions/0005-persons-account-groups.md), [contratto](api/CONTRACT.md).

**Verificato:** build coordinata, 16 test backend e 8 frontend passati; test anagrafiche ripetuti dopo rafforzamento della concorrenza con snapshot obsoleto. Migrazione da V1 e riavvio Flyway idempotente su database sintetici isolati, inclusione dinamica, cointestati espliciti, deduplica, persistenza/modifica, archiviazione, CSRF e isolamento famiglia via HTTP e FK SQL. Prova browser e limiti in [verifica anagrafiche](verification/accounts.md).

**Verifica browser completata:** 2 test passati su JAR con database effimero, incluso flusso persone → titolari → gruppo dinamico → cointestato esplicito → archiviazione → ricaricamento, con layout mobile. V2 applicata anche al solo database locale Musina; login/logout passato, nessuna nuova anagrafica locale creata. CI remota delle nuove modifiche non eseguita.

**Prossimo passo:** revisionare l'anagrafica prima di autorizzare nuove attività o pubblicazione. Importazioni, report e IA restano non autorizzati da questo incarico.

## 2. Un conto MPS → importazione → movimenti → primo grafico

**Incarico import successivamente autorizzato e implementato:** `BankFileImporter` condivisa e classi distinte per MPS conto XLSX, Quickard XLSX e QIF Bank italiano. Tutte le fonti confermate MPS dall'utente. Nuova V3 per originali, righe sorgenti, movimenti e provenienza; anteprima/conferma/eliminazione protette e atomiche; reupload idempotente; consultazione paginata con data selezionabile. Sovrapposizioni e mescolanza di tracciati bloccate, senza deduplicazione euristica. Sei campioni letti localmente con esito valido, nessun dato reale persistito, cartella ignorata con zero file tracciati. [Evidenze](verification/imports.md).

**Frontend arricchito su richiesta:** Material UI ed ECharts integrati; il grafico mostra solo gli esiti di validazione delle righe e non completa il report mensile previsto sotto. Verificati 33 test backend, 11 frontend e 5 browser, incluse sicurezza/CSP. **Incremento 2 parzialmente completato:** classificazione manuale, mese di monitoraggio, grafico monetario e confronto avanzato restano futuri; nessun report o IA autorizzato da questo incarico. Importazione PDF da decidere; Zustand 5.1.0 confermato e integrato per le sole preferenze UI. Prossimo passo: riavvio locale con V3 e prova utente; nessun commit/push/merge.

### Rifinitura frontend import e preferenze (27 novembre 2026)

**Implementato:** revisione login, header/menu, anagrafiche, importazioni e movimenti con Material UI; stepper Carica/Controlla/Conferma, selezione file in italiano, checkbox esplicite, tabelle e filtri data. ECharts limitato agli esiti delle righe. Zustand persistente per sezione/conto/filtri, separato per utente e famiglia; validazione dello stato browser, fallback in memoria e controllo del conto sulle API correnti. Nessuna persistenza locale dei dati contabili.

**Verificato:** 15 test frontend e 6 browser su DB effimero, build/packaging finale; 33 test backend nella build completa della stessa attività. Compresi reload, isolamento utente/famiglia, conto rimosso, storage corrotto/disabilitato, import QIF sintetico completo, layout desktop/mobile e CSP. Nessuna modifica a migrazioni, API o DB locale in questa rifinitura. Nessun commit/push/merge. **Prossimo passo:** prova utente tramite Musina Avvio Completo; matching avanzato, PDF e grafici contabili restano fuori da questo incarico.

### Riepilogo mensile di conti e gruppi (27 novembre 2026)

**Implementato su nuovo incarico esplicito:** click sul nome apre torta delle uscite, periodo modificabile, scelta data e frecce per mesi di calendario. Default mese piu recente presente nei movimenti confermati. Mancando ancora classificazioni, un solo settore Da classificare; entrate e variazione di cassa separate, nessuna natura economica dedotta dal segno. API read-only di conto/gruppo, aggregazioni NUMERIC complete e resolver condiviso per il perimetro, archiviati inclusi e senza duplicati. Nessun dato derivato persistito o nuova migrazione.

**Verificato:** 36 test backend, 18 frontend, 6 browser. Totali oltre una pagina, anteprime escluse e mese aggiornato dopo cancellazione, gruppo dinamico/cointestati/archiviati/composizione modificata, date mancanti, autorizzazioni e filtri, cambio anno/bisestili, mesi vuoti, periodo personalizzato, SVG, mobile e CSP. [Dettagli](decisions/0008-monthly-cash-summary.md).

**Rimane progettato:** categorie e split persistenti, classificazione manuale, compensazione rimborsi, natura economica, confronto avanzato trasferimenti, grafici di categorie nette negative e report completi. Il riepilogo non completa questi criteri dell'incremento 2 e non certifica copertura o saldi. Prossimo passo: prova utente dopo riavvio; nessun commit/push/merge.

**Progettazione iniziale:** il flusso conto/file, anteprima, conferma atomica e movimenti e stato successivamente implementato nell'incarico sopra. La provenienza MPS e stata confermata dall'utente e i campioni XLSX/QIF letti localmente; report e IA rimangono futuri.

**Punto registrato, non bloccante per il bootstrap — DATE-MIX (completamento in 6):** definire il comportamento predefinito quando un report comprende conti con tipi di data diversi. Mostrare chiaramente conti/date non disponibili, evitare fallback silenziosi o esclusioni nascoste, preservare coerenza tra filtro, grafico e drill-down. Prove: gruppo con data contabile/valuta su un conto e sola data operazione su un altro; cambiare data non altera copertura o riconciliazione.

**Stato:** progettato, completamento dipendente dalla validazione del tracciato MPS sui campioni disponibili ed eventuali integrazioni. **Dipendenze:** 1; fonte/tracciato MPS confermati e fixture revisionata; revisione delle convenzioni minime data/valuta/segni in DOMAIN.md.

**Risultato:** un primo conto produce dati consultabili dall'export reale supportato, senza IA.

**Accettazione:**

- Creazione conto; adapter MPS per il layout documentato, upload protetto, anteprima con righe valide/escluse/errori e conferma atomica.
- Errori bloccanti su una o più righe impediscono la conferma dell'intero batch, con righe e motivi visibili; nessuna modalità di importazione delle sole righe valide. Ripetere la validazione dopo la risoluzione; distinguere errori da classificazioni mancanti e righe informative del layout.
- Conservazione protetta e persistente dell'originale collegato al batch, recuperabile con autorizzazione sulla famiglia; esclusione da Git, log e richieste IA. Documentare un'esportazione manuale locale del DB e degli originali per l'uso con dati reali; nessun sistema automatico di backup. Rifinitura e verifica funzionale essenziale nell'incremento 8.
- Conto e movimenti in EUR; acquisti in altra valuta importati per l'addebito bancario in euro. Nessuna conversione automatica o interpretazione di importi non EUR come euro.
- Provenienza riga→movimento e idempotenza del file esatto già presenti; nessuna unicità data/descrizione/importo. Per sovrapposizioni ancora non risolvibili bloccare la conferma con spiegazione.
- Elenco movimenti paginato, filtri conto/periodo e scelta della data disponibile (inizialmente contabile, dove presente), categoria manuale iniziale e indicazione non classificati; nessuna regola creata implicitamente.
- Import confermabile con classificazione mancante se i dati bancari sono validi; movimenti nei totali di cassa e in «Da classificare» con quantità/importi, completabili in seguito. Nessuna attribuzione automatica a consumi o redditi per il solo segno.
- Primo grafico mensile entrate/uscite con distinzione cassa/economico, natura da chiarire visibile e drill-down; trasferimenti sospetti non nascosti. Copertura e saldi non ancora verificabili mostrati come tali.

**Prove:** parsing numerico/date in locale Windows e CI Linux; import con due righe identiche, reupload e retry della conferma; file con righe valide e almeno una riga bancaria invalida che non produce alcun movimento attivo, poi conferma completa dopo risoluzione e nuova validazione; errori senza scritture parziali; import confermato con non classificati presenti nei totali e nella relativa sezione senza doppio conteggio, successiva classificazione senza variazione dei totali di cassa; cambio data con coerenza fra filtro, grafico e drill-down; nessun payload bancario nei log. I test di layout non precedono l'evidenza del tracciato.

## 3. Robustezza importazioni e riconciliazione

**Stato:** progettato. **Dipendenze:** 2; esempi sovrapposti e semantica dei saldi MPS disponibili o assenze documentate.

**Risultato:** aggiornare e correggere uno storico mantenendo identità e saldi spiegabili.

**Accettazione:**

- Sovrapposizioni, occorrenze identiche e matching con evidenze; ambiguità risolte dall'utente, nessuna deduplicazione distruttiva.
- Copertura per conto/intervallo con evidenza, criterio temporale e lacune; cambio data della vista senza estendere la completezza alle altre date. Riconciliazione separata, con riferimento contabile, tipo saldo e scarto esatto oppure «non verificabile» motivato.
- Mese iniziale di monitoraggio configurabile per conto: segnalare periodi mancanti da quel mese, senza richieste anteriori. Non filtrare i movimenti né attribuire completezza in base alla configurazione; nei gruppi distinguere periodi non monitorati, mancanti e copertura dimostrata per conto.
- Annullamento come eliminazione completa del batch, originale, righe e movimenti/dati derivati esclusivi; nessun soft delete o batch «Annullato» conservato. Preservare movimenti sostenuti da altre importazioni e regole riutilizzabili, ricalcolare report/copertura/saldi. Un successivo upload segue il normale flusso di nuova importazione.
- Concorrenza per conto gestita e preview obsolete rifiutate; limiti XLSX, gestione dei file e retention documentate prima di dati reali persistenti.
- Originali e collegamenti integri per le importazioni presenti; rimozione dell'originale quando si elimina il batch. Nessuna cancellazione implicita o modifica automatica dello storico per un aggiornamento dell'adapter; riprocessamento distinto con confronto e conferma.

**Prove:** sovrapposizioni totali/parziali, tre occorrenze contro due, righe riordinate/modificate, ID fonte non univoci; due conferme concorrenti; rollback per errore simulato. Eliminazione che rimuove batch, originale e dati esclusivi senza residui applicativi nascosti; movimenti condivisi e relative classificazioni conservati; nuovo upload dopo eliminazione, retry e risposta IA tardivi senza ricreazione del batch. Periodo senza movimenti, scarto nullo/non nullo e saldo disponibile non usato nella riconciliazione contabile; file malformati/espansione eccessiva.

Per il monitoraggio: conto da gennaio 2025 senza avvisi per mesi precedenti, lacune da gennaio segnalate, modifica del mese senza perdita o esclusione di movimenti, gruppo con mesi iniziali diversi senza falsa attestazione di completezza.

## 4. Quickard, gruppi e trasferimenti

**Stato:** progettato, adapter dipendente dalla validazione del campione denominato Quickard ed eventuali integrazioni. **Dipendenze:** 3; fonte/tracciato e significato di `DATA OP.` verificati; revisione delle convenzioni di perimetro e matching.

**Risultato:** consultare insieme conto e prepagata, riconoscendo le ricariche senza duplicare le spese.

**Accettazione:**

- Adapter Quickard modulare, con gestione delle operazioni del mese precedente; conti wallet configurabili anche senza adapter automatico dedicato.
- Gruppi di persone e conti già anticipati nell'incarico anagrafiche: nessun annidamento, conti personali dinamici tramite persone, cointestati espliciti, unione per ID distinta. Riutilizzare il resolver backend. Composizione corrente su tutto lo storico; timestamp come metadati. Personale/comune/famiglia restano nomi dei gruppi configurabili dall'utente, senza flag aggiuntivi sui movimenti.
- Collegamento automatico dei giroconti solo se univoco e sostenuto da riferimenti affidabili ai conti; data/importo da soli insufficienti. Casi dubbi «Da verificare» con conferma manuale, provenienza automatica visibile e correggibile; conto esterno al report separato, singolo lato/controconto ignoto espliciti.
- Commissioni separate, anche tramite split documentato di un addebito aggregato; collegamenti mai ottenuti creando movimenti sintetici.

**Prove:** conto in due gruppi non duplicato; conto aggiunto al gruppo incluso anche nei periodi precedenti alla data di inserimento della relazione, conto rimosso escluso dall'intero report del gruppo, senza modificare i movimenti del conto; data di inserimento persistita ma priva di effetti sui totali. Giroconto univoco con riferimenti affidabili collegato automaticamente; stessa data/importo senza riferimenti o candidati multipli lasciati da verificare; correzione del collegamento automatico. Ricarica, bonifico a fornitore, un solo lato, mese/anno a cavallo, commissione documentata/non documentata; annullamento di un lato; Quickard con righe precedenti che non attestano copertura dell'intero mese precedente.

## 5. Regole ed esercenti riutilizzabili

**Punto registrato, non bloccante per il bootstrap — CATEGORY-NATURE:** categoria con natura economica predefinita, ereditata quando si assegna la categoria per evitare una doppia classificazione manuale. Definire precedenza di sottocategoria/override e protezione delle scelte già confermate; variazioni del default sullo storico con anteprima. Prove: una sola assegnazione imposta categoria e natura, override manuale/split non sovrascritti.

**Stato:** progettato. **Dipendenze:** 4; revisione delle precedenze e della tassonomia; categorie manuali minime da 2 e split tecnici da 4.

**Risultato:** ridurre il lavoro ripetitivo mantenendo il controllo sulle classificazioni.

**Accettazione:**

- Categorie/sottocategorie modificabili, normalizzazione esercenti e alias persistenti; storico preservato quando una categoria è disattivata.
- Correzione singola e salvataggio regola come azioni distinte; esempio Dolci Fate riusato senza IA; Amazon non categorizzato con certezza dal solo nome.
- Regole con precedenze e conflitti espliciti; applicazione allo storico con preview, controllo versione e conferma, escludendo manuali confermati.
- Split generali con importi esatti e somma invariata; stato/provenienza di classificazione visibili; riavvio dell'app non perde regole.

**Prove:** persistenza dopo riavvio, precedenze e conflitti, cambio alias senza fusioni indebite, manuale non sovrascritto (inclusi split), applicazione su preview obsoleta, arrotondamenti/ripartizioni invalidi rifiutati, edit singolo che non genera regole, categorie disattivate.

## 6. Report completi

**Punto registrato, non bloccante per il bootstrap — NEGATIVE-CHARTS:** scegliere e verificare grafici compatibili con categorie nette negative per rimborsi. Nessuna trasformazione in valore assoluto o azzeramento; metriche e drill-down devono coincidere. Prove: categoria a -30 euro, periodo con soli rimborsi e confronto con categorie positive; evitare rappresentazioni che richiedono valori tutti positivi.

**Stato:** progettato. **Dipendenze:** 5; revisione delle proposte residue di ADR 0003, formule e dettagli di collegamento dei rimborsi/rettifiche; qualità dati da 3 e trasferimenti da 4. EUR esclusivo, PAC separato dai consumi, rata mutuo intera e rimborsi degli acquisti nel periodo del rimborso già confermati.

**Risultato:** leggere i flussi familiari e risalire a ogni movimento e alla fonte.

**Accettazione:**

- Report per conto/gruppo, mese/anno/intervallo personalizzato; categorie, andamento mensile, confronto entrate/uscite con consumi e altre uscite separati.
- Riepilogo mensile con entrate, uscite comprensive di rata mutuo e PAC e differenza, con dettaglio separato; giroconti interni esclusi. Caso approvato 3.000 entrate, 1.000 spese ordinarie, 800 mutuo e 200 PAC → 2.000 uscite e 1.000 differenza. Non confondere la differenza con saldo bancario o patrimonio.
- Entrate complessive comprensive di redditi e altre entrate, con dettaglio distinto: disinvestimenti o prestiti ricevuti inclusi nel totale, senza calcolo di rendimenti/plusvalenze o debiti residui. Formule `I=R+A`, `Uᵣ=C+O`, `D=I-Uᵣ`; rimborsi a riduzione delle spese e trasferimenti separati. Verificare stipendio 3.000 e disinvestimento 500 → totale 3.500, senza doppio conteggio del dettaglio.
- Viste economiche e di cassa esplicitamente etichettate; trasferimenti di perimetro/incompleti, non classificati, anomalie e copertura visibili.
- Data di riferimento selezionabile fra quelle disponibili, indicata nella vista e preservata nel drill-down con gli stessi filtri/quote della misura; nessuna duplicazione per gruppi o split. Segnalare date assenti, completezza non dimostrata sulla data selezionata e mesi zero distinti da mesi non noti; nessun fallback silenzioso fra date.
- PAC in «Investimenti / Versamenti PAC», incluso nelle uscite di cassa e separato dai consumi, senza quote, rendimenti o valorizzazione. Mutuo come unica uscita «Mutuo / Rata» per l'importo totale, senza distinzione capitale/interessi, stato provvisorio o richiesta di scomposizione. Rimborsi degli acquisti a riduzione della categoria originaria nel periodo della propria data selezionata, senza modificarne il periodo d'acquisto né conteggiarli come reddito; ammesse categorie nette negative.

**Prove:** identità `Δ = R - C - O + A + Tᵢ + Tₚ + T? + N`; esempi numerici di DOMAIN.md; rata mutuo conteggiata una sola volta per intero senza generare componenti o avvisi di scomposizione; trasferimenti a cavallo mese, rimborsi maggiori dei consumi del mese, split e categorie mancanti, cambio perimetro, estremi intervallo/anno bisestile, assenza conversioni valutarie, uguaglianza tra grafici e drill-down dopo import/annullamento. Movimento contabilizzato in febbraio con valuta in gennaio visibile nel mese corretto per ciascuna vista; date non disponibili e gruppo con disponibilità eterogenea segnalati; riconciliazione contabile invariata al cambio della visualizzazione.

## 7. Suggerimenti IA

**Punto registrato, non bloccante per il bootstrap — AI-BACKGROUND:** generazione dei suggerimenti in background dopo la conferma persistita dell'importazione, con stato visibile; import e risposta di conferma non attendono l'inferenza. Definire esecuzione locale, retry limitati e idempotenza senza broker; cancellazione del batch e risposte tardive non ricreano dati eliminati. Prove: Qwen lento/spento, retry, batch eliminato durante l'inferenza e nessuna chiamata duplicata per casi risolti. Nessuna infrastruttura IA da implementare nell'incremento 1.

**Stato:** progettato; Qwen su questo PC Windows, insieme a Musina, confermato; runtime/modello da scegliere. **Dipendenze:** 5 e 6; verifica delle risorse della macchina, runtime, modello/versione/quantizzazione, trattamento dati locali, abilitazione e limiti di risorse; contratto della porta e dati minimi revisionati. Fonti e limiti in ARCHITECTURE.md, decisione in ADR 0004.

**Risultato:** assistenza opzionale per gli irrisolti senza perdita di operatività o controllo.

**Accettazione:**

- Regole prima dei suggerimenti; riuso persistente delle associazioni e nessuna nuova chiamata per Dolci Fate già risolto.
- Quando l'IA è abilitata, generazione automatica dopo ogni importazione confermata sui soli casi rimasti irrisolti, senza pulsante obbligatorio per avviarla. Nessuna chiamata su sola anteprima, batch fallito o reupload senza nuovi casi; errore IA senza effetti sulla conferma bancaria. La generazione automatica non equivale all'accettazione dei suggerimenti.
- Adapter sostituibile fuori dal dominio; modalità disabilitata senza credenziali; errori del provider non fermano import/report.
- Adapter iniziale verso Qwen locale, endpoint raggiungibile dal solo backend in rete controllata; nessun fallback cloud. Installazione e configurazione runtime nell'incremento 7 dopo verifica hardware e modello, senza renderli prerequisiti del bootstrap o delle funzioni contabili.
- Payload minimo ripulito, nessun estratto/IBAN/identificativo, nessuna descrizione reale integrale; testo non affidabile separato dalle istruzioni, risposta validata con categorie ammesse.
- Conferma/correzione o rifiuto utente, anche in blocco su più movimenti selezionati, senza applicare suggerimenti obsoleti; nessuna modifica autonoma di importi/date/saldi, manuali protetti. La conferma delle categorie non crea regole o associazioni riutilizzabili: «Ricorda questa associazione» come azione separata; limiti di chiamate/costo.

**Prove:** provider finto locale per timeout, indisponibilità, schema/categoria invalida e injection nella descrizione; verifica dei dati effettivamente inviati e dei log; avvio automatico dopo conferma solo se abilitata e su irrisolti, nessuna chiamata in anteprima o su batch fallito; niente duplicazione di chiamate su retry/reupload con suggerimento valido, errore IA che preserva import e consultazione. Nessuna chiamata se regola applicabile; nessuna sovrascrittura manuale; applicazione usabile senza IA. Provare anche il runtime Qwen effettivo con dati sintetici per qualità delle categorie italiane, risposta strutturata, latenza e memoria sull'hardware scelto; distinguere questi risultati dai test simulati. Runtime spento/modello assente senza blocco dell'applicazione e senza richieste cloud.

Verificare inoltre conferma/correzione multipla limitata ai movimenti selezionati, nessuna regola creata implicitamente, manuali e split protetti, suggerimenti obsoleti su movimenti modificati/eliminati non applicati e accessi fuori famiglia negati.

## 8. Rifinitura mobile, deployment, backup e ripristino

**Stato:** progettato. **Dipendenze:** 1–7 (7 completo anche nella modalità IA disabilitata); avvio per uso ordinario su questo PC Windows e politiche operative scelte prima dell'uso con dati reali. Linux è portabilità futura/CI, non una destinazione di deployment richiesta.

**Risultato:** prima versione familiare utilizzabile e recuperabile sulla macchina locale.

**Accettazione:**

- UI già responsive dai primi incrementi, ora verificata sui percorsi import/correzione/report da smartphone e desktop, con tastiera, focus, contrasto ed errori leggibili.
- Pacchetto Boot con React e PostgreSQL avviabili sul PC locale, con possibilità di container applicativo e DB locali, versioni bloccate, DB privato, health minimale, segreti esterni, limiti upload/login e diagnostica priva di dati bancari. Link locale condivisibile nella rete domestica per desktop/smartphone, accesso autenticato e ingresso LAN configurato esplicitamente; nessuna esposizione Internet o pubblicazione di DB/runtime IA. Hosting online futuro fuori dall'incarico locale.
- Se IA abilitata, runtime Qwen su questo stesso PC, processo/container secondo scelta da completare; endpoint non pubblico, risorse e modello documentati. Provare anche l'applicazione con runtime spento, senza invii a servizi cloud.
- Procedura riproducibile di avvio, aggiornamento e gestione migrazioni/rollback applicativo sulla macchina locale; nessun server remoto da predisporre o downgrade distruttivo dello schema dato per scontato.
- Semplice backup manuale del DB e degli originali in un percorso scelto dall'utente, con istruzioni essenziali di esportazione/reimportazione. Nessun backup giornaliero automatico, rotazione a 30 copie, piano di disaster recovery o obiettivo RPO/RTO; gestione delle copie manuale. Coerenza fra DB e originali ed esclusione da Git.

**Prove:** smoke end-to-end su layout mobile e desktop, apertura del link da un secondo dispositivo nella LAN con login, sessione, navigazione e richieste API corrette, senza indirizzi localhost codificati nel frontend; avvio locale del pacchetto completo, eventuale container locale, riavvio e persistenza, DB/runtime IA non esposti. Verifica funzionale minima di esportazione e reimportazione su un piccolo insieme sintetico con un originale collegato, senza simulare perdita dell'ambiente. Eventuali prove Linux in CI attestano portabilità, non un deployment richiesto.
