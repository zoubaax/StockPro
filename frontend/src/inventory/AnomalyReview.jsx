import { useState } from 'react'
import { request, useQuery } from '../catalog/api'
import { Pager, SaveForm, Status } from '../catalog/Controls'
import './anomalies.css'

const labels = { DECLAREE: 'Reported', EN_VERIFICATION: 'Under review', CORRIGEE: 'Corrected', REJETEE: 'Rejected', CLOTUREE: 'Closed' }
const next = { DECLAREE: ['EN_VERIFICATION'], EN_VERIFICATION: ['CORRIGEE', 'REJETEE'], CORRIGEE: ['CLOTUREE'], REJETEE: ['CLOTUREE'] }

function ReviewForm({ anomaly, saved }) {
  const [status, setStatus] = useState(next[anomaly.status]?.[0] ?? '')
  async function submit(form) {
    await request(`inventory/anomalies/${anomaly.eventId}/transitions`, { method: 'POST', body: {
      version: anomaly.version, status, note: form.get('note'),
    } })
    saved()
  }
  if (!next[anomaly.status]) return <p>This anomaly is closed. Its history remains available below.</p>
  return <SaveForm submit={submit} label="Save status">
    <label>Move to<select value={status} onChange={event => setStatus(event.target.value)}>
      {next[anomaly.status].map(value => <option key={value} value={value}>{labels[value]}</option>)}
    </select></label>
    <label>Review note<textarea name="note" required maxLength={500} /></label>
  </SaveForm>
}

export default function AnomalyReview() {
  const [status, setStatus] = useState('')
  const [q, setQ] = useState('')
  const [page, setPage] = useState(0)
  const [selected, setSelected] = useState(null)
  const [message, setMessage] = useState('')
  const query = useQuery(`inventory/anomalies?status=${status}&q=${encodeURIComponent(q)}&page=${page}&size=25`)
  const history = useQuery(selected ? `inventory/anomalies/${selected.eventId}/history` : null)
  function saved() {
    setMessage('Anomaly status updated and recorded in history.')
    setSelected(null)
    query.reload()
  }
  return <section className="anomaly-review">
    <div className="heading"><div><div className="eyebrow">Inventory · F-20</div><h1>Anomaly review</h1></div></div>
    <p>Review reported warehouse issues, record each decision, and close resolved or rejected anomalies.</p>
    {message && <p role="status">{message}</p>}
    <div className="anomaly-filters">
      <label>Search<input type="search" maxLength={120} value={q} onChange={event => { setQ(event.target.value); setPage(0) }} placeholder="Type, description or reporter" /></label>
      <label>Status<select value={status} onChange={event => { setStatus(event.target.value); setPage(0) }}>
        <option value="">All statuses</option>{Object.entries(labels).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
      </select></label>
    </div>
    <Status query={query} />
    {query.data && <>
      <div className="anomaly-table-wrap"><table><thead><tr><th>Reported</th><th>Issue</th><th>Warehouse</th><th>Reporter</th><th>Status</th><th /></tr></thead>
        <tbody>{query.data.items.length ? query.data.items.map(item => <tr key={item.eventId}>
          <td>{new Date(item.receivedAt).toLocaleString()}</td><td><strong>{item.type}</strong><br />{item.description}</td>
          <td>#{item.warehouseId}{item.locationId ? ` · location ${item.locationId}` : ''}</td><td>{item.actorSub}</td>
          <td><span className={`anomaly-badge ${item.status.toLowerCase()}`}>{labels[item.status]}</span></td>
          <td><button type="button" className="secondary" onClick={() => setSelected(item)}>Review</button></td>
        </tr>) : <tr><td colSpan="6">No anomalies match these filters.</td></tr>}</tbody></table></div>
      <Pager page={page} more={query.data.more} change={setPage} />
    </>}
    {selected && <section className="panel anomaly-editor"><div className="section-heading"><div><span className="section-kicker">{selected.eventId}</span><h2>Review anomaly</h2></div>
      <button className="secondary" onClick={() => setSelected(null)}>Close</button></div>
      <p><strong>{selected.type}</strong> · {selected.description}</p>
      <p>Warehouse #{selected.warehouseId} · Current status: {labels[selected.status]} · Version {selected.version}</p>
      <ReviewForm key={`${selected.eventId}-${selected.version}`} anomaly={selected} saved={saved} />
      <h3>Transition history</h3><Status query={history} />
      {history.data && (history.data.length ? <ol className="anomaly-history">{history.data.map(entry => <li key={entry.id}>
        <strong>{labels[entry.fromStatus]} → {labels[entry.toStatus]}</strong><span>{entry.note}</span>
        <small>{entry.actorSub} · {new Date(entry.occurredAt).toLocaleString()}</small>
      </li>)}</ol> : <p>No status changes recorded yet.</p>)}
    </section>}
  </section>
}
