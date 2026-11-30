# Interfaccia Musina

**Parole chiave manuali, 30 novembre 2026:** nella modale l'utente può inserire fino a 12 parole (160 caratteri) che devono comparire tutte nella descrizione, in qualunque ordine. Il conteggio del comando multiplo si aggiorna dopo la digitazione; cambiando il testo si invalida subito il conteggio precedente. Zero corrispondenze disabilita il comando; vuoto usa la similitudine automatica. Salva resta limitato alla voce corrente. Salva tutte le occorrenze simili applica e ricorda la regola di parole chiave. [Decisione](decisions/0021-manual-keywords.md).

**Salvataggi espliciti e menu, 30 novembre 2026:** rimossa la spunta Ricorda. Salva riguarda solo la voce corrente; Salva tutte le occorrenze simili (N) applica alle voci conteggiate della stessa anteprima o dello storico del conto e ricorda l'associazione per i file successivi. N include la voce corrente ed esclude le altre scelte manuali. Ambito spiegato nella modale; comandi a capo su mobile. Le sottovoci Conti/Persone/Gruppi e Aggiungi nuovo sono allineate a sinistra. Corretto lo scorrimento orizzontale causato dall'input file nascosto. [Decisione](decisions/0020-explicit-similar-occurrences.md).

**Causale di base, 30 novembre 2026:** una sola categoria in lista/torta, con causali come Giroconti e Stipendi automatiche. Le domande obbligatorie riguardano soltanto POS/carte e bonifici ordinari irrisolti; i bonifici di stipendio/giroconto restano automatici. Le altre operazioni usano la causale disponibile o Altre operazioni e rimangono modificabili facoltativamente. La procedura ignora questi casi nel conteggio delle righe da scegliere. Ricalcola riconoscimento aggiorna l'anteprima già aperta. Legenda e spicchi filtrano separatamente categorie del dizionario, causali e Da categorizzare. [Decisione](decisions/0019-bank-cause-and-refinement.md).

**Dizionario piatto e similitudine, 30 novembre 2026:** soltanto le categorie principali, senza optgroup o selezione di sottolivelli. Gestisci categorie offre Nome categoria, Aggiungi categoria e Rimuovi. Le assegnazioni precedenti alle sottocategorie passano al genitore con V10. In anteprima, Ricalcola riconoscimento riprova le corrispondenze esatte e simili con le associazioni correnti; le scelte manuali restano protette e i casi ambigui sono chiesti all'utente. [Decisione](decisions/0018-similarity-flat-categories.md).

**Categoria unica, 30 novembre 2026:** Classifica/Modifica categoria sostituiscono la coppia tipo bancario + categoria. La torta mostra tutte le uscite per categoria ed è collegata al filtro della lista. All'upload l'anteprima mostra i riconoscimenti e chiede una categoria per ogni riga irrisolta, con avanzamento, Sospendi e Completa categorizzazione. Conferma importazione richiede tutte le categorie e conferma del conto. Ricorda per questo esercente salva l'associazione per i file successivi; nessuna riclassificazione automatica dello storico. [Decisione](decisions/0017-unified-category-merchant-resolution.md).

**Preferenza permanente del marchio, 30 novembre 2026:** usare sempre il wordmark GOLD fornito in `resources/musina-wordmark-gold.svg`. Il componente Brand condiviso serve la copia identica in `frontend/public/assets/brand/musina-wordmark-gold.svg`; logo e originali conservati.

**Dizionario merceologico:** Gestisci categorie dalla colonna Movimenti o dalla modale Categoria POS apre il dizionario di famiglia a DB. Aggiungi a permette di creare una macrocategoria o una sottocategoria. Rimuovi chiede conferma e cancella le voci senza assegnazioni; rende non selezionabili quelle assegnate, preservando lo storico. Rimozione di una macro estesa ai figli. Le voci conservate appaiono sui movimenti come rimosse, senza essere disponibili per nuove scelte. Catalogo e verifiche in [ADR 0016](decisions/0016-merchant-category-dictionary.md).

## Categorie merceologiche POS/carte

Nella colonna movimenti, Categoria POS apre una modale per scegliere una categoria della famiglia o crearne una nuova; Salva categoria conferma sul singolo pagamento, Da categorizzare rimuove la scelta. L'eventuale campo Quickard è un riferimento della banca, senza interpretazione automatica. Categorie POS/carte passa alla ripartizione merceologica del tipo selezionato (POS o carta): click su spicchio/legenda filtra la lista, Tutte le categorie rimuove solo quel filtro, Tipi di operazione ripristina la vista per tipi. Nessuna modifica di importi/date. Verificato nel browser con dati sintetici il 30 novembre 2026; [decisione](decisions/0015-pos-merchant-categories.md).

