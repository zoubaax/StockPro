import { useState } from 'react'
import { request, useQuery } from '../catalog/api'
import { Field, SaveForm, Status } from '../catalog/Controls'

function CountForm({ warehouses, saved }) {
  const [warehouseId, setWarehouseId] = useState('')
  const [articleQuery, setArticleQuery] = useState('')
  const locations = useQuery(warehouseId ? `inventory/warehouses/${warehouseId}/locations` : null)
  const articles = useQuery(`inventory/articles?q=${encodeURIComponent(articleQuery)}`)
  async function submit(form) {
    const accepted = await request('inventory/counts', { method: 'POST', body: {
      eventId: crypto.randomUUID(), warehouseId: Number(warehouseId), locationId: Number(form.get('locationId')),
      articleId: Number(form.get('articleId')), countedQuantity: Number(form.get('countedQuantity')),
      observedAt: new Date().toISOString(),
    } })
    saved(`Count ${accepted.eventId} queued for processing.`)
  }
  return <SaveForm submit={submit} label="Queue count">
    <label>Warehouse<select name="warehouseId" required value={warehouseId} onChange={event => setWarehouseId(event.target.value)}>
      <option value="">Choose warehouse</option>{warehouses.map(w => <option key={w.id} value={w.id}>{w.code} · {w.name}</option>)}
    </select></label>
    {warehouseId && <><Status query={locations}/><label>Location<select key={warehouseId} name="locationId" required defaultValue="">
      <option value="">Choose location</option>{(locations.data ?? []).map(l =>
        <option key={l.id} value={l.id}>{l.zone} · {l.aisle} · {l.code}</option>)}
    </select></label></>}
    <label>Find article<input type="search" maxLength={120} value={articleQuery} onChange={event => setArticleQuery(event.target.value)}/></label>
    <label>Article<select name="articleId" required defaultValue="">
      <option value="">Choose article</option>{(articles.data ?? []).map(a => <option key={a.id} value={a.id}>{a.reference} · {a.designation}</option>)}
    </select></label>
    <Field name="countedQuantity" label="Physical quantity" type="number" min={0}/>
  </SaveForm>
}

function AnomalyForm({ warehouses, saved }) {
  const [warehouseId, setWarehouseId] = useState('')
  const [articleQuery, setArticleQuery] = useState('')
  const locations = useQuery(warehouseId ? `inventory/warehouses/${warehouseId}/locations` : null)
  const articles = useQuery(`inventory/articles?q=${encodeURIComponent(articleQuery)}`)
  async function submit(form) {
    const accepted = await request('inventory/anomalies', { method: 'POST', body: {
      eventId: crypto.randomUUID(), warehouseId: Number(warehouseId),
      locationId: form.get('locationId') ? Number(form.get('locationId')) : null,
      articleId: form.get('articleId') ? Number(form.get('articleId')) : null,
      type: form.get('type'), description: form.get('description'), observedAt: new Date().toISOString(),
    } })
    saved(`Anomaly ${accepted.eventId} queued for processing.`)
  }
  return <SaveForm submit={submit} label="Queue anomaly">
    <label>Warehouse<select name="warehouseId" required value={warehouseId} onChange={event => setWarehouseId(event.target.value)}>
      <option value="">Choose warehouse</option>{warehouses.map(w => <option key={w.id} value={w.id}>{w.code} · {w.name}</option>)}
    </select></label>
    {warehouseId && <><Status query={locations}/><label>Location (optional)<select key={warehouseId} name="locationId" defaultValue="">
      <option value="">No specific location</option>{(locations.data ?? []).map(l =>
        <option key={l.id} value={l.id}>{l.zone} · {l.aisle} · {l.code}</option>)}
    </select></label></>}
    <label>Type<select name="type"><option value="CASSE">Breakage</option><option value="ECART">Quantity discrepancy</option>
      <option value="EMPLACEMENT_VIDE">Empty location</option></select></label>
    <label>Find article<input type="search" maxLength={120} value={articleQuery} onChange={event => setArticleQuery(event.target.value)}/></label>
    <label>Article (optional)<select name="articleId" defaultValue="">
      <option value="">No specific article</option>{(articles.data ?? []).map(a =>
        <option key={a.id} value={a.id}>{a.reference} · {a.designation}</option>)}
    </select></label>
    <label>Description<textarea name="description" required maxLength={500}/></label>
  </SaveForm>
}

export default function InventoryIntake() {
  const [message, setMessage] = useState('')
  const warehouses = useQuery('inventory/warehouses')
  return <>
    <div className="heading"><div><div className="eyebrow">Inventory · F-19</div><h1>Count intake</h1></div></div>
    {message && <p role="status">{message}</p>}
    <p>Submissions are queued for asynchronous processing. The recorded stock balance is included as the expected count.</p>
    <div className="overview-grid">
      <section className="panel"><h2>Cycle count</h2><Status query={warehouses}/>
        <CountForm warehouses={warehouses.data ?? []} saved={setMessage}/></section>
      <section className="panel"><h2>Report anomaly</h2><Status query={warehouses}/>
        <AnomalyForm warehouses={warehouses.data ?? []} saved={setMessage}/></section>
    </div>
  </>
}
