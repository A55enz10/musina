# Contratto API

## Natura delle categorie e report — V13, 30 novembre 2026

[Decisione](../decisions/0023-category-nature-reports.md).

- `GET /api/merchant-categories`: ogni voce aggiunge `nature` (`INCOME`, `CONSUMPTION`, `OTHER_OUTFLOW`, `OTHER_INFLOW`, `TRANSFER`, `UNCLEAR`); nuove chiavi di sistema `INVESTMENT` e `OTHER_INCOME`.
- `PUT /api/merchant-categories/{id}/nature` `{nature}`: 200 con la categoria aggiornata; 400 valore non ammesso, 404 categoria di altra famiglia, 403 senza CSRF.
- `GET /api/reports/{accounts|groups}/{id}?dateKind&from&to`: `{from,to,dateKind,availableDateKinds,accounts,movementCount,missingDate,income,earnings,otherIncome,expenses,consumption,otherOutflow,difference,cashIn,cashOut,cashNet,transfers,unclear,balanced,incomeLines,consumptionLines,otherOutflowLines,previousFrom,previousTo,previousConsumption,trend}`. Importi stringhe decimali; `transfers`/`unclear` `{inflow,outflow,net,count}`; righe `{categoryId,label,nature,amount,previous,weight,count}` orientate come la sezione (spese positive, rimborso netto negativo); `trend` dodici `{month,income,expenses,difference,movements}`. Senza periodo: ultimo mese con dati sulla data scelta. 401 anonimo, 404 conto/gruppo di altra famiglia, 400 intervallo non valido.
- Report: aggiunti `expenseLines` (consumi e altre uscite insieme, pesi sul totale delle uscite), `previousIncome`, `previousExpenses`; `incomeLines` ha pesi sul totale delle entrate.
- `summary` (vista conto/gruppo): `incoming`, `outgoing`, `merchantCategorySlices` e il nuovo `incomingCategorySlices` escludono i movimenti con natura trasferimento; nuovo `transfers {inflow,outflow,net,count}`; `net` resta la variazione di cassa reale (comprende i trasferimenti). Nei gruppi i giroconti fra conti inclusi si compensano in `transfers.net`.
- `GET /api/reports/{accounts|groups}/{id}/movements?dateKind&from&to&nature&categoryId&uncategorized&page&size`: drill-down paginato `{items:[{id,accountId,accountName,date,description,amount,currency,categoryId,categoryName,nature}],total,page,size}`, stessi filtri e partizioni dei totali; 404 categoria di altra famiglia, 400 categoria insieme a `uncategorized`.

## Categorie di sistema e regole a parole chiave — V12, 30 novembre 2026

Prevale sulle sezioni precedenti dove in conflitto. [Decisione](../decisions/0022-system-categories-keyword-rules.md).

