import { useState } from 'react'
import { request, useQuery } from '../catalog/api'
import { Field, Modal, Pager, Status } from '../catalog/Controls'

const root = 'procurement/purchase-orders'

function NewOrder({ close, saved }) {
  const suppliersQuery = useQuery('procurement/suppliers?active=true&page=0')
  const [supplierId, setSupplierId] = useState('')
  const offersQuery = useQuery(supplierId ? `procurement/suppliers/${supplierId}/offers?active=true&page=0` : '')
  const [quantities, setQuantities] = useState({})
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  async function submit(event) {
    event.preventDefault()
    setBusy(true)
    setError('')
    try {
      const lines = Object.entries(quantities).filter(([, quantity]) => Number(quantity) > 0)
        .map(([offerId, quantity]) => ({ offerId: Number(offerId), quantity: Number(quantity) }))
      if (!lines.length) throw new Error('Add a quantity for at least one catalog item.')
      const detail = await request(root, { method: 'POST', body: { supplierId: Number(supplierId), lines } })
      saved(detail)
    } catch (e) { setError(e.message) }
    finally { setBusy(false) }
  }
  return <Modal title="New purchase order" close={close}>
    <form className="editor" onSubmit={submit}>
      <label>Supplier<select required value={supplierId} onChange={event => {
        setSupplierId(event.target.value)
        setQuantities({})
      }}>
        <option value="">Choose a supplier</option>
        {(suppliersQuery.data?.items ?? []).map(supplier =>
          <option key={supplier.id} value={supplier.id}>{supplier.name} · {supplier.code}</option>)}
      </select></label>
      <Status query={suppliersQuery} />
      {supplierId && <>
        <Status query={offersQuery} />
        {offersQuery.data?.items.length > 0 ? <div className="scroll">
          <table><thead><tr><th>Catalog item</th><th>Unit price</th><th>Minimum</th><th>Order quantity</th></tr></thead>
            <tbody>{offersQuery.data.items.map(offer => <tr key={offer.id}>
              <td><strong>{offer.sku}</strong><br />{offer.designation}</td>
              <td>{offer.unitPrice} {offer.currency}</td><td>{offer.minQuantity}</td>
              <td><input aria-label={`Quantity for ${offer.sku}`} type="number" min="0" step="1"
                max={2147483647} value={quantities[offer.id] ?? ''}
                onChange={event => setQuantities(current => ({ ...current, [offer.id]: event.target.value }))} /></td>
            </tr>)}</tbody>
          </table>
        </div> : offersQuery.data && <p>This supplier has no active catalog items.</p>}
      </>}
      {error && <p role="alert">{error}</p>}
      <button className="action" disabled={busy || !supplierId}>{busy ? 'Creating…' : 'Place purchase order'}</button>
    </form>
  </Modal>
}

function RecordDelivery({ detail, close, saved }) {
  const [reference, setReference] = useState('')
  const [quantities, setQuantities] = useState({})
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  async function submit(event) {
    event.preventDefault()
    setBusy(true)
    setError('')
    try {
      const lines = Object.entries(quantities).filter(([, quantity]) => Number(quantity) > 0)
        .map(([purchaseOrderLineId, quantity]) => ({ purchaseOrderLineId: Number(purchaseOrderLineId), quantity: Number(quantity) }))
      if (!lines.length) throw new Error('Enter a received quantity for at least one line.')
      saved(await request(`${root}/${detail.order.id}/deliveries`, {
        method: 'POST', body: { reference, lines },
      }))
    } catch (e) { setError(e.message) }
    finally { setBusy(false) }
  }
  return <Modal title={`Record delivery · ${detail.order.orderNumber}`} close={close}>
    <form className="editor" onSubmit={submit}>
      <Field label="Delivery reference" name="reference" value={reference} maxLength={80}
        onChange={event => setReference(event.target.value)} />
      <div className="scroll"><table><thead><tr><th>Item</th><th>Remaining</th><th>Received now</th></tr></thead>
        <tbody>{detail.lines.filter(line => line.receivedQuantity < line.quantity).map(line => {
          const remaining = line.quantity - line.receivedQuantity
          return <tr key={line.id}><td><strong>{line.sku}</strong><br />{line.designation}</td>
            <td>{remaining}</td><td><input type="number" min="0" max={remaining} step="1"
              aria-label={`Received quantity for ${line.sku}`} value={quantities[line.id] ?? ''}
              onChange={event => setQuantities(current => ({ ...current, [line.id]: event.target.value }))} /></td>
          </tr>
        })}</tbody></table></div>
      {error && <p role="alert">{error}</p>}
      <button className="action" disabled={busy}>{busy ? 'Saving…' : 'Save delivery'}</button>
    </form>
  </Modal>
}

