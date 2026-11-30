# Musina

La classificazione visibile è una sola categoria: giroconti, stipendi e altre causali riconosciute sono automatici; POS/carte e bonifici ordinari vengono affinati tramite riconoscimento dell'esercente/riferimento o scelta manuale. Puoi inserire Parole chiave per scegliere quali occorrenze raggruppare. Salva riguarda una sola voce; Salva tutte le occorrenze simili (N) applica e ricorda la regola. Ricalcola riconoscimento aggiorna l'anteprima. [Flusso e limiti](docs/decisions/0021-manual-keywords.md).

Il dizionario merceologico a DB contiene le 15 categorie principali richieste, senza sottocategorie. **Gestisci categorie** permette aggiunta e rimozione: cancellazione se inutilizzate, non selezionabili se già assegnate, con storico conservato. V10 riporta le assegnazioni delle precedenti sottocategorie alla categoria principale. [Catalogo e regole](docs/decisions/0018-similarity-flat-categories.md). Il marchio usa sempre il wordmark GOLD fornito.

Disponibili anche categorie merceologiche personalizzate per POS/carte: comando Categoria POS sul movimento e torta filtrabile tramite Categorie POS/carte. Assegnazione manuale confermata, riferimento sorgente Quickard preservato; nessuna regola automatica dedotta dall'esercente. [Dettagli](docs/decisions/0015-pos-merchant-categories.md).

Contabilità familiare in italiano, locale su Windows, con interfaccia responsive. **Implementati bootstrap, anagrafiche e primo import MPS:** persone distinte dagli accessi, conti con titolari, gruppi, anteprima e conferma di XLSX/QIF, originali protetti e movimenti. Material UI per i componenti e Apache ECharts per i grafici. Disponibile il riepilogo mensile di cassa per conti/gruppi e la scelta manuale del tipo bancario; categorie economiche, report contabili completi, Qwen e IA restano futuri.

## Avvio da IntelliJ IDEA

Prerequisiti: JDK 25, Node (provato 22.19.0 con npm 10.9.3), Docker Desktop installato con engine Linux. Nessun Gradle globale richiesto. Versioni ed evidenze: [verifica del bootstrap](docs/verification/bootstrap.md).

1. Apri la **radice** come progetto Gradle (settings.gradle). Seleziona JDK 25 sia come Project SDK sia in **Settings → Build Tools → Gradle → Gradle JVM**; usa il Wrapper.
2. Seleziona **Musina Avvio Completo**, ora di tipo **JAR Application**, e premi **Run** (oppure **Debug**). Prima viene eseguita automaticamente **Musina Preparazione Completa**: Gradle `prepareRun` prepara la configurazione locale, avvia o riusa PostgreSQL e compila il JAR con backend e frontend. Questa fase termina; IntelliJ avvia poi direttamente `java -jar backend/build/libs/musina.jar`, usando il JDK del progetto.
3. Quando Spring ha completato l'avvio, si apre **http://127.0.0.1:8080** (o la porta configurata). Il processo attivo nella finestra Run è Java: **Stop** arresta Musina e libera la porta; **Rerun** ripete preparazione e avvio. PostgreSQL, Docker e i dati restano disponibili. Il browser resta aperto. Le credenziali sono nella `.env` locale: leggile nell'editor e non condividerle.

La configurazione abilita `MUSINA_OPEN_BROWSER=true`; impostalo a `false` negli environment della configurazione se non vuoi l'apertura automatica. Negli avvii Java ordinari la funzione è disabilitata per default. L'URL usa la porta effettivamente assegnata al server e si apre solo dopo `ApplicationReadyEvent`, mai da un task in attesa.

Se la vecchia esecuzione Gradle è ancora attiva, fermala una volta e riseleziona **Musina Avvio Completo**. Le configurazioni condivise sono in `.run/`; se IntelliJ mostra ancora il tipo Gradle, ricarica il progetto. Il compound di sviluppo separato rimane disponibile.

