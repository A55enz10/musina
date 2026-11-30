# ADR 0005 — Persone, titolarità e gruppi

Data: 27 novembre 2026. **Stato: decisione confermata esplicitamente dall'utente.** Implementazione locale su `dev`; esiti delle verifiche in [anagrafiche](../verification/accounts.md).

Aggiornamento del 30 novembre 2026: oltre all'archiviazione, l'utente ha autorizzato cancellazioni definitive con modale; effetti e blocco delle persone titolari in [ADR 0010](0010-directory-deletion.md).

La persona è distinta dall'utente di accesso e appartiene alla famiglia. Tutti i membri mantengono la visibilità e la gestione condivise: titolarità non significa autorizzazione privata. Nessuna creazione automatica di persone da utenti o di titolari da chi crea un conto.

Un conto `PERSONAL` ha un titolare, un conto `JOINT` almeno due; titolari distinti della stessa famiglia. Nessuna quota monetaria o ripartizione automatica fra titolari. Tipo e insieme dei titolari vengono modificati atomicamente. L'archiviazione è reversibile, senza eliminare titolari o appartenenze.

Un gruppo include persone e conti esplicitamente. Il suo perimetro è l'unione distinta dei conti espliciti e dei conti `PERSONAL` posseduti dalle persone incluse. I conti `JOINT` entrano soltanto se espliciti. Un nuovo conto personale entra dinamicamente; passare da personale a cointestato lo esclude dal contributo della persona, mantenendo l'eventuale inclusione esplicita. Nessun gruppo annidato.

La composizione corrente vale sull'intero storico; i timestamp di inserimento delle relazioni sono metadati. Archiviare persone, conti o gruppi non restringe il perimetro storico; gli elementi archiviati rimangono visibili e selezionabili con indicazione dello stato.

La risoluzione è centralizzata in `GroupAccountResolver`, condivisa da anteprima, lettura gruppo e futuro uso nei report. Non si persistono appartenenze derivate, copie di movimenti o cache del perimetro. Letture composte in snapshot coerente; scritture applicative della stessa famiglia serializzate, PUT completo con prevalenza dell'ultima configurazione valida.

Schema coerente con i nomi plurali del bootstrap: `persons`, `accounts`, `account_owners`, `account_groups`, `group_persons`, `group_accounts`. Chiavi esterne composite `(family_id, id)` impediscono collegamenti fra famiglie. Trigger differibili controllano la cardinalità dei titolari a fine transazione; le modifiche ai titolari aggiornano la versione del conto per impedire anomalie concorrenti anche con snapshot obsoleti.

Solo nuova migrazione V2, V1 immutata. Lo schema V1 reale non contiene conti: nessun legacy senza titolare da trasformare, nessun dato inventato e nessun reset. Se in una futura migrazione esistessero conti senza titolare, andrebbero preservati con uno stato esplicito di assegnazione da completare: non attribuirli a utenti o persone inventate. Non introdurre tale stato per i nuovi conti validi.

Il presente incarico anticipa soltanto l'anagrafica prevista negli incrementi 2 e 4. Importazioni, report, tipologie bancarie, copertura e IA restano fuori ambito.

Fonti tecniche ufficiali consultate il 27 novembre 2026: [PostgreSQL 18 — constraint trigger differibili](https://www.postgresql.org/docs/18/sql-createtrigger.html), [vincoli e chiavi esterne composite](https://www.postgresql.org/docs/18/ddl-constraints.html). La documentazione non sostituisce le prove su PostgreSQL reale.
