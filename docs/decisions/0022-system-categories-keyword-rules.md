# ADR 0022 — Categorie di sistema, classificazione salvata e regole a parole chiave di famiglia

Data: 30 novembre 2026. **Stato: richiesto dall'utente, implementato e verificato** (vedi sotto). Sostituisce le parti di [ADR 0019](0019-bank-cause-and-refinement.md) sull'etichetta di base calcolata in lettura e le parti di [ADR 0021](0021-manual-keywords.md) su ambito e salvataggio delle parole chiave. Anticipa il passo 4 del refactoring (classificazione persistita).

## Contesto

Le categorie di base (Giroconti, Stipendi, Addebiti SEPA, Imposte e tributi…) erano etichette derivate a ogni lettura dalla causale, non voci del dizionario. Un'imposta pagata con carta, che richiede la scelta merceologica, non poteva confluire nella stessa voce di un F24 riconosciuto. Le parole chiave salvate valevano solo per i caricamenti futuri e, al salvataggio, solo nell'anteprima o nel conto correnti.

## Decisioni confermate dall'utente

- **Categorie di sistema a DB.** Ogni famiglia ha 9 categorie con `system_key`: Addebiti SEPA, Prelievi, Commissioni e spese bancarie, Giroconti, Ricariche, Imposte e tributi, Rate e finanziamenti, Stipendi, Altre operazioni. Visibili e selezionabili come le altre, collegate al riconoscimento per chiave e non per nome, **non rimovibili** (409). Un nome già presente viene riusato, mai duplicato.
- **Causali non riconosciute → Altre operazioni.** Nessuna categoria creata implicitamente dal testo della causale.
- **Classificazione salvata sul movimento (V12).** Alla conferma si copiano causale, categoria della banca e tipo di estratto (`source_cause`, `source_merchant_category`, `card_statement`) e si salvano tipo automatico, obbligo di scelta e `classification_version`. Letture, filtri, paginazione e torta usano queste colonne in SQL, senza rileggere il JSON sorgente.
- **Storico allineato una volta.** All'avvio un ricalcolo completa i movimenti con `classification_version` nulla (precedenti a V12) e allinea le anteprime aperte. Idempotente; le scelte manuali non vengono mai modificate.
- **Parole chiave come regola di famiglia.** Con il campo compilato, il salvataggio memorizza la regola e la applica subito a movimenti di tutti i conti e anteprime aperte della famiglia; vale poi per i caricamenti successivi. Campo vuoto: Salva resta singolo, senza apprendimento.
- **Regole su ogni tipo bancario.** Le parole chiave prevalgono anche sulla categoria di sistema (es. addebito SEPA con parola ENEL → Casa).
- **Gestione delle regole** in Gestisci categorie: elenco, cambio categoria, eliminazione con conferma.

## Precedenza automatica

1. Scelta manuale: mai modificata.
2. Regola a parole chiave più specifica (più parole). A parità con categorie diverse: nessuna scelta automatica; i movimenti da specializzare restano da categorizzare, gli altri tengono la categoria di sistema.
3. Solo POS/carte/bonifici ordinari: associazioni esercente (esatte, simili, indizi) come in ADR 0018/0020.
4. Altri movimenti: categoria di sistema del tipo/causale; non riconosciuti → Altre operazioni.
5. Altrimenti Da categorizzare (solo movimenti da specializzare).

Le categorie assegnate da 2–4 sono *automatiche* (`category_automatic`) e si ricalcolano quando cambiano regole o tipo bancario; ogni cambio incrementa la versione della categoria, quindi un salvataggio su dati superati riceve 409. Solo la voce su cui l'utente salva diventa manuale. Eliminare una regola riporta le voci automatiche al riconoscimento con le regole rimaste.

## Limiti e conseguenze

- Corrispondenza per **parole intere** in qualunque ordine, non per sottostringa (invariato da ADR 0021): DOLCI FATE sì, DOLCIF no.
- Salvare o eliminare una regola ricalcola tutte le voci automatiche della famiglia con tutte le regole correnti, comprese le associazioni esercente: una categoria automatica non è uno stato protetto.
- Le voci categorizzate in passato con il comando multiplo restano registrate come manuali e quindi protette.
- `categoriesRequired` della conferma resta facoltativo come in ADR 0017 (scelta confermata dall'utente).
- API: rimossi `baseCategory` da attività e riepilogo e il filtro `activity?baseCategory=`; il filtro per categoria usa sempre `merchantCategoryId`. `MerchantSlice` perde `operationType`.

## Verifica

Vedi [STATUS](../STATUS.md): suite backend completa (PostgreSQL), test frontend e percorso browser di categorizzazione su database effimeri con dati sintetici. Al primo avvio sul DB locale Flyway applica V12 e il ricalcolo completa lo storico: non eseguito dall'agente sul DB dell'utente.