Dal terminale puoi ottenere lo stesso avvio diretto, in due passi:

   ~~~powershell
   . .\scripts\use-java25.ps1
   .\gradlew.bat prepareRun
   & "$env:JAVA_HOME/bin/java.exe" -jar backend/build/libs/musina.jar --musina.open-browser=true
   ~~~

Il primo script seleziona JDK 25 solo per la sessione; il PATH di questa macchina punta ancora a Java 8. `prepareRun` termina senza avviare il server; il comando Java successivo rimane in primo piano e si arresta con Ctrl+C. Esegui Java solo se la preparazione è riuscita. Il setup preserva `.env` e non stampa segreti. Le verifiche complete rimangono in `build`.

Come alternativa CLI resta `gradlew.bat start`: questo comando mantiene intenzionalmente il launcher Gradle/Node fino allo stop e non è più usato da **Musina Avvio Completo** nell'IDE. La porta segue `MUSINA_PORT`, predefinita 8080.

Per lo sviluppo con aggiornamento immediato React e DevTools è ancora disponibile il compound **Musina**: esegue **Musina Preparazione**, poi **Musina Backend** e **Musina Frontend** insieme; apri **http://127.0.0.1:5173**. **Musina Avvio Completo** usa invece il frontend compilato nel JAR: le modifiche diventano disponibili al successivo avvio completo. Non avviare contemporaneamente i due flussi sulla stessa porta backend.

Alternativa di sviluppo nel terminale, dopo `gradlew.bat dbUp`, in due schede distinte:

~~~powershell
. .\scripts\use-java25.ps1
.\gradlew.bat :backend:bootRun
~~~

~~~powershell
cd frontend
npm ci
npm run dev
~~~

Backend 127.0.0.1:8080, frontend 127.0.0.1:5173 con proxy /api; PostgreSQL solo 127.0.0.1:15432, database e ruolo musina_dev, volume Compose dedicato musina_musina_pgdata. Il provisioning avviene solo se il database Musina è vuoto; il riavvio non ricrea utenti o cambia password. Dopo il primo avvio puoi rimuovere da .env le tre proprietà MUSINA_BOOTSTRAP_*, conservando privatamente le credenziali. Non eliminare il volume per ripetere il setup.

Fermare Docker o usare docker compose down conserva il database nel volume nominato. Per riavviarlo usa la configurazione **Musina PostgreSQL** o il task dbUp. Eliminare esplicitamente il volume (anche tramite down con opzione -v) cancella i dati: non è un normale comando di arresto.

## Aggiornamento durante lo sviluppo

Con la configurazione **Musina** attiva:

- **React/TypeScript/CSS:** salva il file; Vite aggiorna il browser tramite HMR/Fast Refresh. Alcune modifiche richiedono un ricaricamento completo della pagina.
- **Java:** Spring Boot DevTools riavvia il backend quando cambiano le classi compilate. Dopo il salvataggio usa **Build → Build Project** (`Ctrl+F9`), mantenendo la build IntelliJ delegata a Gradle (**Build and run using: Gradle**), oppure esegui `:backend:classes` da Gradle. Il solo salvataggio Java non compila automaticamente.
- Per compilare automaticamente al salvataggio, abilita **Settings → Build, Execution, Deployment → Compiler → Build project automatically** e **Settings → Advanced Settings → Compiler → Allow auto-make to start even if developed application is currently running**. Sono preferenze locali dell'IDE, non imposte ai collaboratori; il relativo flusso va verificato nel proprio IntelliJ.
- Dopo il riavvio del backend potrebbe servire un nuovo login: le sessioni sono in memoria. Il database rimane persistente. Modifiche a dipendenze/build richiedono un riavvio manuale; per nuove migrazioni Flyway riavvia il backend e non modificare migrazioni già applicate.

