import { useCallback, useState } from 'react';
import { MonthlySummary } from './MonthlySummary';
import { AccountActivity } from './AccountActivity';
import type { ActivityPeriod, MovementDirection, MerchantFilter } from './api';

export function AccountOverview({ id, name, onClose, onSessionExpired }: {
  id: string; name: string; onClose: () => void; onSessionExpired: () => void;
}) {
  const [controls, setControls] = useState<HTMLDivElement | null>(null);
  const [period, setPeriod] = useState<ActivityPeriod | null>(null);
  const [direction, setDirection] = useState<MovementDirection>('ALL');
  const [revision, setRevision] = useState(0);
  const [merchantFilter, setMerchantFilter] = useState<MerchantFilter>();
  function chooseCategory(category: MerchantFilter) {
    setMerchantFilter(previous => previous?.id === category.id && (previous?.baseCategory ?? null) === (category.baseCategory ?? null) ? undefined : category); setDirection('OUTGOING');
  }
  const refresh = useCallback(() => setRevision(value => value + 1), []);
  return <div className="account-overview">
    <div className="account-period-controls" ref={setControls} />
    <div className="account-workspace">
      <MonthlySummary type="accounts" id={id} name={name} onClose={onClose} onSessionExpired={onSessionExpired}
        controlsContainer={controls} onPeriodChange={setPeriod} refreshToken={revision}
        merchantFilter={merchantFilter} onMerchantSelect={chooseCategory} />
      {period ? <AccountActivity key={`${period.from}-${period.to}-${period.dateKind}-${merchantFilter ? merchantFilter.id ?? merchantFilter.baseCategory ?? 'NONE' : 'ANY'}`} id={id} name={name} period={period}
        merchantFilter={merchantFilter} onClearMerchantFilter={() => setMerchantFilter(undefined)}
        onClassified={refresh}
        initialDirection={direction} onDirectionChange={setDirection} onSessionExpired={onSessionExpired} />
        : <p role="status">Caricamento movimenti del periodo…</p>}
    </div>
  </div>;
}
