# Decisioni

Indice delle ADR. Le ADR restano invariate come registro storico; questa pagina indica quali valgono ancora e dove sono state superate. Nuove ADR solo per scelte strutturali o di dominio (vedi AGENTS.md).

## Architettura, dominio e sicurezza

| ADR | Tema | Valida |
| --- | --- | --- |
| [0001](0001-architecture.md) | Monolite modulare, distribuzione unica | Sì |
| [0002](0002-import-provenance.md) | Righe sorgenti distinte dai movimenti | Sì |
| [0003](0003-report-conventions.md) | Convenzioni di cassa e report | Sì (report non ancora implementati) |
| [0004](0004-local-qwen.md) | Qwen locale come prima IA | Sì (non implementata) |
| [0005](0005-persons-account-groups.md) | Persone, titolarità e gruppi | Sì |
| [0006](0006-importers-originals.md) | Importer per tracciato, originali a DB | Sì |
| [0007](0007-frontend-libraries.md) | Material UI, ECharts, stato frontend | Sì |
| [0008](0008-monthly-cash-summary.md) | Riepilogo mensile di cassa | Sì |
| [0009](0009-intellij-direct-java.md) | Avvio diretto Java da IntelliJ | Sì |
| [0010](0010-directory-deletion.md) | Cancellazione definitiva delle anagrafiche | Sì |

## Classificazione dei movimenti

Lo stato corrente è [0022](0022-system-categories-keyword-rules.md); le precedenti ne spiegano l'evoluzione.

| ADR | Tema | Valida |
| --- | --- | --- |
| [0012](0012-bank-operation-summary.md) | Tipi bancari riconosciuti dalle causali | Sì per il riconoscimento; torta per tipo superata da 0017 |
| [0014](0014-manual-bank-operation-type.md) | Tipo bancario manuale | Sì |
| [0015](0015-pos-merchant-categories.md) | Categorie merceologiche dei POS | Superata da 0017 |
| [0016](0016-merchant-category-dictionary.md) | Dizionario a DB | Sì, gerarchia superata da 0018 |
| [0017](0017-unified-category-merchant-resolution.md) | Categoria unica, riconoscimento esercente, `categoriesRequired` facoltativo | Sì |
| [0018](0018-similarity-flat-categories.md) | Similitudine esercenti, categorie piatte | Sì |
| [0019](0019-bank-cause-and-refinement.md) | Causale di base, scelta per POS e bonifici | Sì, etichetta calcolata in lettura superata da 0022 |
| [0020](0020-explicit-similar-occurrences.md) | Salva singolo e occorrenze simili | Sì senza parole chiave |
| [0021](0021-manual-keywords.md) | Parole chiave | Criterio sì; ambito e salvataggio superati da 0022 |
| [0022](0022-system-categories-keyword-rules.md) | Categorie di sistema, classificazione salvata, regole di famiglia | Sì |
| [0023](0023-category-nature-reports.md) | Natura economica sulla categoria, primo report | Sì |

## Interfaccia

Rifiniture di layout e navigazione; da qui in avanti registrate in [HISTORY](../HISTORY.md) invece che come ADR.

| ADR | Tema |
| --- | --- |
| [0011](0011-account-activity.md) | Storico nella vista conto |
| [0013](0013-pie-drilldown.md) | Torta grande e selezione dei movimenti |