DevTools è una dipendenza esclusivamente di sviluppo, esclusa dal JAR distribuibile. Le sue impostazioni automatiche sono disabilitate (`spring.devtools.add-properties=false`) per preservare errori senza stack trace e sessioni in memoria. Il pacchetto avviato con `java -jar` non offre hot reload. Per fermare lo sviluppo, arresta entrambe le schede Backend e Frontend; PostgreSQL resta nel container e conserva i dati.

## Build e verifiche

Con Docker avviato, dalla radice e nella sessione JDK 25:

~~~powershell
.\gradlew.bat clean build
~~~

Esegue TypeScript e le suite frontend/backend, quindi genera **backend/build/libs/musina.jar con React incluso**. I test backend avviano un PostgreSQL effimero dedicato tramite Testcontainers: non usano il database di sviluppo o altri database esistenti. Su Linux/CI, con JDK 25 e Node configurati: bash gradlew clean build. Durante gli interventi locali, per richiesta dell'utente, le suite automatiche vengono eseguite a spot o per cambiamenti significativi, senza ripeterle sistematicamente a ogni piccola modifica.

Per usare il pacchetto completo senza Vite, dalla radice:

~~~powershell
& "$env:JAVA_HOME/bin/java.exe" -jar backend/build/libs/musina.jar
~~~

Apri **http://127.0.0.1:8080** dopo aver fermato il backend di sviluppo, che usa la stessa porta.

Per lo smoke browser, installa una volta Chromium con npx playwright install chromium dalla directory frontend, poi torna alla radice:

~~~powershell
node scripts/smoke.mjs
~~~

Avvia temporaneamente il JAR su 127.0.0.1:18080, prova login/collegamento/logout e lo ferma; legge le credenziali dalla .env senza stamparle. Con entrambi i server di sviluppo già avviati: node scripts/smoke.mjs --existing verifica invece il proxy su 5173. **Solo credenziali sintetiche negli smoke**; sono disponibili MUSINA_E2E_USERNAME e MUSINA_E2E_PASSWORD come override da ambiente. Tracing e screenshot con credenziali disabilitati.

La [CI GitHub](.github/workflows/ci.yml) esegue build, test e smoke su Linux a ogni push e pull request, senza pubblicare l'applicazione. Le verifiche locali e i loro limiti sono documentati separatamente; l'esito della pipeline remota va controllato su GitHub Actions.

## Persone, conti e gruppi

L'interfaccia autenticata ha un header con utente, ruolo e famiglia, il menu **Conti / Persone / Gruppi** sulla sinistra e un'area centrale per la sezione selezionata. Su smartphone il menu si apre dal pulsante nell'header. [Struttura dell'interfaccia e verifiche](docs/UI.md).

Conti, Persone e Gruppi espandono i rispettivi elenchi con **Aggiungi nuovo...** e un cestino per ogni voce. La cancellazione richiede conferma in modale: eliminare un conto rimuove anche tutto il suo storico e gli originali; eliminare un gruppo conserva persone, conti e movimenti. Una persona titolare di conti non può essere eliminata finché non vengono eliminati i suoi conti, anche archiviati o cointestati. [Decisione e verifiche](docs/decisions/0010-directory-deletion.md).

Dopo il login sono disponibili **Conti**, **Persone** e **Gruppi** a tutti i membri della famiglia. Crea prima le persone, poi scegli un titolare per un conto personale o almeno due per un cointestato. Le persone non sono utenti e non hanno credenziali.

Nell'editor del gruppo scegli separatamente persone incluse e conti espliciti. L'anteprima backend include tutti i conti personali correnti e futuri delle persone scelte; i cointestati vanno aggiunti esplicitamente. Ogni conto compare una sola volta, senza ripartizione fra titolari. La composizione corrente si applica a tutto lo storico. L'opzione **Archiviato** conserva relazioni e perimetro ed è reversibile.

La nuova migrazione V2 viene applicata da Flyway al normale avvio del backend, senza modificare V1 o azzerare dati; applicata e verificata anche sul database locale Musina. Il bootstrap non aveva conti senza titolare da convertire. [Decisione e schema](docs/decisions/0005-persons-account-groups.md), [contratto API](docs/api/CONTRACT.md), [verifiche](docs/verification/accounts.md).

