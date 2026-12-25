import { useState } from 'react'
import { request, useQuery } from '../catalog/api'
import { Field, Modal, Pager, SaveForm, Status } from '../catalog/Controls'

const suppliers = 'procurement/suppliers'

function ArticlePicker({ offer }) {
  const [search, setSearch] = useState('')
  const [page, setPage] = useState(0)
  const [selection, setSelection] = useState(offer.articleId
    ? { id: offer.articleId, reference: offer.articleReference, clientName: offer.clientName } : null)
  const query = useQuery('procurement/articles?' + new URLSearchParams({ q: search, page }))
  const articles = query.data?.items ?? []
  const options = selection && !articles.some(a => a.id === selection.id) ? [selection, ...articles] : articles
  return <div style={{ gridColumn: '1 / -1' }}>
    <label>Find a StockPro article
      <input type="search" placeholder="Reference, description or client" maxLength={120}
        value={search} onChange={event => { setSearch(event.target.value); setPage(0) }} />
    </label>
    <Status query={query} />
    <label>Linked article (optional)
      <select name="articleId" value={selection?.id ?? ''}
        onChange={event => setSelection(options.find(a => a.id === Number(event.target.value)))}>
        <option value="">No linked article</option>
        {options.map(a => <option key={a.id} value={a.id}>
          {a.reference} · {a.clientName}{a.designation && ' · ' + a.designation}
        </option>)}
      </select>
    </label>
    {query.data && !articles.length && <small>No active articles match. You can link one later.</small>}
    <Pager page={page} more={query.data?.more} change={setPage} />
  </div>
}

function Editor({ row, supplier, close, save }) {
  const title = (row.id ? 'Edit ' : 'New ') + (supplier ? 'catalog item' : 'supplier')
  async function submit(form) {
    const body = Object.fromEntries(form)
    body.active = body.active === 'true'
    if (row.id) body.version = row.version
    if (supplier) {
      body.articleId = Number(body.articleId) || null
      body.minQuantity = Number(body.minQuantity)
      body.leadDays = Number(body.leadDays)
    }
    await save(body)
  }
  return <Modal title={title} close={close}>
    <SaveForm submit={submit} label={row.id ? 'Save changes' : supplier ? 'Add item' : 'Add supplier'}>
      {supplier ? <>
        <Field label="Supplier SKU" name="sku" value={row.sku} maxLength={60} />
        <Field label="Description" name="designation" value={row.designation} maxLength={180} />
        <Field label="Unit price" name="unitPrice" value={row.unitPrice} type="number"
          min="0.0001" step="0.0001" max="9999999999.9999" />
        <label>Currency<select name="currency" defaultValue={row.currency ?? 'MAD'}>
          {['MAD', 'EUR', 'USD'].map(code => <option key={code}>{code}</option>)}
        </select></label>
        <Field label="Minimum quantity" name="minQuantity" type="number" max={2147483647} value={row.minQuantity ?? 1} />
        <Field label="Lead time (days)" name="leadDays" type="number" min={0} max={2147483647} value={row.leadDays ?? 0} />
        <ArticlePicker offer={row} />
      </> : <>
        <Field label="Supplier code" name="code" value={row.code} maxLength={40} />
        <Field label="Company name" name="name" value={row.name} maxLength={150} />
        <Field label="Email (optional)" name="email" type="email" optional value={row.email} maxLength={254} />
        <Field label="Phone (optional)" name="phone" type="tel" optional value={row.phone} maxLength={40} />
        <Field label="Address (optional)" name="address" optional value={row.address} maxLength={300} />
      </>}
      <label>Status<select name="active" defaultValue={String(row.active ?? true)}>
        <option value="true">Active</option><option value="false">Archived</option>
      </select></label>
    </SaveForm>
  </Modal>
}

