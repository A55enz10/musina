# ADR 0023 — Natura economica sulla categoria e primo report

Data: 30 novembre 2026. **Stato: scelte confermate dall'utente, implementato e verificato** (vedi sotto). Attua le formule di [DOMAIN.md](../DOMAIN.md#natura-economica-e-formule--proposto) e anticipa CATEGORY-NATURE (incremento 5) e una prima parte dell'incremento 6.

## Decisioni confermate dall'utente

- **Natura sulla categoria**, modificabile nel dizionario; nessuna seconda classificazione per movimento. Mappatura predefinita: Stipendi → reddito; Giroconti e Ricariche → trasferimento; Rate e finanziamenti → altra uscita (mutuo); categorie dell'utente, Addebiti SEPA, Prelievi, Commissioni, Imposte → consumo; Altre operazioni → da chiarire. Movimenti senza categoria → da chiarire.
- Due nuove categorie di sistema selezionabili, mai assegnate dal riconoscimento: «Investimenti / Versamenti PAC» (altra uscita) e «Altre entrate» (altra entrata, es. disinvestimenti).
- Un accredito in una categoria di consumo è un **rimborso** e riduce i consumi del proprio periodo, senza valore assoluto.
- **Voce di menu «Report»** dedicata, per conto o gruppo, periodo mese/anno/intervallo e data di riferimento scelta.
- Contenuto: riepilogo entrate/uscite/differenza, dettaglio per voce, consumi per categoria con periodo precedente, andamento degli ultimi 12 mesi, drill-down sui movimenti di ogni voce.
- **Trasferimenti esclusi** da entrate e uscite, in una sezione «Trasferimenti da verificare» senza collegamento automatico (resta all'incremento 4).

## Formule implementate

Partizioni esclusive per natura della categoria: redditi R, consumi C, altre uscite O, altre entrate A, trasferimenti T, da chiarire N. Entrate `I = R + A`, uscite `U = C + O`, differenza `D = I − U`. Il report mostra anche la variazione di cassa `Δ` e verifica `Δ = D + T + N`; se non torna lo segnala. Importi in NUMERIC/BigDecimal, aggregazioni in SQL; i pesi interi servono solo a grafici e percentuali. Periodo precedente: stessi mesi interi, altrimenti stessa durata in giorni. Andamento: dodici mesi fino al mese di fine periodo, con mesi senza movimenti distinti da mesi a zero.

## Aggiornamento del 30 novembre 2026 (confermato dall'utente)

- Grafici doppi: uscite per categoria e, sotto, entrate per categoria, sia nel report sia nella vista conto/gruppo; andamento mensile in due grafici a una serie (uscite sopra, entrate sotto).
- Anche la vista conto/gruppo esclude i movimenti con natura trasferimento da entrate, uscite e grafici e li riporta in una nota con il netto; la variazione di cassa resta quella reale. Nei gruppi i giroconti con entrambi i lati categorizzati come trasferimento si compensano. Nessun collegamento automatico per sola data e importo (regola confermata in DOMAIN.md).
- Sette accrediti del Conto comune che corrispondono a ricariche del personale restano «Regali e ricorrenze» per scelta dell'utente.

## Limiti

- Natura per categoria, non per singolo movimento: una categoria con usi misti richiede di separarla.
- Nessun collegamento dei giroconti né distinzione Tᵢ/Tₚ/T?: tutti in T «da verificare».
- Categorie di consumo con netto negativo (rimborsi superiori alle spese) compaiono nell'elenco ma non nella ciambella, che rappresenta solo valori positivi (NEGATIVE-CHARTS resta aperto per i grafici).
- Il drill-down è in sola lettura; la categoria si modifica dalla vista conto.
- Il cambio di natura non ha anteprima dell'effetto sullo storico: vale subito per tutti i movimenti della categoria.

## Verifica

Vedi [STATUS](../STATUS.md) e [HISTORY](../HISTORY.md).