Smoke browser completo delle anagrafiche, con credenziali casuali e database temporaneo separato da `musina_dev`, dopo la build nella sessione JDK 25: `node scripts/smoke-accounts.mjs`. Richiede Docker e Chromium Playwright installato; ferma e rimuove soltanto il proprio container temporaneo. Lo smoke ordinario non crea dati anagrafici nel database locale.

## Importazioni MPS e movimenti

Dal menu **Importazioni**, o da **Importa estratto** sul conto, seleziona conto, tracciato e file. Supportati i layout forniti: **MPS conto XLSX** (data contabile e valuta), **MPS Quickard XLSX** (data operazione) e **MPS QIF Bank italiano** (UTF-8, date gg/MM/aaaa e importi italiani). Ogni tracciato ha una classe che implementa `BankFileImporter`; file con lo stesso layout usano lo stesso importer. Il PDF presente nei campioni non è un formato importabile in questa tranche.

**Analizza file** salva solo l'anteprima e l'originale. Controlla righe, errori e conto di destinazione prima di **Conferma importazione**. Un errore blocca tutto il batch; i movimenti senza classificazione sono ammessi e mostrati come **Da classificare**. Il grafico ECharts rappresenta esclusivamente i conteggi delle righe valide/informative/errate, senza calcoli monetari nel browser.

Il reupload esatto sullo stesso conto restituisce l'importazione esistente. Due righe identiche nello stesso file restano due movimenti. Sovrapposizioni con batch confermati e mescolanza di tracciati sullo stesso conto vengono bloccate finché non sarà disponibile il confronto esplicito: non vengono scartate righe o create associazioni implicite. **Movimenti** offre conto, periodo, paginazione e scelta esplicita della data; date mancanti segnalate senza fallback.

Originali nel database, scaricabili solo dalla famiglia autorizzata. L'eliminazione richiede conferma ed elimina anche l'originale e i movimenti senza altre provenienze; non è archiviazione. Limiti: 5 MiB/file, 5000 righe, un foglio XLSX; formule, macro, collegamenti e componenti eccessivi rifiutati. Il conto archiviato resta consultabile ma non accetta nuovi import.

Flyway **V3** aggiunge le tabelle di import al normale avvio del backend; V1/V2 non modificate, nessun reset. Verificata su database temporanei; per applicarla al DB locale e caricare il JAR aggiornato riavvia **Musina Avvio Completo**. I campioni in `docs/examples/` restano esclusi interamente da Git, con zero file tracciati.

Verifica locale facoltativa dei campioni, senza persisterli e con soli conteggi in output: `gradlew.bat :backend:verifyImportSamples`. Prove e limiti in [verifica importazioni](docs/verification/imports.md), scelte in [ADR 0006](docs/decisions/0006-importers-originals.md).

## Accessi e confini

Sessione server con cookie HttpOnly, CSRF, password derivate con PBKDF2, limiti ai tentativi di login. Ogni membro legge e gestisce i dati della propria famiglia; solo l'amministratore crea/disattiva accessi tramite API. La disattivazione revoca le sessioni già aperte. Nessuna registrazione pubblica. [Contratto API](docs/api/CONTRACT.md), OpenAPI autenticata su /api/openapi.

L'avvio predefinito è sul solo PC. L'accesso LAN previsto sarà rifinito nell'incremento 8; nessun firewall modificato o porta Internet aperta. Qwen girerà sullo stesso PC nell'incremento 7; ora non serve installare un runtime IA.

## Documentazione