- `GET /api/merchant-categories`: ogni voce aggiunge `systemKey` (nullo per le categorie dell'utente; `SEPA`, `WITHDRAWAL`, `FEES`, `INTERNAL_TRANSFER`, `TOP_UP`, `TAX`, `INSTALLMENT`, `SALARY`, `OTHER` per quelle di sistema). `DELETE /api/merchant-categories/{id}` su una categoria di sistema: 409, nessuna modifica.
- `GET /api/accounts/{id}/activity`: rimosso `baseCategory` dagli item e dai parametri. `merchantCategoryId`/`merchantCategoryName` sono valorizzati anche per le categorie di sistema; `categoryAutomatic` vero per le assegnazioni automatiche. `merchantCategoryId=<id>` filtra anche le categorie di sistema; `uncategorized=true` restituisce solo i movimenti senza categoria. Filtri e paginazione applicati in SQL prima della pagina.
- `summary.merchantCategorySlices`: `{categoryId,label,amount,weight}`; `categoryId` nullo solo per Da categorizzare. Rimossi `operationType` e `baseCategory`.
- `GET /api/imports/{id}/categories[/resolve]`: le righe non da specializzare hanno la categoria di sistema con il suo id (`automatic: true`).
- `PUT .../movements/{movementId}/merchant-category` e `PUT /api/imports/{id}/rows/{position}/category` accettano `keywords` facoltativo (max 160 caratteri, 1–12 parole). Compilato: richiede `categoryId`, le parole devono comparire tutte nella voce (409 altrimenti); salva la regola della famiglia e riclassifica subito le voci non manuali di tutti i conti e delle anteprime aperte.
- `GET .../similar?keywords=…` (movimento o riga): con parole chiave il conteggio riguarda tutta la famiglia (movimenti e righe di anteprima non manuali, voce corrente inclusa); senza, resta l'esercente simile nel conto o nell'anteprima. I `POST .../similar` con `keywords` verificano lo stesso conteggio (`expectedCount`) e si comportano come il salvataggio con parole chiave.
- `GET /api/merchant-keyword-rules`: `[{keywords,categoryId,categoryName,updatedAt}]` della famiglia, parole normalizzate e ordinate.
- `PUT /api/merchant-keyword-rules` `{keywords,categoryId}`: crea o cambia la regola e riclassifica; 200 con la regola, 400 parole non valide, 404 categoria non della famiglia o rimossa.
- `DELETE /api/merchant-keyword-rules?keywords=…`: 204, le voci automatiche tornano al riconoscimento; 404 se la regola non esiste nella famiglia.
- Tutte le scritture richiedono sessione e CSRF (401/403); dati di altre famiglie: 404.

## Parole chiave manuali — V11, 30 novembre 2026

I due GET delle occorrenze simili accettano `keywords` facoltativo; i due POST di salvataggio multiplo lo accettano nel JSON insieme a version/categoryId/expectedCount. Assente o vuoto mantiene il confronto automatico. Compilato cerca tutte le parole intere nella descrizione originale, indipendentemente dall'ordine, normalizzando maiuscole/accenti/punteggiatura. Massimo 160 caratteri e 12 parole distinte; input di sola punteggiatura o eccessivo: 400. Nessuna semantica regex o SQL. Se la voce corrente non corrisponde, GET restituisce count zero e il POST non procede con un conteggio positivo.

Il comando singolo non usa né ricorda le parole chiave. Quello multiplo verifica nuovamente lo stesso criterio e il conteggio, conserva le altre scelte manuali e salva la regola canonica in merchant_keyword_rules per la famiglia/autore della sessione. Rimangono 401/403/404 e 409 per risorse/versioni/conteggi non validi. Le regole attive precedono l'abbinamento automatico dell'esercente, con precedenza al maggior numero di parole distinte; parità fra categorie diverse lascia la voce irrisolta. Non si applicano ai movimenti che usano la causale base. Nessuna riscrittura monetaria o dei payload. [Decisione](../decisions/0021-manual-keywords.md).

## Salvataggio multiplo esplicito — 30 novembre 2026

- `GET /api/imports/{id}/rows/{position}/similar`: `{count}`, con voce corrente inclusa e altre scelte manuali escluse; solo anteprima, 409 se confermata.
- `POST /api/imports/{id}/rows/{position}/category/similar`: `{version,categoryId,expectedCount}`, tutti obbligatori, versione >=0 e conteggio >=1. Salva nella stessa anteprima le occorrenze previste e ricorda l'associazione; risposta `{count}`.
- `GET /api/accounts/{accountId}/movements/{movementId}/similar`: stesso conteggio nello storico del solo conto, oltre eventuali filtri UI di periodo.
- `POST /api/accounts/{accountId}/movements/{movementId}/merchant-category/similar`: stesso body e risposta, con applicazione al solo conto e altre scelte manuali escluse.

GET autenticati e limitati alla famiglia; POST anche CSRF. 400 input invalido, 401 anonimo, 403 CSRF, 404 risorsa/categoria estranea o inesistente, 409 versione/conteggio cambiati. Conteggio e assegnazione condividono il criterio di similitudine; transazione con lock famiglia/conto, nessuna modifica parziale o monetaria. Categoria deve essere selezionabile secondo le regole già definite. Il comando singolo della nuova UI invia rememberMerchant=false e non copia la scelta né apprende associazioni. Il comando multiplo usa le API dedicate, applica assegnazioni manuali e ricorda l'esercente per i caricamenti successivi. Il precedente parametro rememberMerchant resta compatibile per i client esistenti.

Il campo ESERCENTE viene isolato prima di rimuovere i metadati bancari. Le vecchie chiavi salvate sono reinterpretate in memoria, senza migrazione. [Decisione](../decisions/0020-explicit-similar-occurrences.md).

## Causale di base e obblighi selettivi — 30 novembre 2026

La categoria effettiva usa la scelta manuale, oppure la categoria da esercente per POS/carte e bonifici ordinari, oppure la causale/tipo bancario per gli altri. Stipendi e giroconti espliciti non richiedono affinamento, anche quando indicati come bonifico. Quickard fornisce il contesto carta. Causali non riconosciute restituite come base testuale (massimo 120 caratteri), assenza come Altre operazioni. Nessuna nuova riga nel dizionario e nessuna migrazione.

`GET/POST imports/{id}/categories[/resolve]` aggiungono `refinementRequired`; categoryName può essere una categoria base con categoryId nullo. `categoriesRequired=true` alla conferma verifica solo le righe con refinementRequired e senza scelta. La UI segue lo stesso predicato; niente richieste obbligatorie per i casi base. Scelte manuali mantenute.

`activity.items` aggiunge `baseCategory` nullable e `refinementRequired`; merchantCategoryName è il nome effettivo anche per le causali, merchantCategoryId resta nullo per una base derivata. merchant è disponibile solo per i movimenti da affinare. L'API dei movimenti tabellari restituisce la stessa categoria effettiva in classification.

`summary.merchantCategorySlices` aggiunge `baseCategory` per le sezioni da causale, con UUID nullo. Le sezioni si distinguono per UUID oppure baseCategory; baseCategory nullo insieme all'UUID nullo identifica Da categorizzare. `activity?baseCategory=...` filtra il nome base esatto, prima della paginazione e nello stesso ambito famiglia/data/segno. Non combinabile con merchantCategoryId/uncategorized; input vuoto o oltre 120 caratteri: 400. Il filtro uncategorized seleziona solo le voci senza categoria e senza base, non tutti gli UUID nulli. [Decisione](../decisions/0019-bank-cause-and-refinement.md).

## Similitudine e categorie senza sottolivelli — V10, 30 novembre 2026

`POST /api/imports/{id}/categories/resolve` ricalcola le righe non manuali di un'anteprima e restituisce la stessa lista di GET categories. Sessione/CSRF obbligatori: 401 anonimo, 403 CSRF, 404 batch estraneo, 409 batch confermato o conto archiviato. Nessuna modifica allo storico. Versioni incrementate solo per chiave/categoria effettivamente cambiate; serializzazione sulla famiglia. Anche una scelta con rememberMerchant ricalcola le righe non manuali simili della stessa anteprima.

Il riconoscitore usa regole esatte prioritarie, poi similitudine fra token distintivi (soglia 880/1000, margine minimo fra categorie 80), con indizi lessicali coerenti. Ambiguità e conflitti restano irrisolti. Regole/caricamenti limitati alla famiglia e categorie attive. [Dettagli e limiti](../decisions/0018-similarity-flat-categories.md).

Il dizionario ora è piatto: POST merchant-categories accetta il nome, parentId deve essere nullo (400 altrimenti). Risposta compatibile con parentId/subcategory nulli. Le 15 categorie principali sono le sole voci iniziali nelle nuove famiglie. V10 trasferisce le assegnazioni delle vecchie sottocategorie ai genitori conservando versioni aggiornate, regole e dati bancari, poi rimuove i figli. Rimane la cancellazione delle voci inutilizzate e la disabilitazione di quelle assegnate.

## Categoria unica e risoluzione esercente — V8/V9, 30 novembre 2026

- L'upload tenta la categoria sulle righe valide, mediante regole esatte della famiglia o indizi lessicali non ambigui. Payload bancario immutato; categorie e chiave esercente in metadati separati.
- `GET /api/imports/{id}/categories`: righe valide `{position,row,merchant,categoryId,categoryName,version,automatic}`. 401 anonimo, 404 batch estraneo. Non crea movimenti né modifica scelte.
- `PUT /api/imports/{id}/rows/{position}/category`: `{version,categoryId,rememberMerchant?}` con sessione/CSRF. 204 salva scelta in anteprima; se ricordata, aggiorna regola di famiglia e altre righe non manuali dello stesso esercente nello stesso batch. Categoria nulla svuota la scelta. 400 input invalido, 401 anonimo, 403 CSRF, 404 batch/riga/categoria estranea o categoria disabilitata, 409 versione obsoleta o batch già confermato. Conti archiviati non modificabili in anteprima.
- La conferma accetta `categoriesRequired` booleano, default false per compatibilità. La UI invia true: 409 se esiste una riga valida senza categoria attiva, prima di creare movimenti. Conferma atomica copia categorie, origine e autore senza alterare importi/date o payload. Retry già confermato idempotente.
- L'assegnazione al movimento accetta anche `rememberMerchant`, default false, ed è ora possibile per tutti i tipi bancari e segni. Non modifica retroattivamente altri movimenti confermati. Restano controllo versione/famiglia/CSRF e blocco delle nuove assegnazioni a categorie disabilitate.
- `activity.items` aggiunge `merchant` e `categoryAutomatic`. `movements.items.classification` restituisce il nome categoria o Da categorizzare, invece del vecchio valore fisso UNCLASSIFIED.
- `summary.merchantCategorySlices` raggruppa tutte le uscite per categoria, con `operationType:null`; pesi normalizzati una sola volta sul totale delle uscite. Categoria nulla significa Da categorizzare. I vecchi tipi tecnici/API rimangono per compatibilità, senza secondo campo modificabile nella UI.

[Decisione e limiti](../decisions/0017-unified-category-merchant-resolution.md).

## Dizionario merceologico — catalogo V6, gestione V7, 30 novembre 2026

`merchant_categories` conserva il dizionario di famiglia, inizializzato con le 15 macro/54 sottocategorie richieste; non è un elenco frontend. `GET /api/merchant-categories` restituisce le sole voci selezionabili, in ordine di catalogo; `includeArchived=true` include quelle disabilitate dello storico. Ogni voce aggiunge `macrocategory`, `subcategory`, `parentId` nullable e `archived` booleano a `id,name`. `name` è il nome completo mostrato nei riepiloghi; parentId identifica la macrocategoria. Voci personalizzate precedenti conservate.

`POST /api/merchant-categories` accetta `{name,parentId?}`: parentId nullo crea una macro; un ID della propria famiglia crea una sottocategoria, massimo due livelli. Nome e nome completo entro 80 caratteri. 201 creazione/riuso; riuso di un nome disabilitato riattiva solo quella voce. 400 nome/livello invalido, 404 parent estraneo o disabilitato, 409 stesso nome in altro livello. Famiglia/autore da sessione, 401 anonimo e 403 CSRF mancante.

`DELETE /api/merchant-categories/{id}` restituisce 204 dopo rimozione atomica: voce senza assegnazioni cancellata fisicamente; voce usata marcata archived e non più assegnabile. Una macro include i figli, mantenendo i soli elementi necessari allo storico. 401 anonimo, 403 CSRF mancante, 404 ID inesistente/estraneo. Nessun movimento o assegnazione cancellato. Il PUT di assegnazione restituisce 409 per una categoria disabilitata, salvo conservazione della stessa assegnazione già presente sullo stesso movimento. I filtri e i riepiloghi continuano a supportare categorie disabilitate. Serializzazione delle mutazioni del dizionario e dell'assegnazione sulla famiglia. [Decisione](../decisions/0016-merchant-category-dictionary.md).

## Categorie merceologiche POS/carte — 30 novembre 2026

- `GET /api/merchant-categories`: categorie `{id,name}` della famiglia; 401 anonimo.
- `POST /api/merchant-categories`: `{name}` di 1–80 caratteri, trim; 201 categoria creata o nome già presente riusato nella stessa famiglia senza distinzione maiuscole/minuscole. Sessione e CSRF, 400 nome invalido, 403 token mancante. Nessuna condivisione fra famiglie.
- `PUT /api/accounts/{accountId}/movements/{movementId}/merchant-category`: `{version,categoryId}`; `categoryId:null` rimuove l'assegnazione. 204 successo, 400 dati invalidi, 401 anonimo, 403 CSRF, 404 risorsa/conto/categoria di altra famiglia, 409 versione obsoleta o assegnazione a movimento non POS/carta. Famiglia e autore dalla sessione. Conti archiviati consultabili e classificabili; nessun importo/data modificato.
- `activity` accetta `merchantCategoryId` oppure `uncategorized=true`, mutuamente esclusivi; filtro prima della paginazione e combinabile con tipo/segno/date. La risposta include ID/nome/versione categoria manuale e `sourceMerchantCategory` come riferimento grezzo del tracciato.
- `summary.merchantCategorySlices` aggiunge `{operationType,categoryId,label,amount,weight}` per POS/carte, con ID nullo per Da categorizzare. Totali e pesi normalizzati separatamente per POS e carte, senza duplicare movimenti o alterare i totali di cassa.

## Tipo bancario manuale — 30 novembre 2026

`PUT /api/accounts/{accountId}/movements/{movementId}/operation-type`: sessione della famiglia e CSRF obbligatori. JSON `{version, automatic:false, operationType}` conferma il tipo; `{version, automatic:true, operationType:null}` ripristina il riconoscimento. Versione obbligatoria, intera e non negativa. Tipo obbligatorio solo in modalità manuale; tipi enum validi come nella torta. 204 successo, 400 input invalido, 401 anonimo, 403 CSRF, 404 conto/movimento inesistente o estraneo, 409 versione obsoleta. Nessun importo/data/provenienza modificabile con questa API. Scelta manuale persistita, prioritaria, senza creazione implicita di regole.

`activity.items` espone `operationTypeSource=AUTOMATIC|MANUAL`, `operationTypeVersion` e `manualOperationType` nullable, oltre al tipo effettivo. Torta e filtro per tipo rispettano l'override manuale. Nuovi tipi tecnici: `CARD`, `INTERNAL_TRANSFER`, `TOP_UP`, `TAX`, `INSTALLMENT`; i giroconti rimangono nei totali di cassa finché non esiste un collegamento di trasferimento confermato.

## Storico nella vista del conto — 30 novembre 2026

`GET /api/accounts/{id}/activity?direction=ALL&page=0&size=50`: lettura autenticata della propria famiglia, 401 anonimo, 404 conto estraneo/inesistente, 400 filtri o paginazione invalidi. Senza filtri temporali include tutto lo storico confermato. `direction=ALL|INCOMING|OUTGOING`, default ALL: rispettivamente tutti gli importi (zero incluso), solo importi > 0 o < 0, con confronto NUMERIC nel backend. Nessuna classificazione economica implicita. `size` 1–200, `page` 0–100000.

Risposta `{items,total,page,size}`; ogni elemento contiene `id`, `date`, `dateKind`, `amount` decimale esatto come stringa, `currency`, `cause` nullable, `description`, `operationType` effettivo e i metadati manuali descritti sopra. Parametro facoltativo `operationType=POS|SEPA|WITHDRAWAL|TRANSFER|FEES|CARD|INTERNAL_TRANSFER|TOP_UP|TAX|INSTALLMENT|UNKNOWN`: filtro sul tipo effettivo condiviso con la torta (manuale prioritario, altrimenti automatico), applicato prima della paginazione, con conteggio totale delle sole corrispondenze. Tipo non valido: 400; assenza del parametro: tutti i tipi. `UNKNOWN` seleziona Da classificare. Il click sulla torta/legenda nella UI invia tipo, direzione OUTGOING e medesimo periodo/data del grafico.

Parametri opzionali `dateKind=BOOKING|VALUE|OPERATION`, `from` e `to` ISO inclusivi: Dal/Al entrambi presenti oppure entrambi assenti; un intervallo richiede il tipo di data. Date invalide, ordine invertito o intervallo incompleto: 400. Con tipo esplicito nessun fallback, solo righe con la data richiesta; l'eventuale intervallo si applica alla stessa data. La UI della vista conto invia lo stesso periodo/tipo del grafico. Senza filtri temporali rimane disponibile tutto lo storico, con priorità contabile/operazione/valuta. Il tipo effettivo viene sempre restituito e mostrato. Ordine decrescente per data, poi ID stabile.

La causale è quella della riga sorgente MPS conto XLSX; altri adapter restituiscono assenza se il tracciato non ha una causale distinta. Nessuna inferenza dalla descrizione o dalla categoria merceologica. Se vi sono più provenienze, si usa una sola riga ordinata per batch, posizione e ID; ogni movimento canonico compare una volta. L'originale e il payload sorgente non sono inclusi nella risposta.

## Importazioni MPS — contratto del nuovo incarico

Tutti i membri della famiglia possono importare nel proprio conto, senza distinzione tra utente e titolari. Ogni lettura/scrittura verifica la famiglia derivata dalla sessione. Tutte le mutazioni richiedono CSRF; 401 anonimo, 403 CSRF mancante, 404 risorsa estranea, 400 dati/file non supportati, 413 limiti upload, 409 conflitto o sovrapposizione non risolvibile.

| Metodo e percorso | Risultato |
| --- | --- |
| GET /api/importers | Tracciati/versioni supportati e relative date disponibili |
| POST /api/accounts/{accountId}/imports | Multipart `file` e `importerId`; 201 anteprima persistita, senza movimenti; file identico sullo stesso conto restituisce la stessa importazione |
| GET /api/imports?accountId=UUID | Importazioni della famiglia; filtro conto facoltativo |
| GET /api/imports/{id} | Riepilogo e righe dell'anteprima/conferma, errori localizzati e stato; importi come stringhe decimali |
| POST /api/imports/{id}/confirm | JSON `{version, accountConfirmed:true}`; conferma atomica e idempotente, nessuna importazione parziale |
| GET /api/imports/{id}/original | Originale protetto come allegato con nome generato, senza usare il nome bancario caricato |
| DELETE /api/imports/{id} | 204, elimina importazione, originale, righe e soli movimenti privi di altra provenienza; nessun soft delete |
| GET /api/accounts/{id}/movements?page=0&size=50&dateKind=BOOKING&from=YYYY-MM-DD&to=YYYY-MM-DD&importId=UUID | Pagina di movimenti confermati, ordinata per data e ID; `BOOKING`, `VALUE` o `OPERATION`, nessun fallback di data. Conta separatamente le righe senza la data richiesta |

Limiti iniziali: file 5 MiB, massimo 5000 righe dati; XLSX espanso 20 MiB, massimo 128 componenti ZIP, un solo foglio, nessuna macro/link esterno/formula. QIF Bank UTF-8 con date `dd/MM/uuuu` e importi italiani; altri dialetti rifiutati. Importer distinti per i due XLSX osservati e per il QIF; selezione esplicita, mai dal solo nome del file. Originali e righe sorgenti nel DB, sotto gli stessi controlli della famiglia, non nelle risorse web o in Git.

Sovrapposizioni temporali con importazioni confermate dello stesso conto bloccate con 409, senza deduplicare per data/descrizione/importo. Il confronto avanzato resta futuro. Fino a tale confronto non si mescolano tracciati diversi nello stesso conto già importato. Nessuna copertura completa o riconciliazione dedotta dalle date minime/massime. Movimenti importati indicati come da classificare; nessun report o IA.

Contratto stabilito prima dell'implementazione; OpenAPI generata dall'app su `GET /api/openapi`, autenticata. Bootstrap e anagrafiche; nessuna importazione, report o IA.

| Metodo e percorso | Autenticazione / risultato |
| --- | --- |
| GET /api/auth/csrf | Anche anonimo; token CSRF e nome header, sessione tramite cookie HttpOnly |
| POST /api/auth/login | Form URL encoded username/password + header CSRF; 204, 401 credenziali errate, 429 tentativi eccessivi |
| POST /api/auth/logout | Autenticato + CSRF; 204, sessione invalidata |
| GET /api/connection | Autenticato; utente corrente e famiglia corrente verificati dal backend |
| GET /api/families/{id} | Autenticato; solo propria famiglia, 404 per ID non appartenente |
| GET /api/admin/users | Solo amministratore; utenti della propria famiglia |
| POST /api/admin/users | Solo amministratore + CSRF; JSON username/password/role; 201, 400 invalido, 409 duplicato |
| POST /api/admin/users/{id}/disable | Solo amministratore + CSRF; utente della propria famiglia, 204, 404 estraneo, 409 disattivazione propria utenza |

Tutte le altre API richiedono autenticazione, nessun signup pubblico. Login e logout ruotano il token CSRF: recuperarlo di nuovo dopo login. Richieste mutanti senza token valido: 403. Errori JSON con `message`, senza password, stack trace o informazioni bancarie; risposta anonima 401, permesso insufficiente 403. Nessun dato o credenziale reale negli esempi o nei test.

## Persone, conti e gruppi — decisione del 27 novembre 2026

Tutti i membri autenticati possono leggere e modificare le anagrafiche della propria famiglia. La famiglia deriva dalla sessione, mai dal payload. ID estranei o inesistenti, anche nelle liste di associazioni: 404 senza dettagli; dati invalidi: 400; conflitti di integrità: 409. POST/PUT/DELETE richiedono CSRF. Cancellazione fisica autorizzata dall'utente il 30 novembre 2026, con conferma esplicita nella UI.

| Metodo e percorso | Dati e risultato |
| --- | --- |
| GET /api/persons, /api/accounts, /api/groups | Liste della famiglia, inclusi gli archiviati |
| GET /api/persons/{id}, /api/accounts/{id}, /api/groups/{id} | Singola risorsa della famiglia |
| POST /api/persons | `{name, archived}` → 201, persona distinta dall'utente |
| PUT /api/persons/{id} | Sostituzione `{name, archived}` → 200 |
| POST /api/accounts | `{name, ownershipType, ownerIds, archived}` → 201 |
| PUT /api/accounts/{id} | Stesso payload completo; tipo e titolari sostituiti atomicamente → 200 |
| DELETE /api/accounts/{id} | 204; elimina atomicamente conto, titolarità, collegamenti ai gruppi, importazioni, originali, righe e movimenti del conto. Persone, gruppi e altri conti conservati |
| DELETE /api/persons/{id} | 204; elimina persona e collegamenti ai gruppi. 409 se è titolare di qualsiasi conto, anche cointestato o archiviato; prima vanno eliminati i suoi conti |
| DELETE /api/groups/{id} | 204; elimina gruppo e sole associazioni, senza eliminare persone, conti o storico |
| POST /api/groups | `{name, personIds, accountIds, archived}` → 201 |
| PUT /api/groups/{id} | Stesso payload completo; associazioni sostituite atomicamente → 200 |
| POST /api/groups/preview | `{personIds, accountIds}` → 200, conti effettivi senza salvare il gruppo |
| GET /api/groups/{id}/accounts | 200, conti effettivi risolti al momento dal backend |

Nomi: 1–100 caratteri, con trim al salvataggio; `archived` booleano obbligatorio. ID UUID, liste obbligatorie senza null o ripetizioni (massimo 1000 elementi). `ownershipType`: `PERSONAL` con un titolare oppure `JOINT` con almeno due. Valuta EUR esplicita e non modificabile in questa fase; nessuna ripartizione monetaria. Un nuovo conto non può essere privo di titolare. Il bootstrap non contieneva tabelle conti: nessun conto legacy da assegnare, nessun dato o titolare sintetico creato dalla migrazione.

Persona: `{id, name, archived}`. Conto: `{id, name, ownershipType, ownerIds, currency, archived}`. Gruppo: `{id, name, archived, personIds, accountIds, effectiveAccounts}`. Le liste di ID rappresentano solo le associazioni esplicite; `effectiveAccounts` e l'anteprima sono calcolati dalla stessa risoluzione backend. Includere una persona include dinamicamente i suoi conti `PERSONAL`; i `JOINT` richiedono aggiunta esplicita. Ogni ID di conto compare una sola volta. Nessun gruppo annidato, nessuna copia di movimenti o relazione derivata persistita.

La composizione corrente vale per tutto lo storico. L'archiviazione è reversibile e preserva titolarità, associazioni e risoluzione (archiviati segnalati in UI); non introduce filtri storici. `inserted_at` sulle relazioni di gruppo è solo metadato: le associazioni mantenute conservano il timestamp; quelle rimosse e reinserite ricevono un nuovo timestamp. PUT applica l'intera configurazione in una transazione; scritture concorrenti della stessa famiglia serializzate, con prevalenza dell'ultima configurazione valida.


## Riepilogo mensile conto/gruppo

Nuovo incarico utente: grafico a torta selezionando conto o gruppo, periodo modificabile e frecce mensili. API implementate e verificate in questa attivita:

- `GET /api/accounts/{id}/summary` e `GET /api/groups/{id}/summary`, autenticazione di famiglia; 401 anonimo, 404 oggetto inesistente o di altra famiglia, 400 filtri non validi. Sola lettura.
- Parametri opzionali `dateKind=BOOKING|VALUE|OPERATION`, `from` e `to` ISO inclusivi, entrambi presenti oppure entrambi assenti. Senza periodo: mese di calendario della data piu recente del perimetro con il tipo scelto; nessun movimento datato: mese corrente Europe/Rome. Senza tipo: contabile se presente, altrimenti operazione, altrimenti valuta; il tipo risolto viene restituito. Nei gruppi nessuna sostituzione per singolo conto.
- Risposta: `from`, `to`, `dateKind`, `availableDateKinds`, `accounts` (id, nome, archivio, conteggio righe senza la data scelta), `movementCount`, `missingDate`, `incoming`, `outgoing`, `net`, `outgoingSlices`. Importi EUR come stringhe decimali esatte; uscite in valore assoluto; net variazione di cassa firmata, mai saldo del conto. Slice: `label`, `amount`, `weight` intero normalizzato esclusivamente grafico.
- Ogni slice espone anche `type`, identificativo stabile dello stesso enum usato da activity, inclusi carte/giroconti/ricariche/tributi/rate. Il tipo manuale prevale sul riconoscimento automatico. La presentazione dei tre totali mostra entrate con `+`, uscite con `-` e variazione col proprio segno; questo non cambia i valori API o le formule.
- Dal 30 novembre 2026 `outgoingSlices` raggruppa per tipo bancario riconosciuto: Pagamenti POS, Addebiti SEPA, Prelievi, Bonifici, Commissioni e Da classificare per i casi non riconosciuti/ambigui. Precedenza alla causale sorgente; in assenza di causale riconosciuta si ammettono solo diciture esplicite in apertura della descrizione. Nessuna classificazione persistita o economica; i bonifici restano nelle uscite senza inferire trasferimenti interni. Ogni uscita compare una volta, gli importi delle slice sommano esattamente al totale e i pesi grafici interi sommano a 1.000.000. Entrate fuori dalla torta. Dati non riconciliati e righe senza data segnalati nella UI.
- Aggregazione backend senza paginazione; movimenti canonici confermati, conti del gruppo risolti con `GroupAccountResolver`, senza duplicati, archiviati inclusi e composizione corrente applicata a tutto lo storico. Nessuna nuova tabella, migrazione o appartenenza derivata.
