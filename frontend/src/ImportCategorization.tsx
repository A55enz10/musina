import { useEffect, useRef, useState } from 'react';
import Alert from '@mui/material/Alert';
import { UiButton } from './UiButton';
import { MerchantCategoryDialog } from './MerchantCategoryDialog';
import * as api from './api';

export function ImportCategorization({
  batch,
  onReady,
  onSessionExpired,
}: {
  batch: api.ImportBatch;
  onReady: (ready: boolean) => void;
  onSessionExpired: () => void;
}) {
  const [rows, setRows] = useState<api.RowCategory[] | null>(null);
  const [editing, setEditing] = useState<api.RowCategory | null>(null);
  const [error, setError] = useState(''),
    [revision, setRevision] = useState(0);
  const running = useRef(true);
  function fail(error: unknown) {
    if (error instanceof api.ApiError && error.status === 401) onSessionExpired();
    else setError(error instanceof api.ApiError ? error.message : 'Categorizzazione non disponibile. Riprova.');
  }
  useEffect(() => {
    let active = true;
    onReady(false);
    setError('');
    void api
      .resolveRowCategories(batch.id)
      .then((value) => {
        if (!active) return;
        setRows(value);
        const unresolved = value.filter((row) => row.refinementRequired !== false && !row.categoryId);
        onReady(unresolved.length === 0 && value.length === batch.validRows);
        setEditing(running.current ? (unresolved[0] ?? null) : null);
      })
      .catch((error) => {
        if (active) fail(error);
      });
    return () => {
      active = false;
    };
  }, [batch.id, revision, onReady]);
  const unresolved = rows?.filter((row) => row.refinementRequired !== false && !row.categoryId) ?? [];
  const item = editing?.row;
  return (
    <section className="import-categorization" aria-label="Categorie importazione">
      <h3>Categorie</h3>
      <UiButton
        className="secondary"
        onClick={() => {
          setEditing(null);
          running.current = false;
          setRevision((value) => value + 1);
        }}
      >
        Ricalcola riconoscimento
      </UiButton>
      {error && (
        <Alert severity="error">
          {error}
          <UiButton className="secondary" onClick={() => setRevision((value) => value + 1)}>
            Riprova categorie
          </UiButton>
        </Alert>
      )}
      {!rows ? (
        <p role="status">Riconoscimento esercenti e categorie…</p>
      ) : (
        <>
          <p>
            {rows.length - unresolved.length} di {rows.length} righe categorizzate · {unresolved.length} da
            categorizzare
          </p>
          {unresolved.length > 0 && (
            <UiButton
              className="secondary"
              onClick={() => {
                running.current = true;
                setEditing(null);
                setRevision((value) => value + 1);
              }}
            >
              Completa categorizzazione
            </UiButton>
          )}
          <ul className="import-category-results">
            {rows.map((row) => (
              <li key={row.position}>
                <span>
                  Riga {row.position}: {row.categoryName ?? 'Da categorizzare'}
                  {row.categoryName ? (row.automatic ? ' · Automatico' : ' · Manuale') : ''}
                </span>
                <UiButton
                  className="secondary"
                  onClick={() => {
                    running.current = false;
                    setEditing(row);
                  }}
                >
                  Modifica categoria riga {row.position}
                </UiButton>
              </li>
            ))}
          </ul>
        </>
      )}
      {editing && item && (
        <MerchantCategoryDialog
          key={`${editing.position}-${editing.version}`}
          account={batch.accountId}
          required={editing.refinementRequired !== false}
          progress={`${unresolved.length} ${unresolved.length === 1 ? 'riga ancora' : 'righe ancora'} da categorizzare`}
          movement={{
            id: String(editing.position),
            date: item.bookingDate ?? item.operationDate ?? item.valueDate ?? '',
            dateKind: 'OPERATION',
            amount: item.amount ?? '0.00',
            currency: 'EUR',
            cause: null,
            description: item.description,
            merchantCategoryId: editing.categoryId,
            merchantCategoryVersion: editing.version,
            merchant: editing.merchant,
            refinementRequired: editing.refinementRequired,
          }}
          onAssign={(version, category, remember) =>
            api.assignRowCategory(batch.id, editing.position, version, category, remember)
          }
          onLoadSimilar={(keywords) => api.similarRowOccurrences(batch.id, editing.position, keywords)}
          onAssignSimilar={(version, category, count, keywords) =>
            api.assignSimilarRowCategories(batch.id, editing.position, version, category, count, keywords)
          }
          onClose={() => {
            running.current = false;
            setEditing(null);
          }}
          onSaved={() => {
            setEditing(null);
            setRevision((value) => value + 1);
          }}
          onSessionExpired={onSessionExpired}
        />
      )}
    </section>
  );
}
