# Verifica importazioni MPS e librerie frontend — 27 novembre 2026

Implementazione locale su `dev`, senza commit/push/merge e preservando modifiche e staging preesistenti. Nessun campione reale copiato nelle fixture, importato nel DB locale o divulgato nei log.

## Verifiche eseguite

- **Build conclusiva senza rigenerare i lockfile:** `gradlew.bat --no-daemon build --console=plain`, riuscita con **33 test backend e 11 frontend**. Manifest npm con versioni esatte; lockfile npm/Gradle aggiornati. Packaging successivo del JAR riuscito.
- **Sei campioni reali XLSX/QIF in sola lettura:** `:backend:verifyImportSamples`, esito valido e riconoscimento univoco per i tracciati selezionati. Output limitato a tipo di importer, conteggi e messaggi generici; nessun nome file, data, importo, descrizione, IBAN o persona. Il PDF non è stato analizzato/importato. Cartella `docs/examples/` già ignorata, regola confermata e commentata; zero file tracciati, anche dopo gli arricchimenti dell'utente.
- **Nove test parser:** interfaccia/registro, rifiuto di layout sbagliati, date contabili/valuta separate, data operazione Quickard, numeri decimali esatti e segni, occorrenze duplicate distinte, scale illegali e esponenti enormi, QIF italiano sotto locale US, date impossibili, record incompleti, formule e ZIP oltre i limiti.
- **Sette test import su PostgreSQL 18.7 Testcontainers e HTTP reali:** preview senza movimenti; conferma e reupload idempotenti; originale identico; sessione nuova; dati errati senza import parziale; date disponibili/mancanti e filtri; sovrapposizioni e cambi tracciato bloccati; conferme concorrenti senza duplicazioni; eliminazione completa e reupload nuovo; conto archiviato; anonimi, CSRF e risorse di altra famiglia per tutti gli endpoint. Trigger sintetico nel DB di test provoca un errore sul secondo movimento: nessun movimento o collegamento residuo, anteprima preservata e retry riuscito.
- **Sicurezza HTML:** nonce stili distinto per risposta, header CSP coerente con il documento, no-store; nessun `unsafe-inline` o `unsafe-eval`. Restanti test bootstrap/autorizzazioni e test persone/conti/gruppi tutti passati.
- **Cinque test browser sul JAR con DB effimero:** anagrafiche e archiviazione dopo reload; login/logout; import QIF sintetico → anteprima → conferma → due occorrenze → eliminazione; layout desktop/mobile e focus. Grafico ECharts SVG visibile, conteggi effettivi, nessuna violazione CSP nel flusso d'import. Viewport mobile dell'anteprima senza overflow orizzontale. `node scripts/smoke-accounts.mjs` riuscito; container temporaneo e database rimossi.

I test frontend delle form usano eventi di submit nel DOM simulato; la validazione nativa del caricamento e il percorso con click sono stati verificati nel browser reale. Un test browser preesistente ricaricava la pagina senza attendere il salvataggio: aggiunta attesa della chiusura dell'editor dopo risposta, senza alterare la persistenza per farlo passare.

## Limiti dichiarati

V3 verificata su database effimeri; il prossimo avvio normale la applicherà al database locale Musina. Non è stato azzerato o ripristinato alcun database. I campioni reali sono stati letti soltanto dal task diagnostico protetto; tutte le scritture di prova sono sintetiche. La verifica di parsing non certifica completezza, riconciliazione o identità fra export diversi.

Sovrapposizioni e uso di tracciati diversi sul medesimo conto confermato richiedono confronto futuro e sono bloccati; nessun riconoscimento bancario automatico del conto dal nome del file. QIF supportato solo nel dialetto osservato (UTF-8, date gg/MM/aaaa, importi italiani). PDF non supportato. Classificazione manuale, mese di monitoraggio, report, riconciliazioni e IA non implementati.

Material UI/ECharts verificati; Zustand 5.1.0 successivamente confermato e integrato per preferenze isolate per utente/famiglia. Revisione UI: 15 test frontend e 6 browser, inclusi filtri persistenti e CSP; nessun dato contabile in localStorage. CI remota non eseguita, nessuna pubblicazione autorizzata. Nessun server temporaneo delle prove rimasto avviato; eventuale Musina già avviato dall'utente non arrestato.

## Backup manuale essenziale

Originali, anteprime, righe sorgenti e movimenti sono nello stesso PostgreSQL: `pg_dump` comprende anche gli originali. Dalla radice, con il solo DB Musina disponibile:

```powershell
docker compose exec -T postgres pg_dump --username musina_dev --dbname musina_dev --format custom --file /tmp/musina-manuale.dump
docker cp musina-postgres-1:/tmp/musina-manuale.dump 'C:\PercorsoPrivatoFuoriDalRepo\musina-manuale.dump'
```

Sostituire il percorso con una destinazione privata scelta dall'utente, mai nel repository. Questi comandi sono documentati, non eseguiti in questa attività. Nessun backup automatico o ripristino sul DB corrente. Un ripristino andrà verificato su un DB vuoto separato con incarico esplicito; preservare privatamente anche la configurazione necessaria all'accesso.
