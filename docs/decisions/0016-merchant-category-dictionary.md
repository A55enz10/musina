# ADR 0016 — Dizionario merceologico a database

Data: 30 novembre 2026. **Stato: richiesto dall'utente, implementato e verificato a spot.** Integra e supera la precedente scelta di non fornire una tassonomia predefinita in [ADR 0015](0015-pos-merchant-categories.md).

**Superata per la gerarchia:** l'utente ha poi richiesto le sole categorie principali, senza sottocategorie; conversione conservativa con V10 e [ADR 0018](0018-similarity-flat-categories.md). Il catalogo a due livelli sotto descrive lo stato precedente.

Il dizionario risiede in `merchant_categories`, separato per famiglia. V6 inserisce il catalogo iniziale; V7 aggiunge gerarchia a due livelli (`parent_id`), stato non selezionabile e aggiornamento delle funzioni. Il catalogo è preparato nelle famiglie esistenti e un trigger lo prepara nelle nuove famiglie. Nomi già presenti sono riusati senza cambiare ID o assegnazioni; le altre categorie personalizzate sono conservate. Nessun catalogo duplicato nel frontend e nessun reinserimento automatico delle categorie rimosse a ogni avvio.

**Correzione dopo il primo avvio utente:** V6 era già applicata con checksum `977580091` mentre veniva ancora estesa localmente. Recuperata la versione originale e mantenuta immutata; evoluzioni spostate in V7. Nessun repair/reset né modifica della cronologia sul DB utente. Verificato l'upgrade da quella precisa V6 con assegnazione sintetica preesistente, importo e ID conservati e validazione Flyway riuscita; verificato anche l'upgrade da V1. Il prossimo avvio deve applicare V7.

| Macrocategoria | Sottocategorie richieste |
| --- | --- |
| Alimentari | Supermercati, alimentari specializzati |
| Ristorazione | Ristoranti e pizzerie, bar e caffetterie, fast food, asporto e delivery |
| Casa | Arredamento, elettrodomestici, casalinghi, ferramenta e manutenzione, giardinaggio |
| Trasporti | Carburante, parcheggi, pedaggi, trasporto pubblico, manutenzione veicoli |
| Salute | Farmacia, visite mediche, esami diagnostici, dentista, ottica |
| Cura personale | Parrucchiere e barbiere, estetica, cosmetici e igiene personale |
| Abbigliamento | Vestiti, calzature, accessori |
| Sport | Palestra, attrezzatura sportiva, integratori, attività sportive |
| Tempo libero | Cinema e teatro, concerti, videogiochi, hobby, libri, eventi |
| Tecnologia | Informatica, telefonia, elettronica, accessori tecnologici |
| Animali domestici | Alimentazione, veterinario, accessori |
| Viaggi e vacanze | Alloggi, voli e trasporti, escursioni e attività turistiche |
| Regali e ricorrenze | Regali, cerimonie, festeggiamenti |
| Servizi | Servizi professionali, postali, amministrativi e altri servizi |
| Altro | Spese non riconducibili alle precedenti |

Sono 15 macrocategorie e 54 sottocategorie. È possibile assegnare la voce generale o una sottocategoria; la torta e la lista mostrano il nome completo `Macrocategoria · Sottocategoria`. Non si aggregano implicitamente le assegnazioni generali e quelle specifiche in un unico spicchio.

Gestisci categorie apre il dizionario dalla colonna Movimenti o dalla modale Categoria POS. Si aggiungono macrocategorie e sottocategorie, con conferma esplicita prima di rimuovere. **Rimuovi cancella fisicamente una voce senza assegnazioni; se usata, la rende non selezionabile e conserva lo storico.** Per una macrocategoria si applica la regola alle sue sottocategorie: quelle inutilizzate vengono cancellate, quelle usate conservate e disabilitate; la macrocategoria rimane disabilitata se necessaria allo storico dei figli. Nessuna riassegnazione o cancellazione dei movimenti. Una voce rimossa resta visibile sul movimento già classificato, con opzione disabilitata; può essere sostituita o svuotata. La creazione esplicita di un nome disabilitato può riattivare quella singola voce, senza riattivare implicitamente i figli.

Creazione, rimozione e assegnazione serializzano sul nucleo familiare per evitare che un'assegnazione contemporanea venga persa durante la rimozione. Famiglia dalla sessione, CSRF e controlli sulle risorse per ogni mutazione. Le categorie disabilitate restano disponibili per riepiloghi e filtri dello storico, non per nuove assegnazioni.

**Verificato:** tre test PostgreSQL/HTTP del catalogo/assegnazioni/rimozione e un test di migrazione da V1 con identità esistente, più un solo percorso browser su gerarchia, aggiunta/rimozione, storico conservato e filtri della torta; controllati responsive e CSP. Build TypeScript/Java e JAR riusciti. Solo dati sintetici e database temporanei; DB locale non modificato. Suite complete non eseguite. Prossimo passo: riavviare Musina Avvio Completo per applicare V6 e provare Gestisci categorie.
