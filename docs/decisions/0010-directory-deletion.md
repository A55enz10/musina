# ADR 0010 — Menu anagrafiche e cancellazione definitiva

Data: 30 novembre 2026. **Stato: decisione confermata dall'utente, implementata e verificata localmente su dev.**

Conti, Persone e Gruppi nel menu laterale espandono l'elenco, con voce Aggiungi nuovo... e cestino distinto dalla selezione. Selezionare conto o gruppo apre il riepilogo; selezionare una persona apre il suo editor. Ogni cancellazione richiede una modale che nomina l'elemento e descrive gli effetti; annullare non invia richieste mutanti.

L'utente autorizza la cancellazione definitiva del conto con tutto il suo storico: importazioni, originali, righe, provenienze e movimenti, oltre a titolarità e collegamenti espliciti ai gruppi. Persone, gruppi e altri conti restano. Cancellare un gruppo elimina solo raggruppamento e associazioni. Cancellare una persona è bloccato finché possiede conti, anche archiviati o cointestati; prima vanno eliminati i suoi conti. Nessuna cancellazione automatica dei conti alla rimozione della persona.

Questa scelta aggiorna il precedente contratto che esponeva solo archiviazione; l'archiviazione rimane disponibile e conserva lo storico. Le nuove DELETE richiedono sessione e CSRF, isolano la famiglia e operano in transazione. Per il conto si serializza anche rispetto alle importazioni usando il lock del conto; non si modificano migrazioni già esistenti o dati locali per verificare il comportamento.

Verifiche e limiti in [verifica delle cancellazioni](../verification/directory-deletion.md). Nessun commit, push o merge.