function Directory({ supplier, open }) {
  const [active, setActive] = useState(true)
  const [q, setQ] = useState('')
  const [page, setPage] = useState(0)
  const [editing, setEditing] = useState(null)
  const [notice, setNotice] = useState('')
  const path = supplier ? suppliers + '/' + supplier.id + '/offers' : suppliers
  const query = useQuery(path + '?' + new URLSearchParams({ active, q, page }))
  const writable = !supplier || supplier.active
  function filter(text, enabled) {
    setQ(text)
    setPage(0)
    setActive(enabled)
    setNotice('')
  }
  async function save(body) {
    await request(editing.id ? path + '/' + editing.id : path,
      { method: editing.id ? 'PUT' : 'POST', body })
    setEditing(null)
    filter(supplier ? body.sku.trim() : body.code.trim(), body.active)
    setNotice(body.active ? 'Saved. Clear the search to see all active entries.' : 'Archived. Edit the status to restore.')
    query.reload()
  }
  return <>
    <div className="heading">
      <div><div className="eyebrow">{supplier ? 'Purchase catalog · ' + supplier.code : 'Procurement'}</div>
        <h1>{supplier ? supplier.name : 'Suppliers'}</h1></div>
      <div className="buttons">
        {supplier && <button onClick={() => open(null)}>← All suppliers</button>}
        {writable && <button className="action" onClick={() => setEditing({})}>
          {supplier ? 'Add item' : 'Add supplier'}
        </button>}
      </div>
    </div>
    <section className="panel">
      {!writable && <p>This supplier is archived. Restore it to change the catalog.</p>}
      <div className="filters">
        <label>Search<input type="search" maxLength={120} value={q}
          placeholder={supplier ? 'SKU, description, article or client' : 'Code, name, email or phone'}
          onChange={event => filter(event.target.value, active)} /></label>
        <label>Status<select value={String(active)} onChange={event => filter(q, event.target.value === 'true')}>
          <option value="true">Active</option><option value="false">Archived</option>
        </select></label>
        <div className="buttons">
          {q && <button onClick={() => filter('', active)}>Clear search</button>}
          <button onClick={query.reload}>Refresh</button>
        </div>
      </div>
      {notice && <p role="status">{notice}</p>}
      <Status query={query} />
      {query.data && (query.data.items.length ? <div className="scroll">
        <table>
          <thead><tr>{supplier ? <>
            <th>Supplier SKU</th><th>StockPro article</th><th>Unit price</th><th>Minimum</th><th>Lead time</th>
          </> : <><th>Supplier</th><th>Contact</th><th>Address</th></>}
          <th>Actions</th></tr></thead>
          <tbody>{query.data.items.map(row => <tr key={row.id}>
            {supplier ? <>
              <td><strong>{row.sku}</strong><br />{row.designation}</td>
              <td>{row.articleId ? <>{row.articleReference}<br />{row.clientName}</> : 'Unlinked'}</td>
              <td>{row.unitPrice} {row.currency}</td><td>{row.minQuantity}</td>
              <td>{row.leadDays} {row.leadDays === 1 ? 'day' : 'days'}</td>
            </> : <>
              <td><strong>{row.name}</strong><br />{row.code}</td>
              <td>{row.email || '—'}<br />{row.phone}</td><td>{row.address || '—'}</td>
            </>}
            <td><div className="buttons">
              {!supplier && <button onClick={() => open(row)}>Catalog</button>}
              {writable ? <button onClick={() => setEditing(row)}>Edit</button> : 'Read only'}
            </div></td>
          </tr>)}</tbody>
        </table>
      </div> : <p>{supplier ? 'No catalog items found.' : 'No suppliers found.'}</p>)}
      <Pager page={page} more={query.data?.more} change={setPage} />
    </section>
    {editing && <Editor row={editing} supplier={supplier} close={() => setEditing(null)} save={save} />}
  </>
}

export default function Suppliers() {
  const [supplier, setSupplier] = useState(null)
  return <Directory key={supplier?.id ?? 'suppliers'} supplier={supplier} open={setSupplier} />
}