function OrderDetail({ id, back }) {
  const [revision, setRevision] = useState(0)
  const [receiving, setReceiving] = useState(false)
  const query = useQuery(`${root}/${id}?v=${revision}`)
  const detail = query.data
  function saved() { setReceiving(false); setRevision(value => value + 1) }
  return <>
    <div className="heading"><div><div className="eyebrow">Purchase order history</div>
      <h1>{detail?.order.orderNumber ?? 'Purchase order'}</h1></div>
      <div className="buttons"><button onClick={back}>← Purchase orders</button>
        {detail?.order.status !== 'RECEIVED' && detail && <button className="action" onClick={() => setReceiving(true)}>Record delivery</button>}
      </div></div>
    <section className="panel"><Status query={query} />{detail && <>
      <dl className="order-facts">
        <div><dt>Supplier</dt><dd>{detail.order.supplierName} · {detail.order.supplierCode}</dd></div>
        <div><dt>Status</dt><dd>{detail.order.status.replaceAll('_', ' ')}</dd></div>
        <div><dt>Placed</dt><dd>{detail.order.placedAt}</dd></div>
        <div><dt>Expected delivery</dt><dd>{detail.order.expectedDeliveryAt}</dd></div>
        <div><dt>Completed</dt><dd>{detail.order.deliveredAt ?? 'Awaiting delivery'}</dd></div>
        <div><dt>Actual lead time</dt><dd>{detail.order.actualLeadDays == null ? '—' : `${detail.order.actualLeadDays} days`}</dd></div>
        <div><dt>Days vs expected</dt><dd>{detail.order.delayDays == null ? '—' : detail.order.delayDays === 0 ? 'On time' : detail.order.delayDays > 0 ? `${detail.order.delayDays} days late` : `${Math.abs(detail.order.delayDays)} days early`}</dd></div>
        <div><dt>Order value</dt><dd>{detail.order.totalAmount} {detail.order.currency}</dd></div>
      </dl>
      <h2>Order lines</h2><div className="scroll"><table><thead><tr><th>Catalog item</th><th>Article</th><th>Ordered</th><th>Received</th><th>Unit price</th></tr></thead>
        <tbody>{detail.lines.map(line => <tr key={line.id}>
          <td><strong>{line.sku}</strong><br />{line.designation}</td>
          <td>{line.articleReference ?? 'Unlinked'}</td><td>{line.quantity}</td>
          <td>{line.receivedQuantity} / {line.quantity}</td><td>{line.unitPrice} {line.currency}</td>
        </tr>)}</tbody></table></div>
      <h2>Delivery events</h2>{detail.deliveries.length ? <div className="scroll"><table>
        <thead><tr><th>Received</th><th>Reference</th><th>Items</th></tr></thead><tbody>
          {detail.deliveries.map(delivery => <tr key={delivery.id}><td>{delivery.receivedAt}</td><td>{delivery.reference}</td>
            <td>{delivery.lines.map(line => `${line.sku}: ${line.quantity}`).join(' · ')}</td></tr>)}
        </tbody></table></div> : <p>No deliveries recorded yet.</p>}
    </>}</section>
    {receiving && <RecordDelivery detail={detail} close={() => setReceiving(false)} saved={saved} />}
  </>
}

export default function PurchaseOrders() {
  const [q, setQ] = useState('')
  const [status, setStatus] = useState('')
  const [page, setPage] = useState(0)
  const [selected, setSelected] = useState(null)
  const [creating, setCreating] = useState(false)
  const [revision, setRevision] = useState(0)
  const query = useQuery(`${root}?${new URLSearchParams({ q, status, page, v: revision })}`)
  if (selected) return <OrderDetail id={selected} back={() => setSelected(null)} />
  function created(detail) { setCreating(false); setRevision(value => value + 1); setSelected(detail.order.id) }
  return <>
    <div className="heading"><div><div className="eyebrow">Procurement · F-16 / F-18</div><h1>Purchase orders</h1></div>
      <button className="action" onClick={() => setCreating(true)}>New purchase order</button></div>
    <section className="panel"><div className="filters">
      <label>Search<input type="search" maxLength={120} value={q} placeholder="Order or supplier"
        onChange={event => { setQ(event.target.value); setPage(0) }} /></label>
      <label>Status<select value={status} onChange={event => { setStatus(event.target.value); setPage(0) }}>
        <option value="">All purchase orders</option><option value="ORDERED">Ordered</option>
        <option value="PARTIALLY_RECEIVED">Partially received</option><option value="RECEIVED">Received</option>
      </select></label>
      <button onClick={() => setRevision(value => value + 1)}>Refresh</button>
    </div><Status query={query} />
      {query.data && (query.data.items.length ? <div className="scroll"><table>
        <thead><tr><th>Order</th><th>Supplier</th><th>Placed</th><th>Expected</th><th>Status</th><th>Actual lead</th><th>Delay</th><th /></tr></thead>
        <tbody>{query.data.items.map(order => <tr key={order.id}>
          <td><strong>{order.orderNumber}</strong><br />{order.totalAmount} {order.currency}</td>
          <td>{order.supplierName}<br />{order.supplierCode}</td><td>{order.placedAt}</td><td>{order.expectedDeliveryAt}</td>
          <td>{order.status.replaceAll('_', ' ')}</td>
          <td>{order.actualLeadDays == null ? '—' : `${order.actualLeadDays} days`}</td>
          <td>{order.delayDays == null ? '—' : order.delayDays === 0 ? 'On time' : order.delayDays > 0 ? `${order.delayDays} late` : `${Math.abs(order.delayDays)} early`}</td>
          <td><button onClick={() => setSelected(order.id)}>Open</button></td>
        </tr>)}</tbody></table></div> : <p>No purchase orders found.</p>)}
      <Pager page={page} more={query.data?.more} change={setPage} />
    </section>
    {creating && <NewOrder close={() => setCreating(false)} saved={created} />}
  </>
}
