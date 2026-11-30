# Stato attuale

Aggiornato al **30 novembre 2026**. Stato corrente sintetico; il dettaglio di ogni attività è in [HISTORY](HISTORY.md), le decisioni nell'[indice ADR](decisions/README.md).

## Git

- `master` al bootstrap `4acc94d`, CI remota verde ([esecuzione 45992322463](https://github.com/A55enz10/musina/actions/runs/45992322463)).
- `dev` al commit `fbcb1b5` (anagrafiche, import MPS, riepiloghi, categorizzazione). **Non committati:** formattazione automatica, categorie di sistema e regole di famiglia (V12), correzioni del refactoring, divisione dei servizi, ricalcolo esplicito, Oxlint, riordino documentazione, nuova grafica della vista conto, natura delle categorie e report (V13). Nessun push; la CI remota non ha verificato queste modifiche.

## Funzionalità implementate

- Accesso locale con sessione, CSRF, ruoli membro/amministratore, isolamento della famiglia.
- Persone, conti personali/cointestati, gruppi con perimetro dinamico; cancellazione definitiva.
- Import MPS (XLSX conto, Quickard, QIF): anteprima, conferma atomica e idempotente, originali protetti, cancellazione.
- Vista conto/gruppo: entrate e uscite senza trasferimenti (netto in nota, variazione di cassa reale), ciambelle di uscite ed entrate per categoria (palette validata, massimo 4 colori più Altro e Da categorizzare) con filtro dei movimenti, storico paginato su righe compatte.
- Classificazione: tipo bancario automatico o manuale; dizionario con 15 categorie dell'utente e 11 di sistema non rimovibili; riconoscimento esercente; regole a parole chiave applicate a tutta la famiglia e ai caricamenti successivi; comando Ricalcola classificazione. Scelte manuali sempre protette. [ADR 0022](decisions/0022-system-categories-keyword-rules.md).
- Report per conto o gruppo: entrate (redditi + altre entrate), uscite (consumi + mutuo/investimenti), differenza, trasferimenti e da chiarire a parte, consumi per categoria, andamento a 12 mesi e drill-down. Natura economica sulla categoria, modificabile. [ADR 0023](decisions/0023-category-nature-reports.md).
- Migrazioni Flyway V1–V13. Il DB locale dell'utente è stato svuotato dei movimenti del Conto personale per la reimportazione; V12/V13 vengono applicate al prossimo avvio.

## Verifica più recente (30 novembre 2026)

`gradlew clean build` con `npm ci`: Spotless, Prettier, typecheck, Oxlint (0 errori), 78 test backend su PostgreSQL effimero e 37 test frontend passati. 9 test browser sul JAR con database effimero e dati sintetici passati. Il DB locale non è usato dalle verifiche.

## Limiti noti

- Report: giroconti non collegati (tutti «da verificare»), natura solo per categoria, drill-down in sola lettura.
- Oxlint: 20 avvisi aperti (dipendenze mancanti e setState sincroni negli effect); correggerli cambia la logica dei componenti, da valutare caso per caso.
- ESLint non usato: typescript-eslint 8.74.0 supporta TypeScript <6.1, il progetto usa TypeScript 7.0.2.
- La classificazione resta nel package `imports`: separarla richiede un'interfaccia per le righe sorgenti (vedi [ARCHITECTURE](ARCHITECTURE.md)).
- IA (Qwen locale), PDF ed esportazione/backup non implementati; restano dell'incremento 6 split, rimborsi collegati e grafici per categorie nette negative.
- Click IntelliJ Run/Stop/Debug non verificati dall'agente.

## Prossimo passo

Riavviare Musina Avvio Completo (applica V12 e V13), reimportare il Conto personale, categorizzare e provare il Report. Poi decidere commit e backup.
