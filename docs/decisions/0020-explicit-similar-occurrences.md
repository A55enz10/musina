# ADR 0020 — Salvataggio singolo e occorrenze simili esplicite

Data: 30 novembre 2026. **Stato: richiesto dall'utente, implementato e verificato a spot.** Integra le ADR 0018–0019 e sostituisce la spunta di apprendimento nella UI.

## Estrazione dell'esercente

L'analisi locale in sola lettura delle associazioni segnalate ha mostrato più chiavi della stessa categoria contenenti ancora date, orari e riferimenti carta; non sono stati stampati testi o valori identificativi. Ora, quando la descrizione contiene il campo ESERCENTE, si isola il nome fino ai successivi metadati bancari espliciti. Le date/orari e i riferimenti successivi non partecipano all'identità. DEL e CARTA restano nel nome quando non introducono dati bancari, per non troncare ragioni sociali legittime. ESERCENTE non è un token distintivo per la similitudine.

La stessa estrazione si applica alle vecchie regole in memoria, senza riscriverle o copiarle nelle fixture. Test solo con nomi e strutture sintetici. Descrizioni originali, importi, date e provenienze restano immutati. Nessun marchio reale viene codificato nel riconoscitore.

## Scelta esplicita

La modale presenta Salva e Salva tutte le occorrenze simili (N), senza checkbox preselezionata.

- **Salva:** modifica soltanto la riga/movimento corrente e non crea una regola per l'esercente.
- **Salva tutte le occorrenze simili (N):** applica la categoria alle occorrenze incluse nel conteggio e salva l'associazione per i caricamenti successivi. N comprende la voce corrente ed esclude le altre scelte manuali già presenti.

In importazione l'ambito è la sola anteprima corrente; dalla vista conto è tutto lo storico di quel conto, non altri conti. Nessuna applicazione al resto della famiglia. Gli altri movimenti devono essere ancora da classificare o classificati automaticamente, e richiedere affinamento secondo ADR 0019. Le scelte manuali delle altre voci sono sempre conservate. Le assegnazioni esplicite multiple diventano manuali; i nuovi file possono poi riconoscere automaticamente l'associazione salvata.

Il conteggio usa il medesimo confronto del salvataggio: chiave normalizzata uguale o similitudine almeno 880/1000. Il salvataggio verifica nuovamente N e la versione della voce corrente, con lock famiglia/conto; se il numero è cambiato risponde 409 senza applicazione parziale. Si applicano controlli di famiglia, sessione, CSRF, categoria attiva e concorrenza già esistenti. Le API precedenti con rememberMerchant restano compatibili, ma la nuova UI invia false per Salva e usa l'endpoint dedicato per il comando multiplo.

## Interfaccia e verifiche

Sottovoci dei menu Conti/Persone/Gruppi e Aggiungi nuovo allineate a sinistra, con cestino separato. I comandi della modale vanno a capo su schermi stretti. Corretto un overflow già presente: lo stile dell'input file prevaleva sulle dimensioni del controllo nascosto, causando scorrimento orizzontale a 320 px.

**Verificato a spot:** tre test unitari del riconoscimento, due PostgreSQL/HTTP dedicati ai salvataggi singoli/multipli in anteprima e nel conto: conteggi, nessun apprendimento implicito, protezione delle altre scelte manuali, 401/403/404/400/409, vecchie regole e sorgenti conservate. Un solo percorso browser con entrambi i comandi, ricomparsa della seconda richiesta dopo Salva singolo, conteggio ricalcolato, riuso nei file successivi, causali automatiche, allineamento menu e larghezza 320 px. Il percorso è stato ripetuto per diagnosticare/correggere l'overflow dell'input nascosto e adattare l'asserzione al valore CSS equivalente flow-start. Build/JAR riusciti e screenshot sintetici esaminati. Suite complete non eseguite; altri browser aggiornati ma non ripetuti. Letture diagnostiche del DB locale limitate a conteggi e strutture anonimizzate; nessuna scrittura sul DB locale o nuova migrazione. Nessun commit.