Struttura richiesta dall'utente e implementata localmente su `dev` il 27 novembre 2026.

## Palette colori

**Marchio integrato il 30 novembre 2026:** logo e wordmark SVG forniti in `resources/`, utilizzati senza modificarli. Copie per la distribuzione in `frontend/public/assets/brand/`: logo e wordmark standard nell'header e nel login, logo nel menu laterale e come favicon. Immagini servite dalla stessa origine, senza data URI o modifiche alla CSP; wordmark con nome accessibile Musina e logo decorativo quando affiancato. Variante gold e PNG originali conservati. Verificati TypeScript, 18 test frontend, build Vite, uguaglianza binaria delle copie pubbliche/compilate rispetto agli originali e 2 test browser desktop/mobile con API simulate; screenshot sintetici esaminati. Pacchetto JAR e backend non ritestati.

Palette richiesta il 30 novembre 2026 e implementata in CSS, Material UI e grafici:

| Ruolo | Colore |
| --- | --- |
| Primario | `#1A5352` |
| Secondario | `#8EAE85` |
| Accento | `#EFB04F` |
| Testo | `#0F4041` |
| Sfondo | `#FDF9F4` |

Le variabili `--musina-*` sono definite in `frontend/src/style.css`; tema e grafici condividono `frontend/src/palette.ts`. Superfici leggere e selezione usano miscele del secondario e dello sfondo; i pannelli mantengono il bianco. Accento nella navigazione, focus primario e rosso semantico per errori. Testo scuro sui fondi secondario/accento: contrasti calcolati rispettivamente 4,67:1 e 6,01:1; testo su sfondo 10,95:1, sfondo su primario 8,34:1, testo secondario su sfondo 5,47:1. Questi controlli non costituiscono un audit completo di accessibilità.

**Verificato:** TypeScript, 18 test frontend, build Vite e 2 test Playwright layout con API simulate; screenshot sintetici desktop/mobile esaminati. Nessuna nuova verifica del backend, del pacchetto JAR o della CSP servita dal backend. Anteprima temporanea arrestata al termine; DB non utilizzato.

## Struttura autenticata

- **Header superiore:** marchio Musina, famiglia corrente, stato del collegamento, nome utente, ruolo in italiano e comando Esci. I dati provengono dalla sessione backend; l'utente di accesso rimane distinto dalle persone dell'anagrafica.
- **Menu a sinistra:** Conti, Persone e Gruppi espandono/chiudono i rispettivi elenchi, inclusi gli archiviati, con voce **Aggiungi nuovo...** e cestino separato per ogni elemento. Selezionare un conto o gruppo apre il riepilogo, una persona apre l'editor; aggiungere apre la creazione. Importazioni e Movimenti restano voci dirette; sezione ed elemento correnti evidenziati.
- **Area di lavoro centrale:** titolo e descrizione della sezione, azioni, elenco e relativo editor. Gli stati vuoti indicano come iniziare senza mostrare dati o totali inventati. L'editor dei gruppi conserva la distinzione fra persone incluse, conti espliciti e anteprima backend.

Il login conserva una pagina dedicata senza dati utente o anagrafiche; il layout completo appare solo dopo la verifica della sessione. Logout e sessione scaduta rimuovono l'area autenticata.

## Adattamento e accessibilità

Desktop: header in alto e menu verticale a sinistra, entrambi stabili durante lo scorrimento; workarea a tutta larghezza disponibile, senza limite centrale a 1160 px, con margine interno di 32 px. Nella vista conto riepilogo e movimenti crescono proporzionalmente (1,6:1), senza limite fisso a 340 px per la colonna dei movimenti. Menu e contenuti mantengono lo stesso ordine semantico. Rifinitura del 30 novembre 2026 controllata sul diff; suite automatiche e build non ripetute per questa modifica CSS, secondo la richiesta dell'utente.