- [Stato attuale e limiti](docs/STATUS.md), [cronologia delle attività](docs/HISTORY.md), [backlog](docs/BACKLOG.md), [indice delle decisioni](docs/decisions/README.md), [incarico bootstrap](docs/BOOTSTRAP_TASK.md).
- [MVP](docs/MVP.md), [dominio e formule](docs/DOMAIN.md), [architettura](docs/ARCHITECTURE.md), [importazioni](docs/IMPORTS.md).
- Decisioni: [architettura](docs/decisions/0001-architecture.md), [provenienza](docs/decisions/0002-import-provenance.md), [report](docs/decisions/0003-report-conventions.md), [Qwen locale](docs/decisions/0004-local-qwen.md).
- [Istruzioni di lavoro](AGENTS.md); CLAUDE.md rimanda alla stessa fonte.

Credenziali, estratti e backup fuori da Git; campioni in docs/examples/ ignorati e preservati. Fixture solo sintetiche o adeguatamente anonimizzate. Nessun commit, push o merge senza autorizzazione esplicita. Salvadanai virtuali fuori dalla fase 1.

Le schermate di login, anagrafiche, importazioni e movimenti usano Material UI. L'importazione segue Carica estratto / Controlla anteprima / Conferma movimenti. Zustand ricorda sezione, conto e filtri per utente e famiglia; file e dati contabili restano sul backend. Le preferenze sopravvivono al reload; se lo storage del browser non è disponibile, la UI continua in memoria. Riavvia **Musina Avvio Completo** per caricare il frontend compilato aggiornato.


## Grafico mensile di conti e gruppi

In **Conti** o **Gruppi**, seleziona il nome per aprire il riepilogo: torta delle uscite, entrate e variazione di cassa separate. Il periodo iniziale e il mese piu recente presente nei movimenti confermati per la data scelta; su un perimetro vuoto si apre il mese corrente. Le frecce passano al mese di calendario precedente/successivo, anche senza movimenti. Puoi impostare **Dal / Al**, scegliere la data e premere **Applica periodo**.

Nella vista del conto, la barra sopra grafico e movimenti contiene **navigazione mensile e Data di riferimento** e filtra entrambe le colonne. **Intervallo personalizzato** apre Dal/Al; **Navigazione mensile** torna al mese di calendario. La card grafico inizia dalle tre sottocard di cassa. A destra trovi **Movimenti** con filtro **Tutti / Entrate / Uscite** (default Tutti), scrollbar e caricamento progressivo. Ogni riga mostra la data scelta, importo con segno e valuta, causale se presente e descrizione; su schermi piccoli il pannello passa sotto il grafico. Il titolo Conti e la frase introduttiva sono rimossi dalla vista del conto.

Nella lista usa **Classifica** o **Modifica tipo** per confermare il tipo bancario di un movimento. La scelta manuale viene salvata, prevale sull'automatico e aggiorna la torta; **Ripristina automatico** la rimuove. Nessuna regola creata implicitamente. Disponibili anche carte, giroconti, ricariche, imposte/tributi e rate/finanziamenti, con riconoscimento ampliato dalle causali. Il normale avvio applica la nuova migrazione V4 senza reset o modifica di importi/date. [Decisione e verifiche](docs/decisions/0014-manual-bank-operation-type.md).

La torta distingue **Pagamenti POS, Addebiti SEPA, Prelievi, Bonifici e Commissioni** quando riconoscibili da causali e diciture bancarie esplicite; il resto rimane **Da classificare**. Nella vista conto la torta è ingrandita: clicca uno spicchio o una voce della legenda per filtrare le relative uscite nella colonna destra; **Mostra tutti i tipi** rimuove il filtro tecnico. I tre totali hanno segno e colore; durante la visualizzazione non compare il pannello Nuovo conto. La suddivisione vale anche per importazioni già presenti e non modifica lo storico o le categorie economiche. Il segno non identifica automaticamente redditi, consumi o trasferimenti. Per i gruppi valgono i conti effettivi correnti, senza duplicati e con archiviati inclusi; le righe prive della data scelta sono segnalate, senza usare un'altra data. Importi e aggregazioni esatti nel backend, nessun calcolo monetario nel browser. [Decisione e verifiche](docs/decisions/0013-pie-drilldown.md).
