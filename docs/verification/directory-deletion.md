# Menu e cancellazione anagrafiche — 30 novembre 2026

## Richiesta e implementazione

Conti, Persone e Gruppi espandono i rispettivi elenchi con Aggiungi nuovo... e cestino per ogni elemento. Conto/gruppo aprono il riepilogo, persona apre l'editor. Modale Material UI con nome ed effetti della cancellazione, conferma distinta dalla selezione e Annulla inizialmente a fuoco. Errori visualizzati nella modale; durante la richiesta azioni disabilitate. Dopo un errore il focus torna ad Annulla; Escape e annullamento ripristinano il focus sul cestino.

Contratto stabilito prima dell'implementazione e aggiornato secondo le risposte esplicite dell'utente: conto con tutto lo storico e gli originali; persona bloccata finché è titolare di conti, anche archiviati/cointestati; gruppo senza eliminare persone, conti o storico. [ADR 0010](../decisions/0010-directory-deletion.md), [contratto API](../api/CONTRACT.md).

DELETE con sessione, CSRF e famiglia derivata dal principal. Operazioni transazionali; lock famiglia per le anagrafiche e lock conto condiviso con upload/conferma delle importazioni. Eliminazione ordinata con FK esistenti, nessuna nuova migrazione o modifica di V1/V2/V3. Dopo la cancellazione si ricaricano anagrafiche e gruppi, si chiudono i riepiloghi e si eliminano le preferenze del conto rimosso.

## Verifiche eseguite

- Build Gradle completa riuscita: TypeScript, Vite, JAR con frontend, 44 test backend e 22 frontend. Dopo la correzione del focus ripetuti packaging e 22 test frontend; backend invariato.
- Cinque nuovi test PostgreSQL/HTTP in AccountsIntegrationTest: eliminazione conto con batch confermato e anteprima, originali/righe/provenienze/movimenti rimossi, secondo conto e persone/gruppi conservati; persona bloccata con conto cointestato archiviato e cancellabile dopo la rimozione del conto; eliminazione gruppo senza perdere originale/movimenti; rollback completo dopo errore simulato; DELETE negate ad anonimi, senza CSRF e su risorse di altra famiglia. Retry sul conto già eliminato: 404.
- Test frontend su espansione delle tre sezioni, creazione, selezione persona, annullamento senza chiamata DELETE, conferma e aggiornamento elenchi/gruppi, errore 409 e sessione scaduta. Preferenze persistenti del conto eliminato rimosse preservando gli altri filtri.
- `node scripts/smoke-accounts.mjs`: 7 test browser passati sul JAR e PostgreSQL temporaneo. Nuovo percorso: creazione dalle tre dropdown, riepiloghi conto/gruppo, blocco persona titolare, chiusura Escape dopo errore, conferma/annullamento sul menu mobile e cancellazione gruppo/conto/persona, reload e controllo CSP. Conservati i precedenti flussi anagrafiche, import, sessione, preferenze e layout.
- Screenshot sintetici desktop/mobile del menu esaminati; nessun campione reale utilizzato. Java arrestato e porta liberata dal runner, container effimero rimosso. Dati del DB locale non usati o modificati.

## Limiti

Nessuna nuova prova CI remota, click IntelliJ o audit completo di accessibilità. Concorrenza fra DELETE del conto e upload non provata con un test dedicato; entrambi usano il lock del conto. La cancellazione è definitiva e non equivale all'archiviazione. Migrazioni esistenti invariate. Nessun commit/push/merge.

Workflow dello skill Postman applicato al contratto e alle prove HTTP esistenti del progetto. `postman status` rileva CLI disponibile ma nessuna inizializzazione o sessione account; controllo remoto del repository skill fallito con ECONNRESET. Nessuna risorsa Postman creata o pubblicata: le verifiche applicative usano i test HTTP/PostgreSQL già mantenuti nel repository.