Fino a 760 px il menu diventa un cassetto aperto dal pulsante nell'header. Espandere Conti/Persone/Gruppi mantiene il cassetto aperto; scegliere una voce o Aggiungi nuovo... lo richiude e porta il focus al titolo o al campo Nome dell'editor. Sono disponibili chiusura esplicita, click sullo sfondo ed Escape. Quando aperto, il focus resta nel menu e l'area di lavoro è inerte. Tornando alla larghezza desktop, il menu viene ripristinato e l'area di lavoro riattivata. Animazioni ridotte secondo le preferenze del sistema.

## Cancellazione delle anagrafiche

Il cestino apre una modale con nome ed effetti della cancellazione, senza selezionare la voce sottostante. Annulla è il comando inizialmente a fuoco; Escape o click sullo sfondo annullano, salvo richiesta in corso. Le azioni sono disabilitate durante la richiesta; in caso di errore la modale resta aperta e il focus torna ad Annulla. Dopo il successo si ricaricano le anagrafiche e si chiudono i riepiloghi precedenti; le preferenze del conto eliminato vengono rimosse.

- Conto: cancellazione definitiva di conto, importazioni, originali e movimenti; rimozione dai gruppi, conservando persone, gruppi e altri conti.
- Persona: cancellazione bloccata se titolare di qualsiasi conto, anche archiviato o cointestato. Prima vanno eliminati i suoi conti. Una persona senza conti viene eliminata con i suoi collegamenti ai gruppi.
- Gruppo: si eliminano solo gruppo e associazioni; persone, conti e storico rimangono.

Autorizzazione esplicita dell'utente del 30 novembre 2026. Implementato e verificato con 44 test backend, 22 frontend e 7 browser su JAR con PostgreSQL effimero; annullamento, vincoli, aggiornamento degli elenchi, focus desktop/mobile e CSP. [Decisione](decisions/0010-directory-deletion.md), [evidenze e limiti](verification/directory-deletion.md).

Nome utente e famiglia rimangono nell'header anche su smartphone; il ruolo non è tradotto in permessi nuovi. I nomi utente lunghi sono abbreviati visivamente con valore completo nel testo accessibile e nel titolo. Icone decorative non annunciate; navigazione con nome, sezione corrente via `aria-current`, collegamento per saltare all'area centrale e focus visibile sui controlli.

## Verifiche

- TypeScript, build Vite e 8 test frontend esistenti passati dopo la riorganizzazione.
- Due test Playwright `layout.spec.ts` con sole API simulate e fixture sintetiche: disposizione relativa di header/menu/area centrale, informazioni utente, cambio sezione, menu mobile, focus, Escape, ciclo Tab, ritorno al desktop e logout.
- Viewport 1440×1000, 390×844 e 320×740; nessun overflow orizzontale sui viewport mobile verificati. Anteprime locali con dati sintetici in `.tools/`, escluse da Git e ispezionate visivamente.
- Pacchetto aggiornato con `gradlew.bat :backend:bootJar --console=plain`, riuscito. Nessuna modifica a API, schema, migrazioni o dati per questo incarico; backend non ritestato. Test browser sul layout eseguiti con API simulate, non presentati come nuove prove di integrazione PostgreSQL.

Per vedere la nuova interfaccia nel flusso con JAR, riavviare **Musina Avvio Completo**. Il server preview usato per le verifiche è temporaneo e viene arrestato; nessun nuovo server Musina lasciato sulla 8080. Nessun commit, push o merge.

## Material UI e Apache ECharts

Su richiesta successiva dell'utente, pulsanti, pannelli, avvisi di errore e campo nome adottano Material UI con tema coerente con il layout. Il riepilogo delle righe dell'importazione usa ECharts in SVG, caricato su richiesta e ridimensionabile. Conta righe valide/informative/errate, senza elaborare importi o creare un report monetario. La tabella mantiene descrizioni come testo e importi decimali come stringhe.

Le form chiedono il conto, il tracciato e il file; nessuna attribuzione automatica del file a persona o gruppo. Anteprima con paginazione delle righe, conferma esplicita del conto e conferma del batch; errori bloccano l'intero batch. File originale scaricabile e rimozione completa con controllo esplicito distinto dall'archiviazione. Nella consultazione, data e periodo sono selezionabili; le date mancanti vengono segnalate.

Gli stili Material UI usano nonce CSP per pagina; il grafico SVG non richiede stili inline. Verificati insieme al backend e a PostgreSQL effimero: 33 test backend, 11 frontend e 5 browser, incluse visibilità del grafico, layout mobile, persistenza delle associazioni e nessuna violazione CSP. Fonti e versioni in [ADR 0007](decisions/0007-frontend-libraries.md). Zustand 5.1.0 confermato; nessun dato contabile persistito nel browser.

