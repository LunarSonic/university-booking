import React, { useState } from 'react';
import { RefreshCw } from 'lucide-react';
import { graphSync, graphPageRank, graphBetweenness, graphCycles } from '../services/api';

export function GraphPanel() {
  const [syncResult, setSyncResult] = useState(null);
  const [pageRank, setPageRank] = useState([]);
  const [betweenness, setBetweenness] = useState([]);
  const [cycles, setCycles] = useState([]);
  const [loading, setLoading] = useState({});
  const [ran, setRan] = useState({});
  const [error, setError] = useState(null);

  const run = async (key, fn, setter) => {
    setLoading((prev) => ({ ...prev, [key]: true }));
    setRan((prev) => ({ ...prev, [key]: true }));
    setError(null);
    try {
      const data = await fn();
      setter(data);
    } catch (e) {
      setError(e.message);
    } finally {
      setLoading((prev) => ({ ...prev, [key]: false }));
    }
  };

  return (
    <div>
      <div className="section-header">
        <h2 className="section-title">Граф зависимостей</h2>
      </div>

      {error && <div className="form-error" style={{ marginBottom: '1rem' }}>{error}</div>}

      {/* Sync */}
      <div className="card" style={{ padding: '1.25rem', marginBottom: '1.5rem' }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: '1rem' }}>
          <div>
            <div style={{ fontWeight: 600, marginBottom: '0.25rem' }}>Синхронизация</div>
            <div style={{ fontSize: '13px', color: 'var(--text-muted)' }}>
              Загрузить данные из PostgreSQL и Firestore в граф
            </div>
          </div>
          <button
            className="btn btn-primary"
            onClick={() => run('sync', graphSync, setSyncResult)}
            disabled={loading.sync}
          >
            <RefreshCw size={14} />
            {loading.sync ? 'Синхронизация...' : 'Синхронизировать'}
          </button>
        </div>
        {syncResult && (
          <div style={{ marginTop: '1rem', display: 'flex', gap: '1.5rem', flexWrap: 'wrap' }}>
            {[
              ['Сервисы', syncResult.services],
              ['Пользователи', syncResult.users],
              ['Комнаты', syncResult.rooms],
              ['Бронирования', syncResult.bookings],
              ['Рёбра', syncResult.edges],
              ['Ошибки', syncResult.errors?.length ?? 0],
            ].map(([label, val]) => (
              <div key={label} style={{ textAlign: 'center' }}>
                <div style={{ fontSize: '22px', fontWeight: 700, color: label === 'Ошибки' && val > 0 ? 'var(--accent-danger)' : 'var(--accent-primary)' }}>{val}</div>
                <div style={{ fontSize: '12px', color: 'var(--text-muted)' }}>{label}</div>
              </div>
            ))}
          </div>
        )}
      </div>

      {/* PageRank + Betweenness side by side */}
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '1.5rem', marginBottom: '1.5rem' }}>
        <div className="card" style={{ padding: '1.25rem' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '1rem' }}>
            <span style={{ fontWeight: 600 }}>PageRank</span>
            <button className="btn btn-outline btn-sm" onClick={() => run('pr', graphPageRank, setPageRank)} disabled={loading.pr}>
              {loading.pr ? '...' : 'Вычислить'}
            </button>
          </div>
          {pageRank.length > 0 ? (
            <table style={{ width: '100%', fontSize: '13px', borderCollapse: 'collapse' }}>
              <thead>
                <tr style={{ color: 'var(--text-muted)', borderBottom: '1px solid var(--border-color)' }}>
                  <th style={{ textAlign: 'left', paddingBottom: '0.5rem' }}>#</th>
                  <th style={{ textAlign: 'left', paddingBottom: '0.5rem' }}>Сервис</th>
                  <th style={{ textAlign: 'right', paddingBottom: '0.5rem' }}>Score</th>
                </tr>
              </thead>
              <tbody>
                {pageRank.slice(0, 10).map((row, i) => (
                  <tr key={row.sourceId} style={{ borderBottom: '1px solid var(--border-color)' }}>
                    <td style={{ padding: '0.4rem 0', color: 'var(--text-muted)' }}>{i + 1}</td>
                    <td style={{ padding: '0.4rem 0' }}>{row.name}</td>
                    <td style={{ padding: '0.4rem 0', textAlign: 'right', fontFamily: 'monospace' }}>{row.pageRank.toFixed(4)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          ) : (
            <div style={{ color: 'var(--text-muted)', fontSize: '13px' }}>{ran.pr ? 'Нет данных в графе' : 'Нажмите «Вычислить»'}</div>
          )}
        </div>

        <div className="card" style={{ padding: '1.25rem' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '1rem' }}>
            <span style={{ fontWeight: 600 }}>Betweenness Centrality</span>
            <button className="btn btn-outline btn-sm" onClick={() => run('bc', graphBetweenness, setBetweenness)} disabled={loading.bc}>
              {loading.bc ? '...' : 'Вычислить'}
            </button>
          </div>
          {betweenness.length > 0 ? (
            <table style={{ width: '100%', fontSize: '13px', borderCollapse: 'collapse' }}>
              <thead>
                <tr style={{ color: 'var(--text-muted)', borderBottom: '1px solid var(--border-color)' }}>
                  <th style={{ textAlign: 'left', paddingBottom: '0.5rem' }}>#</th>
                  <th style={{ textAlign: 'left', paddingBottom: '0.5rem' }}>Сервис</th>
                  <th style={{ textAlign: 'right', paddingBottom: '0.5rem' }}>Score</th>
                </tr>
              </thead>
              <tbody>
                {betweenness.slice(0, 10).map((row, i) => (
                  <tr key={row.sourceId} style={{ borderBottom: '1px solid var(--border-color)' }}>
                    <td style={{ padding: '0.4rem 0', color: 'var(--text-muted)' }}>{i + 1}</td>
                    <td style={{ padding: '0.4rem 0' }}>{row.name}</td>
                    <td style={{ padding: '0.4rem 0', textAlign: 'right', fontFamily: 'monospace' }}>{row.centrality.toFixed(2)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          ) : (
            <div style={{ color: 'var(--text-muted)', fontSize: '13px' }}>{ran.bc ? 'Нет данных в графе' : 'Нажмите «Вычислить»'}</div>
          )}
        </div>
      </div>

      {/* Cycles */}
      <div className="card" style={{ padding: '1.25rem' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '1rem' }}>
          <div>
            <div style={{ fontWeight: 600 }}>Циклы зависимостей</div>
            <div style={{ fontSize: '13px', color: 'var(--text-muted)' }}>Среди рёбер «requires» до длины 4</div>
          </div>
          <button className="btn btn-outline btn-sm" onClick={() => run('cy', graphCycles, setCycles)} disabled={loading.cy}>
            {loading.cy ? '...' : 'Найти'}
          </button>
        </div>
        {cycles.length > 0 ? (
          <div style={{ display: 'flex', flexDirection: 'column', gap: '0.5rem' }}>
            {cycles.map((c, i) => (
              <div key={i} style={{ fontSize: '13px', fontFamily: 'monospace', background: 'var(--bg-secondary)', padding: '0.4rem 0.75rem', borderRadius: '6px' }}>
                Длина {c.length}: {c.serviceIds.join(' → ')}
              </div>
            ))}
          </div>
        ) : (
          <div style={{ color: 'var(--text-muted)', fontSize: '13px' }}>
            {ran.cy ? 'Циклов не найдено' : 'Нажмите «Найти»'}
          </div>
        )}
      </div>
    </div>
  );
}
