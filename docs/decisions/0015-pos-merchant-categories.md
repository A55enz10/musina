# ADR 0015 — Categorie merceologiche dei POS

Data: 30 novembre 2026. **Stato: richiesta utente, implementata e verificata a spot.**

**Aggiornamento successivo:** il catalogo predefinito e la sua gestione a DB sono stati richiesti dall'utente e implementati in [ADR 0016](0016-merchant-category-dictionary.md), che supera qui la scelta iniziale di non prevedere tassonomia o cancellazione.

Categoria merceologica del pagamento distinta dal tipo bancario POS/carta. Categorie personalizzate della famiglia, create esplicitamente e assegnate al singolo movimento con conferma e controllo versione; nessuna regola implicita, deduzione della natura economica o modifica monetaria. La scelta resta fino a modifica/rimozione esplicita.

Quickard conserva una categoria nella fonte; mostrarla come riferimento senza inventare il significato di codici numerici. Conto XLSX e QIF non hanno un campo merceologico distinto nei tracciati attuali. Nessuna IA o inferenza certa dal solo nome dell'esercente.

Vista della torta per categorie dei POS/carte, con importi esatti, voce Da categorizzare e selezione coerente della lista per periodo/data/segno/tipo/categoria. La vista per tipi bancari rimane disponibile. V5 aggiunge categorie e assegnazioni con autore/data/versione, senza modificare V1–V4 o i campi bancari.

Le categorie appartengono alla famiglia; nomi di 1–80 caratteri, riusati senza distinzione maiuscole/minuscole. Nessuna tassonomia predefinita, rinomina, cancellazione o regola automatica in questo incremento. Cambiare il tipo bancario conserva l'assegnazione: la torta merceologica la utilizza solo finché il tipo effettivo è POS/carta. Totali di cassa invariati, categorie raggruppate e pesate separatamente per i due tipi. Un cambio di periodo conserva i filtri; tornando ai tipi bancari si rimuovono i filtri merceologici.

Verificati due test PostgreSQL/HTTP, un test parser Quickard con codice sintetico e un browser con creazione, assegnazione, filtro legenda/spicchio e rimozione; build/JAR riusciti. Solo DB effimeri e dati sintetici, nessuna migrazione eseguita sul DB locale. Suite complete non ripetute. Regole su esercenti, tassonomie bancarie e natura economica restano da progettare separatamente.
