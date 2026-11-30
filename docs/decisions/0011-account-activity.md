# ADR 0011 — Storico nella vista conto

Data: 30 novembre 2026. **Stato: implementato e verificato su richiesta dell'utente.**

**Aggiornamento su successiva richiesta esplicita:** Dal/Al/Data di riferimento sono ora sopra entrambe le colonne e filtrano grafico e movimenti insieme; anche le frecce del mese aggiornano entrambe le viste. La lista segue la data scelta senza fallback, conserva il filtro Entrate/Uscite al cambio periodo e riparte dalla prima pagina. Il riepilogo segnala le date mancanti. Il titolo Conti e la descrizione introduttiva sono rimossi visivamente. Questo aggiornamento sostituisce l'indipendenza iniziale dello storico dal grafico descritta sotto. Verificato con compilazione frontend/Java, JAR e un test PostgreSQL/HTTP mirato su date contabile/valuta/operazione e coerenza dei conteggi; suite browser aggiornata ma non rieseguita, secondo la preferenza per test a spot.

La vista conto affianca al contenuto principale una colonna Movimenti con tutto lo storico confermato, scrollbar e filtro Tutti/Entrate/Uscite, inizialmente Tutti. La lista è indipendente dal mese/intervallo del grafico, come indicato in UI. Su schermi ridotti passa sotto il contenuto principale.

L'API read-only `/api/accounts/{id}/activity` applica il filtro per segno NUMERIC prima di paginare. Tutti include lo zero; Entrate e Uscite richiedono importi strettamente positivi/negativi. Nessuna attribuzione economica dal segno. Importi esposti come stringhe decimali esatte; frontend aggiunge segno esplicito e valuta con sola formattazione testuale. Sessione, isolamento famiglia e limiti di pagina conservati.

Per mostrare tutto lo storico senza escludere conti con date diverse, ogni riga espone data e tipo effettivo: contabile dove disponibile, altrimenti operazione, infine valuta. Ordine per tale data decrescente e ID stabile. La priorità è limitata alla lista cronologica ed è visibile nelle righe; non cambia i filtri espliciti dei report o della vista Movimenti esistente, né attesta copertura o riconciliazione.

Causale distinta dalla descrizione recuperata dalla provenienza con metodo dell'interfaccia BankFileImporter: MPS conto XLSX usa la cella D della propria riga; altri adapter restituiscono assenza. Nessuna causale inventata da descrizioni, categorie merceologiche o campi QIF. Nessuna migrazione: funziona anche con payload sorgenti già salvati. Se un canonico ha più provenienze, selezionare una riga deterministica, senza duplicare il movimento. Causale e descrizione vengono rese come testo non affidabile.

Caricamento progressivo di 50 righe con IntersectionObserver nel contenitore scorrevole e pulsante accessibile per caricare altre righe. Filtri azzerano lista e scorrimento; richieste obsolete annullate/ignorate. Nessuna persistenza browser dei movimenti.

**Verifiche eseguite:** build Gradle e JAR, 47 test backend, 26 frontend, 8 browser su PostgreSQL effimero. Nuovi test su filtro/pagine, 52 righe e importo grande esatto, causale XLSX, causale assente QIF/Quickard, date operazione/valuta e autorizzazioni. Browser con 60 movimenti, caricamento automatico oltre 50, segni, zero, tutto lo storico anche fuori dal mese del grafico, colonna a destra e adattamento mobile 390/320 px, nessuna violazione CSP. Screenshot sintetici esaminati. Processo Java e container temporaneo arrestati; DB locale non utilizzato. Nessuna modifica alle migrazioni, nessun commit/push/merge.

**Limiti:** non è una vista aggregata dei gruppi o un drill-down del solo grafico; nessuna nuova verifica CI remota o audit completo di accessibilità. Le pagine successive sono letture distinte: non costituiscono un'esportazione atomica dello storico durante modifiche concorrenti.
