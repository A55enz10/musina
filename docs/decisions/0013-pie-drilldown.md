# ADR 0013 — Torta grande e selezione dei movimenti

Data: 30 novembre 2026. **Stato: richiesto, implementato e verificato a spot.**

La vista conto mostra esclusivamente riepilogo e movimenti; pannello anagrafico, Nuovo conto e nota di archiviazione sono nascosti mentre il conto è selezionato. Rimangono accessibili dall'anagrafica tramite menu. Rimosso Chiudi riepilogo. Nome del conto e comandi sono compattati in una riga nei viewport ampi, con adattamento su quelli ridotti; intervallo personalizzato su riga aggiuntiva quando aperto.

Le tre sottocard mostrano segni espliciti: entrate positive, uscite negative e variazione col proprio segno; positivi verdi, negativi rossi e zero neutro. È sola formattazione di stringhe decimali: API, formule e somme restano invariati.

Torta portata a 460 px desktop/340 px mobile, raggio aumentato e legenda sotto. Click o tastiera su spicchio/legenda selezionano un identificativo bancario stabile e filtrano la lista sullo stesso periodo/data e sulla direzione Uscite. Il grafico resta completo per passare ad altri tipi. Secondo click sul tipo o Mostra tutti i tipi rimuovono il filtro tecnico, lasciando il filtro per segno visibile. Nessuna selezione o classificazione viene persistita.

`outgoingSlices.type` e `activity.items.operationType` condividono l'enum BankOperationType nel package imports. `activity?operationType=...` usa esattamente lo stesso riconoscimento della torta e filtra prima della paginazione. Per filtro tecnico attivo il backend classifica tutte le righe candidate del periodo prima di contare e paginare: il risultato è completo, ma intervalli molto ampi costano più della lettura paginata senza tipo. Nessun dato derivato salvato o nuova infrastruttura.

SVG statico ECharts con attributi accessibili generati da soli identificativi/etichette ammesse. Eventi React delegati sui path, Enter/Spazio e pulsanti di legenda nativi; nessuna istruzione o descrizione bancaria nel markup SVG, nessuno style inline introdotto. CSP invariata.

**Verificato:** compilazione TypeScript/Vite/Java e JAR. Un test PostgreSQL/HTTP mirato su filtro tipo combinato con date/segno, importi, UNKNOWN, pagine vuote e input invalido. Un solo test browser `activity.spec.ts` su database effimero: 60 movimenti sintetici, legenda POS → 16 righe, click reale sullo spicchio SEPA → 10 righe, reset → 35 uscite, conteggi/pagine, segni/colori, card che inizia coi totali, assenza di Nuovo conto e Chiudi riepilogo, desktop/mobile e CSP. Screenshot sintetici esaminati; Java e container temporanei arrestati dal runner, DB locale invariato. Dopo la prova sono stati solo rifiniti larghezza dei comandi e occultamento della nota, con ricompilazione; test non ripetuti per quei ritocchi. Nessuna suite completa, CI remota o verifica con dati reali in questa attività. Nessun commit/push/merge.

Il runner accetta `MUSINA_E2E_SPEC=activity.spec.ts` per eseguire a spot il solo file richiesto; senza selezione mantiene l'esecuzione ordinaria. Parametro validato e passato come argomento strutturato, senza shell.
