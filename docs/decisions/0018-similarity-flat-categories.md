# ADR 0018 — Similitudine degli esercenti e categorie senza sottolivelli

Data: 30 novembre 2026. **Stato: richiesto dall'utente, implementato e verificato a spot.** Supera la limitazione alle corrispondenze esatte della [ADR 0017](0017-unified-category-merchant-resolution.md) e la gerarchia della [ADR 0016](0016-merchant-category-dictionary.md).

**Ambito aggiornato successivamente:** [ADR 0019](0019-bank-cause-and-refinement.md) limita l'affinamento obbligatorio a POS/carte e bonifici ordinari, usando la causale come base per gli altri casi.

## Riconoscimento

Il difetto segnalato era riproducibile dal codice: il riconoscitore precedente cercava la stessa chiave normalizzata e l'apprendimento aggiornava solo le righe identiche della stessa anteprima. Ora il confronto include piccole differenze ortografiche e brevi suffissi aggiuntivi. Si normalizzano anche varianti PAG. POS, date complete, orari e riferimenti numerici esplicitamente etichettati. Il testo bancario originale rimane immutato.

Precedenza alla regola esatta salvata nella famiglia. Altrimenti il confronto usa token distintivi, esclude parole tecniche/societarie, ammette uno o due errori nei token sufficientemente lunghi e valuta una breve estensione del nome già conosciuto. Numeri brevi significativi differenti impediscono il riuso; parole generiche comuni da sole non bastano. Soglia testuale 880/1000, con almeno 80 punti di distacco fra categorie concorrenti; più regole della stessa categoria non creano una falsa ambiguità. Un contrasto con gli indizi lessicali espliciti lascia la voce da scegliere. Non si usano IA, servizi esterni o dati di altre famiglie.

Regole e indizi attivi sono caricati una sola volta per elaborazione della famiglia, anziché interrogati per ogni riga. Le regole precedenti vengono normalizzate in memoria senza migrare o cancellare le associazioni salvate. Non si apprendono automaticamente nuove regole dai risultati approssimati: l'apprendimento richiede ancora Ricorda per questo esercente su una scelta manuale.

Dopo una scelta ricordata si ricalcolano tutte le righe non manuali dell'anteprima. Anche la sua apertura, Completa categorizzazione e Ricalcola riconoscimento richiamano un'API POST protetta per riprovare con le regole correnti. Le scelte manuali non sono sovrascritte; una riclassificazione che non cambia nulla non incrementa le versioni. Una voce automatica diventata ambigua può tornare da categorizzare. I batch confermati sono esclusi: nessuna riclassificazione retroattiva dello storico.

Il metodo rimane conservativo: non riconosce ogni marchio e non interpreta tutte le strutture delle descrizioni bancarie. Due nomi realmente differenti, numeri identificativi discordanti o candidati di categorie troppo vicine richiedono ancora una scelta. Le prove non dimostrano accuratezza su tutti gli esercenti reali.

## Dizionario piatto

Restano le 15 categorie principali richieste, più quelle aggiunte dall'utente. Non si creano più sottocategorie; selezione e gestione hanno un solo livello. La nuova V10 riporta movimenti, scelte in anteprima e regole dalla sottocategoria al suo genitore, conservando importi, date, payload e priorità manuale. Poi elimina le sottocategorie, aggiorna gli indizi e inizializza soltanto le 15 categorie nelle nuove famiglie. Non reinserisce categorie precedentemente rimosse nelle famiglie esistenti. Le colonne parent/subcategory rimangono nulle per compatibilità, con vincolo DB che impedisce nuovi sottolivelli.

Categorie usate ancora disabilitate anziché cancellate; categorie inutilizzate cancellabili. Nessuna modifica alle migrazioni V1–V9 già distribuite, nessun repair/reset. L'applicazione della V10 al DB utente avverrà nel normale riavvio dell'app.

## Verifiche

Cinque test mirati riusciti dopo l'introduzione della V10: due unit test con varianti/refusi e casi negativi; due PostgreSQL/HTTP su apprendimento, anteprima, ambiguità, regole di famiglia e permessi; un test di migrazione da V9 con movimento assegnato, scelta manuale in anteprima e regola esercenti. Verificati trasferimento al genitore senza perdita dei dati bancari e creazione di nuove famiglie con 15 voci. Il checksum originale V6 resta verificato dal test di migrazione.

Un solo percorso browser riuscito: scelta fra 15 categorie senza sottolivelli, aggiunta/rimozione categoria, riconoscimento di una riga con refuso nella stessa anteprima e di una variante con suffisso/riferimenti nel file successivo, filtro torta/lista, CSP e schermo 320 px. Compilazione TypeScript/Java e JAR riusciti, screenshot sintetico esaminato. Solo database effimeri e fixture sintetiche; DB locale non interrogato né modificato dall'agente in questa attività. Suite complete non eseguite, nessun commit.
