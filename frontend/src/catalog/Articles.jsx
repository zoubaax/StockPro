import { useState } from 'react'
import { api, request, useQuery } from './api'
import { Field, Modal, Pager, SaveForm, Status } from './Controls'

function ArticleEditor({ item, mode, clients, done }) {
  const adding = mode === 'Add lot'
  async function submit(form) {
    const body = Object.fromEntries(form)
    body.version = item.version
    body.expiry ||= null
    body.origin ||= null
    if (!adding) {
      body.reorderPoint = Number(body.reorderPoint || 0)
      body.clientId = item.clientId ?? Number(body.clientId)
      body.lotId = item.lotId
      body.lotVersion = item.lotVersion
      body.hazard ||= null
      for (const key of ['lengthMm', 'widthMm', 'heightMm', 'weightG']) body[key] = Number(body[key])
    }
    const path = item.id ? 'articles/' + item.id : 'articles'
    await request(adding ? path + '/lots' : path, { method: item.id && !adding ? 'PUT' : 'POST', body })
    done()
  }
  return <SaveForm submit={submit}>
    {!adding && <>
      <label>Client<select name="clientId" required defaultValue={item.clientId || ''} disabled={!!item.id}>
        <option value="">Select client</option>
        {clients.map(c => <option key={c.id} value={c.id}>{c.name}</option>)}
      </select></label>
      <Field name="reference" label="Reference" value={item.reference} maxLength={80} />
      <Field name="designation" label="Article name" value={item.designation} maxLength={200} />
      <Field name="hazard" label="Danger class" value={item.hazard} optional maxLength={32} />
      {['lengthMm', 'widthMm', 'heightMm', 'weightG'].map((key, index) =>
        <Field key={key} name={key} label={['Length (mm)', 'Width (mm)', 'Height (mm)', 'Weight (g)'][index]}
          value={item[key]} type="number" />)}
      <Field name="reorderPoint" label="Reorder point (units)" value={item.reorderPoint ?? 0} type="number" min={0} />
    </>}
    <Field name="lot" label="Lot number" value={adding ? '' : item.lot} maxLength={80} />
    <Field name="expiry" label="Expiry (DLUO)" value={adding ? '' : item.expiry} optional type="date" />
    <Field name="origin" label="Origin code" value={adding ? '' : item.origin} optional maxLength={2} />
  </SaveForm>
}

function History({ id }) {
  const [page, setPage] = useState(0)
  const query = useQuery(`articles/${id}/history?page=${page}`)
  return <>
    <Status query={query} />
    {query.data?.items.length === 0 && <p>No events recorded yet.</p>}
    {query.data?.items.map((event, index) => <div className="event" key={index}>
      <strong>{event.kind} · {event.lot}</strong>
      <span>{event.source || '—'} → {event.destination || '—'} · Qty {event.quantity ?? '—'}</span>
      <small>{new Date(event.time).toLocaleString()}</small>
    </div>)}
    <Pager page={page} more={query.data?.more} change={setPage} />
  </>
}

function Documents({ item, editable }) {
  const path = `articles/${item.id}/documents`
  const query = useQuery(path)
  async function upload(data) {
    if (data.get('file').size > 10 * 1024 * 1024) throw new Error('Maximum file size is 10 MiB.')
    await request('./uploads?article=' + item.id, { method: 'POST', body: data })
    query.reload()
  }
  return <>
    <Status query={query} />
    {query.data?.length === 0 && <p>No documents attached.</p>}
    {query.data?.map(file => <a className="file" key={file.id} href={api + path + '/' + file.id}>
      ↓ {file.name} · {Math.ceil(file.size / 1024)} KB
    </a>)}
    {editable && <SaveForm submit={upload} label="Upload document">
      <Field type="file" name="file" label="PDF, JPEG or PNG · up to 10 MiB" accept=".pdf,.jpg,.jpeg,.png" />
    </SaveForm>}
  </>
}

export default function Articles({ role }) {
  const admin = role === 'ADMIN'
  const clients = useQuery(admin ? 'articles/clients' : null)
  const [filters, setFilters] = useState('')
  const [page, setPage] = useState(0)
  const [modal, setModal] = useState(null)
  const query = useQuery(`articles?page=${page}&${filters}`)
  function search(event) {
    event.preventDefault()
    const entries = [...new FormData(event.currentTarget)].filter(([, value]) => value)
    setFilters(new URLSearchParams(entries).toString())
    setPage(0)
  }
  function done() {
    setModal(null)
    setPage(0)
    query.reload()
  }
  const { mode, item } = modal || {}
  return <>
    <div className="heading"><h1>Articles</h1>
      {admin && <button className="action" onClick={() => setModal({ mode: 'New article', item: {} })}>+ New article</button>}
    </div>
    <section className="panel">
      {admin && <Status query={clients}/>}
      <form className="filters" onSubmit={search} onReset={() => { setPage(0); setFilters('') }}>
        <Field name="reference" label="Reference" optional />
        {admin && <label>Client<select name="client"><option value="">All clients</option>
          {clients.data?.map(c => <option key={c.id} value={c.id}>{c.name}</option>)}</select></label>}
        <Field name="lot" label="Lot" optional />
        <Field name="location" label="Location" optional />
        <Field name="expiry" label="Expiry" type="date" optional />
        <Field name="quantity" label="Quantity" type="number" min={0} optional />
        <label>Status<select name="archived"><option value="">Active</option><option value="true">Archived</option></select></label>
        <div className="buttons"><button className="action">Search</button><button type="reset">Clear</button></div>
      </form>
      <Status query={query} />
      {query.data?.items.length === 0 && <p>No articles match this search.</p>}
      {query.data?.items.length > 0 && <div className="scroll"><table>
        <thead><tr>{['Article', 'Client', 'Lot / expiry', 'Location', 'On hand', 'Reserved', 'Available', 'Reorder point', 'Actions'].map(t => <th key={t}>{t}</th>)}</tr></thead>
        <tbody>{query.data.items.map((row, index) => <tr key={index}>
          <td><strong>{row.reference}</strong><small>{row.designation}</small></td>
          <td>{row.client}</td><td>{row.lot || '—'}<small>{row.expiry}</small></td>
          <td>{row.location || '—'}</td><td>{row.quantity}</td><td>{row.reserved}</td><td>{row.quantity - row.reserved}</td><td>{row.reorderPoint}</td>
          <td><div className="buttons">{['History', ...(role !== 'CHEF_ENTREPOT' ? ['Documents'] : []),
            ...(admin && !row.archived ? ['Edit', 'Add lot', 'Archive'] : [])].map(action =>
            <button key={action} onClick={() => setModal({ mode: action, item: row })}>{action}</button>)}</div></td>
        </tr>)}</tbody>
      </table></div>}
      <Pager page={page} more={query.data?.more} change={setPage} />
    </section>
    {modal && <Modal title={mode + (item.reference ? ' · ' + item.reference : '')} close={() => setModal(null)}>
      {mode === 'History' ? <History id={item.id} /> :
        mode === 'Documents' ? <Documents item={item} editable={admin && !item.archived} /> :
        mode === 'Archive' ? <SaveForm label="Archive article" submit={async () => {
          await request(`articles/${item.id}/archive?version=${item.version}`, { method: 'POST', body: {} })
          done()
        }}><p>This removes the article from active searches and preserves its history.</p></SaveForm> :
        <ArticleEditor item={item} mode={mode} clients={clients.data || []} done={done} />}
    </Modal>}
  </>
}
