# ADR 0009 - Avvio diretto Java da IntelliJ

Data: 27 novembre 2026. **Stato: implementato, verificato da CLI e test; click IDE da verificare.**

L'utente richiede che Musina Avvio Completo non resti una run Gradle: avvio e stop devono essere quelli ordinari di un'applicazione Java. Conservare preparazione automatica, frontend incluso, DB se necessario e browser quando pronto.

Scelta: configurazione condivisa `JarApplication` sul JAR Boot, con JDK del progetto e working directory radice. Before-launch richiama una configurazione Gradle separata `Musina Preparazione Completa`, task finito `prepareRun`, dipendente da dbUp e bootJar. Se la preparazione fallisce l'IDE non avvia Java. Non vengono richiesti nuovi plugin, percorsi SDK personali o segreti nel repository.

Gradle prepara e termina; il processo applicativo e Java direttamente gestito dall'IDE, anche in Debug. Stop termina Java; PostgreSQL/Docker e il browser mantengono il loro ciclo di vita indipendente. Rerun ripete il before-launch. Il task CLI `start` rimane disponibile con il proprio launcher; non e piu il target di Musina Avvio Completo. Compound di sviluppo con Vite invariato.

L'apertura browser passa all'applicazione, con opt-in MUSINA_OPEN_BROWSER=true nel solo profilo JAR. Il componente ascolta ApplicationReadyEvent e usa la porta locale effettiva; default false e disabilitazione nei test/smoke. Non apre pagine durante compilazione o avvio fallito, non attende un endpoint preesistente e non avvia watcher. URL limitato a loopback e porta valida; comando Windows con finestra nascosta. Errori di avvio browser non interrompono il server; nessuna credenziale negli argomenti o log. Il launcher CLI disabilita questo componente nel figlio e conserva la propria apertura per evitare duplicazioni.

**Verifiche:** build completa con 39 test backend e 18 frontend; 6 browser su Java diretto e DB effimero. Stop del processo e porta liberata verificati; XML e riferimenti fra run configuration validi; grafo `prepareRun --dry-run` senza task server. Costruzione dei comandi browser e comportamento opt-in/porta/singola apertura/errore testati senza aprire GUI. Click IDE, debugger e apertura visiva non automatizzati. DB locale, configurazione personale IDE e migrazioni non modificati.

Fonti ufficiali consultate il 27 novembre 2026: [JAR Application](https://www.jetbrains.com/help/idea/run-debug-configuration-jar.html), [tipo e serializzazione IntelliJ](https://github.com/JetBrains/intellij-community/blob/master/java/execution/impl/src/com/intellij/execution/jar/JarApplicationConfiguration.java), [JDK progetto e comando JAR](https://github.com/JetBrains/intellij-community/blob/master/java/execution/impl/src/com/intellij/execution/jar/JarApplicationCommandLineState.java). Il formato e stato confrontato con il codice ufficiale; non equivale a una prova del click nella specifica installazione locale.
