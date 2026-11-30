# Verifica persone, conti e gruppi — 27 novembre 2026

Incarico esplicito successivo al bootstrap `4acc94d`, su `dev`, nessun commit/push/merge. Modifiche IntelliJ/DevTools preesistenti preservate. Nessuna nuova dipendenza o modifica alle versioni dello stack. Solo anagrafiche, API e UI; nessuna importazione, report, movimento o IA.

## Implementato

- Package `it.musina.accounts`: DTO validati, repository JDBC con famiglia esplicita, servizio transazionale, controller REST e `GroupAccountResolver` condiviso da anteprima e letture dei gruppi.
- Nuova Flyway V2: `persons`, `accounts`, `account_owners`, `account_groups`, `group_persons`, `group_accounts`. V1 non modificata. FK composite interne alla famiglia, unicità delle associazioni e controllo differito della cardinalità titolari. Modifiche ai titolari aggiornano la versione del conto per serializzare scritture anche con snapshot obsoleti.
- Gruppi come unione distinta di conti espliciti e personali delle persone incluse; cointestati solo espliciti. Nessun annidamento, copia dei movimenti o appartenenza derivata persistita. Archiviazione reversibile, senza eliminare associazioni o restringere il perimetro storico.
- UI italiana Conti/Persone/Gruppi, modifica dei titolari, persone incluse separate dai conti espliciti e anteprima effettiva dal backend. Contenuti resi come testo React, selezioni mantenute e segnalate anche per archiviati, errori di validazione e sessione gestiti.

## Prove realmente eseguite

| Verifica | Risultato |
| --- | --- |
| `gradlew.bat --no-daemon build --console=plain` nella sessione JDK 25 | Build conclusiva riuscita: 16 test backend, 8 frontend, TypeScript e JAR con React incluso |
| Otto test `AccountsIntegrationTest` su PostgreSQL 18.7 Testcontainers | Inclusione dinamica di un nuovo personale, esclusione dei cointestati salvo aggiunta diretta, deduplica persona+conto, modifica titolarità, sostituzione delle associazioni, archiviazione, timestamp preservati e Flyway idempotente |
| API HTTP reali su porta casuale | Un membro crea e modifica persone/conti/gruppi; lettura dopo nuova sessione. Ogni endpoint provato anonimo; POST/PUT senza CSRF negati; risorse e associazioni estranee non leggibili/scrivibili, incluse anteprime; amministrazione accessi resta vietata al membro |
| Vincoli SQL diretti | Codici verificati: `23514` cardinalità, `23503` FK fra famiglie, `23505` titolare duplicato. Sostituzione di un titolare tramite DELETE/INSERT nella stessa transazione valida; transazioni invalide annullate senza cambiare associazioni |
| Concorrenza con due connessioni reali | Due rimozioni da un cointestato con tre titolari non lo lasciano con uno: in READ COMMITTED fallisce il secondo commit con `23514`; con snapshot REPEATABLE READ obsoleto fallisce con `40001`. Stato finale coerente |
| Aggiornamento da V1 a V2 in schema sintetico isolato | Famiglia, utente, hash password e appartenenza preesistenti conservati; nuove tabelle vuote, nessuna persona/titolarità inventata; validate e migrate ripetuti senza nuove migrazioni |
| Otto test frontend Vitest | Quattro test bootstrap e quattro anagrafiche: modifica/archiviazione persona, validazione titolari, separazione persone/conti espliciti, rendering dell'anteprima backend, errori e scadenza sessione |
| `node scripts/smoke-accounts.mjs` nella sessione JDK 25 | Due test Playwright passati sul JAR: bootstrap e flusso anagrafiche completo, aggiunta dinamica, cointestato esplicito, deduplica, persistenza dopo ricaricamento e archivio. Verificato viewport 390×844 senza overflow orizzontale |
| `gradlew.bat dbUp` e `node scripts/smoke.mjs` sul solo DB locale Musina | V2 applicata dal normale avvio Flyway; login/collegamento/logout passati. Test browser con scritture anagrafiche saltato intenzionalmente: già eseguito sul DB effimero |
| Lettura SQL locale successiva | `flyway_schema_history`: V1 e V2 riuscite; persone/conti/gruppi ancora vuoti. Nessuna anagrafica sintetica aggiunta al DB locale |

Il runner browser dedicato crea un PostgreSQL senza volume, pubblicato solo su loopback con porta casuale e credenziali generate in memoria. Dopo la prova ferma esclusivamente il proprio container, rimosso da Docker con il relativo database. Screenshot e tracing con credenziali non abilitati. Testcontainers usa soltanto database effimeri dedicati; nessun database estraneo a Musina modificato.

## Limiti e note operative

- CI remota di queste modifiche non eseguita: nessuna pubblicazione autorizzata. Il verde remoto del bootstrap riguarda `4acc94d`.
- All'inizio Docker era spento: prime prove backend interrotte prima dell'inizializzazione. Dopo avvio Docker ed esecuzione fuori dal sandbox con processo Gradle dedicato, i test sono passati. Una configurazione iniziale errata della fixture di bootstrap è stata corretta; non sono state disabilitate protezioni applicative.
- Lo schema V1 effettivo non conteneva conti senza titolare: nessuna conversione legacy necessaria. I nuovi conti richiedono titolarità valida. Per futuri legacy incompleti serve assegnazione esplicita, senza inventare proprietà.
- La semantica sull'intero storico è stabilita e applicata al perimetro corrente; non sono stati implementati o provati report su movimenti, che ancora non esistono.
- Letture composte in snapshot coerente, scritture applicative serializzate per famiglia; l'ultima configurazione PUT valida prevale, senza editor collaborativo o fusione automatica delle selezioni.
- Test di desktop e viewport mobile sul browser locale; nessuna prova da altro dispositivo LAN o click IntelliJ. Se un backend di sviluppo era già avviato, riavviarlo per caricare i nuovi endpoint. Il JAR temporaneo dello smoke viene arrestato a fine prova; PostgreSQL locale rimane disponibile.

Decisioni e fonti tecniche: [ADR 0005](../decisions/0005-persons-account-groups.md); dettagli di richieste/risposte in [contratto API](../api/CONTRACT.md).