## Revisione import e componenti

Login, anagrafiche e importazioni usano campi Material UI, selezioni con label accessibili e checkbox condivise. Le tabelle di anteprima e movimenti usano Material UI con scorrimento orizzontale; il selettore file ha il pulsante italiano Scegli file e nome selezionato come testo. Lo stepper distingue caricamento, controllo anteprima e conferma; gli errori bloccanti impediscono la conferma. Sono conservati header, navigazione laterale e gestione focus del menu mobile.

Zustand con persist conserva nel browser sezione, conto selezionato e filtri data per conto, separati per famiglia e utente autenticato. Logout o sessione scaduta smontano lo store; al nuovo accesso si caricano solo le preferenze di quel soggetto. Nessun movimento, importo, file, bozza, flag di conferma o credenziale viene salvato. Identificativi ripristinati controllati contro i conti restituiti dal backend; JSON non valido, versioni sconosciute e storage indisponibile non bloccano la UI.

**Verificato nella revisione:** 15 test frontend e 6 browser sul JAR aggiornato, DB effimero e dati sintetici; reload e cambio utente/famiglia, conto rimosso, flusso import completo, viewport mobile e assenza di violazioni CSP. Screenshot sintetici desktop/mobile esaminati. Nessuna nuova verifica CI remota.


## Riepilogo mensile per conto o gruppo

### Classificazione del tipo bancario

Ogni movimento della colonna destra mostra il tipo e la provenienza Automatico/Manuale. Classifica (per gli irrisolti) o Modifica tipo aprono una modale con contesto, scelta del tipo e Conferma tipo. Il salvataggio persiste la scelta sul singolo movimento, con precedenza sull'automatico, e aggiorna lista/torta; non crea regole. Per le scelte manuali è disponibile Ripristina automatico. Annullare non salva; in caso di conflitto il messaggio invita ad aggiornare i movimenti e riaprire la modale. Il comando Aggiorna nella colonna rilegge i dati.

Tra i tipi disponibili anche carte, giroconti, ricariche, imposte/tributi e rate/finanziamenti, ora riconosciuti da causali esplicite. La scelta riguarda il tipo bancario della torta. Verificati a spot salvataggio, aggiornamento, persistenza al reload e ripristino nel browser con dati sintetici. [Decisione e limiti](decisions/0014-manual-bank-operation-type.md).

### Colonna movimenti nella vista conto

Dal 30 novembre 2026, selezionare un conto mostra una colonna Movimenti a destra del grafico. La barra sopra entrambe le colonne contiene nome del conto, navigazione mensile predefinita con frecce, mese e Data di riferimento. Il pulsante Intervallo personalizzato apre Dal/Al e Applica periodo; Navigazione mensile richiude i campi e torna al mese di calendario della data iniziale. Le scelte filtrano grafico e lista insieme. La card del grafico parte direttamente dalle tre sottocard Entrate di cassa, Uscite di cassa e Variazione di cassa, senza titolo o navigazione al suo interno. Il filtro Tipo di movimento offre Tutti (default, zero incluso), Entrate (importo positivo) e Uscite (importo negativo), senza attribuire natura economica al segno; viene conservato al cambio periodo. Il titolo Conti e la descrizione introduttiva sono rimossi visivamente.

Ogni movimento riporta la data scelta e il tipo (Contabile/Operazione/Valuta), importo con segno esplicito e valuta, causale e descrizione. La causale è recuperata dalla riga originale tramite l'adapter MPS conto XLSX; Quickard e QIF non hanno una causale distinta e mostrano Non disponibile. Nessun testo viene ricostruito. Con data selezionata nessun fallback: le righe prive di quella data sono escluse da grafico e lista e segnalate dal riepilogo.

Scrollbar verticale indipendente quando necessaria. La lista carica 50 righe per volta e continua durante lo scorrimento, con pulsante Carica altri movimenti anche per tastiera. Cambiare filtro azzera pagina e scorrimento; le risposte obsolete vengono ignorate. Su viewport fino a 1200 px il pannello passa sotto il contenuto principale, mantenendo lo scorrimento interno. Errori con retry e sessione scaduta gestiti separatamente dal riepilogo. Nessun movimento viene salvato nelle preferenze browser.

