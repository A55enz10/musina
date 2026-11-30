# Avvio completo — 27 novembre 2026

## Assetto attuale: Java diretto da IntelliJ

Il 27 novembre 2026 l'utente ha richiesto Run/Stop ordinari, senza il task Gradle che mantiene il server in esecuzione. **Musina Avvio Completo** ora e `JarApplication`: JAR e working directory relativi al progetto, JDK del progetto (25), nessun launcher Node/Gradle nel processo applicativo.

Prima dell'avvio esegue **Musina Preparazione Completa**, configurazione Gradle finita sul task `prepareRun`: dipendenze `dbUp` e `:backend:bootJar`, senza `start`. Preparazione fallita: niente nuovo Java. La configurazione di sviluppo **Musina** e la CLI `gradlew start` mantengono i rispettivi comportamenti precedenti.

Apertura browser opzionale tramite `LocalBrowserLauncher` su ApplicationReadyEvent, abilitata solo dalla configurazione JAR con `MUSINA_OPEN_BROWSER=true`. Usa `local.server.port`, loopback e comandi locali senza dati bancari; processo Windows nascosto. Nessun watcher, endpoint o processo supervisore persistente. Apertura fallita: log dell'URL manuale, applicazione non arrestata. Negli smoke e nei test automatici apertura disabilitata; il launcher CLI mantiene la propria apertura dopo controllo HTTP, senza doppioni.

**Verificato:** build completa con 39 test backend e 18 frontend; 6 test browser su JAR avviato direttamente e PostgreSQL effimero. Dopo lo stop verificati fine del processo Java e nuova disponibilita della porta tramite bind; container temporaneo rimosso. Unit test del launcher: opt-in, attesa della porta effettiva, singola apertura, errore non bloccante e comandi Windows/macOS/Linux (solo costruzione, nessuna apertura GUI nei test). XML di tutte le configurazioni e riferimenti before-launch validati; `prepareRun --dry-run` mostra solo preparazione/compilazione e nessun server. Sintassi Node e diff controllati.

**Limiti:** il click Run/Stop/Debug nell'IDE e l'apertura visiva del browser non sono stati automatizzati; da provare nell'IDE. Nessuna prova Docker da spento in questa attivita e nessun `prepareRun` reale sul DB locale. Nessuna modifica a dati locali, migrazioni, SDK o impostazioni personali dell'IDE. Nessun commit/push/merge. [Decisione](../decisions/0009-intellij-direct-java.md).

## Launcher Gradle precedente (storico)


Richiesta: un solo avvio Gradle o IntelliJ che prepari PostgreSQL, compili backend/frontend, avvii il server e apra l'URL quando pronto.

Implementati:

- `localSetup` richiama il setup esistente, senza sovrascrivere `.env`.
- `dockerReady` verifica il motore; su Windows, se non risponde, tenta `docker desktop start` con attesa limitata. Sugli altri sistemi richiede il motore già disponibile. Nessuna modifica alla configurazione di Docker.
- `dbUp` dipende dalla preparazione e usa `docker compose up -d --wait postgres`: avvio idempotente del solo servizio Musina, volume conservato.
- `start` dipende da `dbUp` e `:backend:bootJar`. Il JAR dipende già da compilazione Java e build frontend, con dipendenze npm bloccate. Esegue Node usando il launcher Java 25 risolto da Gradle, senza ereditare Java 8 dal PATH.
- `scripts/start.mjs` rifiuta una porta già occupata, avvia il JAR e attende una risposta positiva su `/api/auth/csrf`. Solo allora invoca il browser predefinito. Porta da `MUSINA_PORT`, default 8080; `MUSINA_OPEN_BROWSER=false` disattiva l'apertura. Credenziali mai passate come argomenti né stampate.
- Configurazione condivisa `.run/Musina Avvio Completo.run.xml`, task `start`, senza segreti o percorsi personali. Il compound di sviluppo con Vite rimane disponibile separatamente.

Verifiche realmente eseguite: grafo dei task Gradle, avvio completo reale nella sessione JDK 25 con Docker disponibile e DB locale esistente. Setup ha preservato `.env`; container Musina riusato e healthy; dipendenze di compilazione e packaging già aggiornate; JAR avviato su 8080, V1/V2 validate senza nuove migrazioni, endpoint disponibile prima dell'invocazione del browser. Configurazione XML e riferimenti controllati; controllo HTTP finale UI/API e rifiuto della porta occupata documentati nella verifica conclusiva.

Il task mantiene il server in primo piano: non termina quando si apre il browser. Dal terminale si arresta con Ctrl+C; dall'IDE con Stop. I segnali vengono inoltrati al processo Java; PostgreSQL resta disponibile e conserva il volume. Il server della prova è lasciato avviato per l'utente.

Limiti: il motore Docker era acceso, quindi il percorso automatico da Desktop spento non è stato rieseguito. Click IntelliJ, apertura visiva della scheda browser e arresto mediante Stop dell'IDE non automatizzati. Nessuna nuova versione o dipendenza introdotta. Nessun commit/push/merge.

Prova da ambiente spento richiesta dall'utente: arrestati PostgreSQL Musina con `docker compose stop postgres`, Docker Desktop (nessun altro container attivo) e il daemon Gradle nella cache dedicata del progetto. Verificate chiuse le porte 8080, 5173 e 15432. Volume e dati conservati; ambiente lasciato spento per provare il pulsante Musina Avvio Completo. Riavvio da Docker spento ancora da verificare.
