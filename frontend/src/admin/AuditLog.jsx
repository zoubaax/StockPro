import { useState } from 'react'
import { api, useQuery } from '../catalog/api'
import { Field, Pager, Status } from '../catalog/Controls'

export default function AuditLog() {
  const [q, setQ] = useState('')
  const [search, setSearch] = useState('')
  const [page, setPage] = useState(0)
  const query = useQuery(`admin/audit?${new URLSearchParams({ q: search, page, size: 25 })}`)
  function submit(event) { event.preventDefault(); setPage(0); setSearch(q) }
  const exportHref = `${api}admin/audit/export?${new URLSearchParams({ q: search })}`
  return <>
    <div className="heading"><div><div className="eyebrow">Administration · F-34 / RM-08</div><h1>Audit log</h1></div>
      <a className="action" href={exportHref}>Export CSV</a></div>
    <section className="panel"><form className="filters" onSubmit={submit}>
      <Field label="Filter activity" name="q" optional value={q} onChange={event => setQ(event.target.value)} maxLength={120} />
      <button className="action">Search</button>
    </form><Status query={query} />
      {query.data && (query.data.items.length ? <div className="scroll"><table>
        <thead><tr><th>When</th><th>Actor</th><th>Action</th><th>Entity</th><th>Entity ID</th><th>IP address</th></tr></thead>
        <tbody>{query.data.items.map(row => <tr key={row.id}>
          <td>{new Date(row.occurredAt).toLocaleString()}</td><td>{row.actor}</td><td>{row.action}</td>
          <td>{row.entityType}</td><td>{row.entityId ?? '—'}</td><td>{row.ipAddress}</td>
        </tr>)}</tbody></table></div> : <p>No audit entries found.</p>)}
      <Pager page={page} more={query.data?.more} change={setPage} />
    </section>
  </>
}