**Verifica iniziale prima dei filtri condivisi:** 47 test backend, 26 frontend e 8 browser su JAR/DB effimero; 60 movimenti oltre la prima pagina, filtri per segno, zero, storico precedente al mese del grafico, causale distinta e assente, importi grandi esatti, dati di altra famiglia negati, layout mobile/desktop e CSP. Screenshot sintetici esaminati. **Aggiornamento con periodo condiviso:** compilazione/JAR, un test frontend mirato sulla barra sopra entrambe le colonne e filtro per segno conservato, un test PostgreSQL/HTTP su date e conteggi comuni; browser aggiornati ma non rieseguiti. [Decisione e limiti](decisions/0011-account-activity.md).

Il nome di ogni conto/gruppo e un pulsante accessibile che apre il riepilogo sopra l'elenco; il focus passa al titolo. Modifica e creazione chiudono il riepilogo per evitare di mantenere un grafico basato sulle associazioni precedenti. Rimangono disponibili gestione anagrafica e chiusura del riepilogo.

**Rifinitura successiva della vista conto:** selezionare il conto apre una visualizzazione dedicata a riepilogo e movimenti, con pannello anagrafico e Nuovo conto nascosti. Chiudi riepilogo è rimosso; per tornare alle anagrafiche si usa la navigazione. Nome del conto e comandi sono compattati su una riga nei viewport ampi, con adattamento su schermi ridotti. Le tre sottocard mostrano entrate positive, uscite negative e variazione col proprio segno; verde/rosso per positivi/negativi e zero neutro, senza calcoli monetari Number.

La torta misura 460 px in altezza su desktop e 340 px su mobile, con legenda sotto. Nella vista conto ogni spicchio e voce di legenda è cliccabile e attivabile da tastiera. Selezionare un tipo evidenzia spicchio/legenda e filtra la colonna destra sul medesimo tipo, periodo, data e direzione Uscite. Il filtro tecnico resta visibile nella colonna; Mostra tutti i tipi o un secondo click sul tipo selezionato lo rimuove, conservando il filtro per segno. Il totale e la paginazione della lista considerano tutte le corrispondenze. Il grafico resta quello dell'intero periodo per consentire il cambio di spicchio. Verifiche mirate e limiti in [ADR 0013](decisions/0013-pie-drilldown.md).

Periodo iniziale: mese di calendario piu recente nei movimenti confermati per il tipo di data selezionato; in assenza di dati, mese corrente Europe/Rome. Frecce Mese precedente / Mese successivo per mesi completi; dal periodo personalizzato si usa il mese della data iniziale come riferimento. Dal/Al inclusivi e tipo di data si applicano esplicitamente. Nessun salto automatico dei mesi vuoti, niente finestre mobili di trenta giorni.

La torta ECharts rappresenta le uscite in valore assoluto per tipo bancario riconosciuto: Pagamenti POS, Addebiti SEPA, Prelievi, Bonifici, Commissioni e Da classificare per i casi non riconosciuti o ambigui. Riconoscimento deterministico da causali e diciture bancarie esplicite, calcolato anche per import esistenti; nessuna classificazione economica persistita. Colori distinti e coerenti fra torta e legenda. Entrate, uscite e variazione di cassa rimangono separati; nessun saldo o consumo inferito. Periodi senza uscite non disegnano una torta artificiale. Pesi interi grafici forniti dal backend, importi esatti come testo e legenda accessibile. SVG statico adattato alle dimensioni, nessun testo bancario nel markup e CSP invariata. [Decisione e verifiche mirate](decisions/0012-bank-operation-summary.md).

Il gruppo mostra i conti effettivi correnti, archiviati inclusi e senza doppio conteggio. Tipo iniziale contabile se presente nel perimetro, altrimenti operazione, infine valuta. Nel gruppo misto non si sostituiscono le date dei singoli conti: numero di righe escluse e dettagli per conto sono espliciti. Date mancanti conteggiate nell'intero perimetro, poiche il loro periodo non e determinabile. Copertura e saldi rimangono non verificati.

**Verificato:** 36 test backend, 18 frontend e 6 browser su DB effimero. Periodo piu recente, cambio anno e bisestili, mesi senza uscite, intervallo personalizzato, grafico SVG visibile, gruppo senza duplicati, layout mobile e nessuna violazione CSP. Screenshot sintetici esaminati. Nessuna nuova migrazione, scrittura su dati reali o CI remota. [ADR 0008](decisions/0008-monthly-cash-summary.md).
