import { useState } from 'react'
import { api, request, useQuery } from '../catalog/api'
import { Field, Modal, Pager, SaveForm, Status } from '../catalog/Controls'
import './shipments.css'

export function Tracking({ shipment }) {
  const [feedback, setFeedback] = useState('')
  async function copy() {
    try {
      await navigator.clipboard.writeText(shipment.trackingNumber)
      setFeedback('Copied')
    } catch {
      setFeedback('Select the number to copy it manually.')
    }
  }
  return <div className="tracking">
    <div><small>Carrier</small><strong>{shipment.carrier}</strong></div>
    <div><small>Tracking number</small>
      <strong className="tracking-number">{shipment.trackingNumber}</strong>
      <button type="button" onClick={copy} aria-label="Copy tracking number">Copy</button>
      <small aria-live="polite">{feedback}</small>
    </div>
    <div><small>Departed</small>
      <time dateTime={shipment.departedAt}>{new Date(shipment.departedAt).toLocaleString()}</time>
    </div>
  </div>
}

export function ShippingDocuments({ orderId, labels = false }) {
  const [busy, setBusy] = useState('')
  const [error, setError] = useState('')
  async function download(kind) {
    setBusy(kind)
    setError('')
    try {
      const response = await fetch(api + 'shipments/' + orderId + '/' + kind + '.pdf', {
        headers: { Accept: 'application/pdf, application/json' }, cache: 'no-store', redirect: 'error',
      })
      if (response.status === 401) return window.location.reload()
      if (!response.ok || !response.headers.get('Content-Type')?.startsWith('application/pdf')) {
        const details = await response.json().catch(() => null)
        throw new Error(details?.message || 'Document unavailable. Refresh the page and try again.')
      }
      const url = URL.createObjectURL(await response.blob())
      const link = document.createElement('a')
      link.href = url
      link.download = 'stockpro-' + kind + '-' + orderId + '.pdf'
      link.click()
      setTimeout(() => URL.revokeObjectURL(url), 30000)
    } catch (e) { setError(e.message) }
    finally { setBusy('') }
  }
  return <div className="buttons shipping-documents">
    <button disabled={!!busy} onClick={() => download('delivery-note')}>
      {busy === 'delivery-note' ? 'Generating…' : '↓ Delivery note (PDF)'}
    </button>
    {labels && <button disabled={!!busy} onClick={() => download('labels')}>
      {busy === 'labels' ? 'Generating…' : '↓ Parcel labels (PDF)'}
    </button>}
    {error && <p role="alert">{error}</p>}
  </div>
}

function Destination({ address }) {
  return <div><small>Deliver to</small>{address.destinataire}<br />{address.rue}<br />
    {address.codePostal} {address.ville}, {address.pays}</div>
}

function Dispatch({ row, done }) {
  async function submit(data) {
    const body = { carrier: data.get('carrier').trim(), trackingNumber: data.get('tracking').trim() }
    if (!body.carrier || !body.trackingNumber) throw new Error('Enter a carrier and tracking number.')
    const result = await request('shipments/' + row.orderId + '/depart', { method: 'POST', body })
    done(result.orderId)
  }
  return <SaveForm label="Confirm departure" submit={submit}>
    <Destination address={row.address} />
    <div><small>From {row.warehouse}</small>
      {row.parcels.map(p => '#' + p.id).join(', ')}
    </div>
    <Field name="carrier" label="Dispatch carrier" value={row.requestedCarrier} maxLength={120} />
    <Field name="tracking" label="Tracking number" maxLength={120} autoComplete="off" />
    <p>Confirm only after all parcels have left the warehouse. The client will see these details immediately.
      This action cannot be undone.</p>
  </SaveForm>
}

export default function Shipments({ role }) {
  const manager = role === 'CHEF_ENTREPOT'
  const [ready, setReady] = useState(manager)
  const [page, setPage] = useState(0)
  const [search, setSearch] = useState('')
  const [editing, setEditing] = useState(null)
  const [message, setMessage] = useState('')
  const path = ready ? 'shipments/ready?page=' + page :
    'shipments?page=' + page + '&q=' + encodeURIComponent(search.trim())
  const query = useQuery(path)

  function show(next, feedback = '') {
    setEditing(null)
    setMessage(feedback)
    setSearch('')
    setPage(0)
    setReady(next)
    query.reload()
  }

  return <section className="shipments">
    <div className="heading">
      <h1>Shipments</h1>
      <button onClick={() => { setMessage(''); query.reload() }}>↻ Refresh</button>
    </div>
    <div className="heading">
      {manager && <div className="buttons">
        <button aria-pressed={ready} onClick={() => show(true)}>Ready to ship</button>
        <button aria-pressed={!ready} onClick={() => show(false)}>Departures</button>
      </div>}
      {!ready && <input type="search" aria-label="Search by carrier or tracking number"
        placeholder="Carrier or tracking number" maxLength={120} value={search}
        onChange={e => { setSearch(e.target.value); setMessage(''); setPage(0) }} />}
    </div>
    {message && <p className="dispatch-notice" role="status">{message}</p>}
    <Status query={query} />
    {query.data?.items.length === 0 && <section className="panel">
      <h2>{ready ? 'No orders ready to ship' : search.trim() ? 'No matching shipments' : 'No shipments yet'}</h2>
      <p>{ready ? 'Orders appear when all parcels have passed packing checks or been released.' :
        search.trim() ? 'Try a different carrier or tracking number.' : 'Confirmed departures will appear here.'}</p>
    </section>}
    {query.data?.items.map(row => <article key={row.orderId} className="panel shipment">
      <div className="heading">
        <div><h2>Order #{row.orderId}</h2><small>From {row.warehouse}</small></div>
        {ready && <button className="action" onClick={() => setEditing(row)}>Record departure</button>}
      </div>
      <div className="dispatch-route">
        <Destination address={row.address} />
        <div><small>{row.parcels.length === 1 ? '1 parcel' : row.parcels.length + ' parcels'}</small>
          {row.parcels.map(p => <span key={p.id}>#{p.id} · {p.grams.toLocaleString()} g</span>)}
        </div>
        {ready && <div><small>Requested carrier</small>{row.requestedCarrier}</div>}
      </div>
      {row.shipment && <Tracking shipment={row.shipment} />}
      <ShippingDocuments orderId={row.orderId} labels={manager} />
    </article>)}
    <Pager page={page} more={query.data?.more} change={setPage} />
    {editing && <Modal title={'Dispatch order #' + editing.orderId} close={() => setEditing(null)}>
      <Dispatch row={editing} done={id => show(false, 'Departure confirmed for order #' + id + '.')} />
    </Modal>}
  </section>
}
