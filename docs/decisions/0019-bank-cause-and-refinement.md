# ADR 0019 — Causale di base, scelta per POS e bonifici

Data: 30 novembre 2026. **Stato: richiesta utente, implementata e verificata a spot.** Supera la precedente richiesta di categorizzare obbligatoriamente tutte le righe descritta nelle ADR 0017–0018.

L'utente chiede di usare la causale bancaria come categoria iniziale e di affinare i POS; aggiunge esplicitamente la scelta per i bonifici ordinari. Una sola categoria rimane visibile nella lista, nella tabella movimenti e nella torta.

- Giroconti, stipendi/accrediti di emolumenti, SEPA, prelievi, commissioni, ricariche, tributi e rate riconoscibili sono automatici, senza domande obbligatorie.
- POS/carte e bonifici ordinari tentano il riconoscimento già disponibile per esercente/riferimento; solo quelli irrisolti richiedono una scelta.
- I bonifici riconosciuti come stipendio o giroconto fanno eccezione e non richiedono la scelta merceologica.
- Quickard indica il contesto carta anche se la singola descrizione non contiene POS; diciture esplicite di altri tipi riconosciuti rimangono utilizzabili.
- Per altre operazioni si usa la causale distinta disponibile (spazi ripuliti e massimo 120 caratteri), altrimenti Altre operazioni. Nessuna domanda obbligatoria per questi casi.

Le categorie base sono derivate dai dati bancari protetti, non aggiunte automaticamente al dizionario merceologico e non persistite come nuove classificazioni. Una causale non dimostra la natura economica di un movimento né un collegamento di trasferimento: giroconti inclusi nei normali totali di cassa. Nessuna modifica a importi, date, payload o provenienze. Non viene dedotto che un bonifico generico sia uno stipendio senza una dicitura esplicita.

Una scelta manuale già salvata resta prioritaria. Vecchie assegnazioni merceologiche automatiche su movimenti che ora usano la causale non prevalgono più sulla categoria base nella consultazione; nell'anteprima vengono ricalcolate con la politica corrente. Lo storico originale e i metadati salvati non sono riscritti. I campi della singola classificazione sono composti dalle API in modo coerente fra lista, tabella e riepilogo.

La conferma con categoriesRequired verifica soltanto POS/carte e bonifici ordinari ancora irrisolti. Ricalcola riconoscimento e la riapertura dell'anteprima applicano la nuova regola anche ai file già caricati, senza cancellare o reimportare. La scelta rimane facoltativamente modificabile per gli altri movimenti. Ricorda per questo esercente è disponibile per i movimenti da affinare, con etichetta Esercente / riferimento per includere i bonifici.

`baseCategory` identifica le sezioni derivate dalla causale. Il filtro della lista distingue le varie categorie base, le categorie del dizionario per UUID e i soli movimenti da categorizzare; tutti i filtri si applicano prima della paginazione, con identico periodo/data/segno. Le categorie base non si confondono per il solo fatto di avere UUID nullo. Nessuna nuova migrazione richiesta.

**Verificato a spot:** due unit test sulla politica e un PostgreSQL/HTTP con giroconto, stipendio, bonifico ordinario, POS, SEPA e voce generica. Verificati obblighi selettivi, conferma, causali nella consultazione/tabella/torta, filtro base prima della paginazione, somme esatte e originale conservato. Un solo percorso browser con stipendio/giroconto/SEPA automatici, richiesta per bonifico ordinario e POS, apprendimento per similitudine, passaggio fra filtri Giroconti/SEPA e visualizzazione dello stipendio, CSP e 320 px. Build TypeScript/Java e JAR riusciti; screenshot sintetico esaminato. Solo DB temporanei e fixture sintetiche; nessun accesso al DB locale, nessuna suite completa o commit. Altri percorsi browser aggiornati ma non rieseguiti.

Prossimo passo: riavviare Musina e scegliere Ricalcola riconoscimento nell'anteprima esistente. Restano da verificare con l'utente eventuali diciture bancarie non coperte, senza introdurre inferenze da descrizioni generiche.
