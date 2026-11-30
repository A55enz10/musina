# ADR 0006 — Importer per tracciato e originali nel database

Data: 27 novembre 2026. **Stato: interfaccia condivisa e una classe per tracciato richieste dall'utente; primo flusso implementato e verificato localmente.** L'utente conferma che tutti i campioni attuali sono MPS.

`BankFileImporter` separa descrittore e analisi dalla persistenza. `MpsAccountXlsxImporter`, `MpsQuickardXlsxImporter` e `MpsQifImporter` possiedono regole, colonne e conversioni specifiche. I file dello stesso tracciato/versione usano la stessa classe; il registro Spring consente aggiunte senza modificare il servizio di conferma. Condivisi soltanto controlli e lettura XLSX. Parser deterministici, nessuna IA, classificazione o scrittura contabile dentro gli importer.

Originali limitati a 5 MiB conservati in `BYTEA` PostgreSQL: salvataggio, cancellazione e backup sono coerenti nella stessa transazione/database, senza coordinamento fra filesystem e DB. Non si memorizza il nome reale del file; download con nome generato e verifica della famiglia. Righe osservate in JSONB distinte dai canonici e collegate tramite `movement_sources`. Le FK includono famiglia e conto; la famiglia dell'autore è vincolata anche nel DB.

Digest per riconoscere solo il file esatto sul conto, mai per fondere movimenti. Conteggi distinti delle occorrenze: due righe uguali producono due movimenti. Lock del conto serializza upload, conferma ed eliminazione. Versione anteprima controllata; conferme ripetute convergono senza ricreare righe. Errori anche su una riga impediscono tutta la conferma; errori tecnici a metà fanno rollback. Nessuna categoria/natura inventata.

Primo supporto conservativo delle sovrapposizioni: intervalli osservati inclusivi che si intersecano e tracciati differenti sullo stesso conto già importato bloccano la conferma. Nessuna deduplicazione per data/descrizione/importo e nessuna evidenza di copertura derivata da min/max. Il confronto fra osservazioni e la risoluzione manuale rimangono incrementi successivi.

Upload e decompressione limitati prima di Apache POI, con contenitore in memoria senza compressione per componenti di export leciti che superano soglie di rapporto della libreria. Nessun limite globale POI disabilitato; originale invariato. Formule e link non eseguiti, strutture non supportate rifiutate. `BigDecimal` dal valore numerico OOXML testuale, mai da `double`; date specifiche per adapter, nessun fallback.

PDF presente fra i campioni non importabile in questa tranche; uso come riferimento o formato da decidere. QIF limitato al dialetto osservato, senza promessa di supporto universale.

Dipendenza fissata: Apache POI 6.0.0, verificata sul [registro ufficiale Maven](https://repo.maven.apache.org/maven2/org/apache/poi/poi-ooxml/maven-metadata.xml) il 27 novembre 2026 e provata con Java 25. [API XSSFCell, incluso getRawValue](https://poi.apache.org/apidocs/dev/org/apache/poi/xssf/usermodel/XSSFCell.html). Lockfile Gradle aggiornato e build successiva senza rigenerazione passata.
