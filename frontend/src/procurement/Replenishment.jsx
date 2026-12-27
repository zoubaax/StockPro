import { useState } from 'react'
import { request, useQuery } from '../catalog/api'
import { Status } from '../catalog/Controls'

export default function Replenishment() {
  const [revision, setRevision] = useState(0)
  const [busy, setBusy] = useState(null)
  const [message, setMessage] = useState('')
  const query = useQuery(`procurement/replenishment?v=${revision}`)
  async function order(alert, offer) {
    setBusy(offer.offerId)
    setMessage('')
    try {
      const quantity = Math.max(alert.shortage, offer.minQuantity)
      const result = await request('procurement/purchase-orders', { method: 'POST', body: {
        supplierId: offer.supplierId, lines: [{ offerId: offer.offerId, quantity }],
      } })
      setMessage(`Created ${result.order.orderNumber} for ${alert.reference} (${quantity} units).`)
      setRevision(value => value + 1)
    } catch (error) { setMessage(error.message) }
    finally { setBusy(null) }
  }
  return <>
    <div className="heading"><div><div className="eyebrow">Procurement · F-17 / RM-04</div>
      <h1>Replenishment</h1></div><button onClick={() => setRevision(value => value + 1)}>Refresh</button></div>
    <section className="panel"><p>Available stock excludes reservations, expired lots, blocked locations and customs hold.</p>
      {message && <p role="status">{message}</p>}<Status query={query} />
      {query.data && (query.data.length ? <div className="scroll"><table>
        <thead><tr><th>Article</th><th>Client</th><th>Available</th><th>Reorder point</th><th>Shortage</th><th>Supplier proposals</th></tr></thead>
        <tbody>{query.data.map(alert => <tr key={alert.articleId}>
          <td><strong>{alert.reference}</strong><small>{alert.designation}</small></td><td>{alert.clientName}</td>
          <td>{alert.available}</td><td>{alert.reorderPoint}</td><td>{alert.shortage}</td>
          <td>{alert.offers.length ? alert.offers.map(offer => <div className="event" key={offer.offerId}>
            <strong>{offer.supplierName} · {offer.unitPrice} {offer.currency}</strong>
            <span>{offer.sku} · min {offer.minQuantity} · {offer.leadDays} day lead</span>
            <button disabled={busy != null} onClick={() => order(alert, offer)}>
              {busy === offer.offerId ? 'Creating…' : `Order ${Math.max(alert.shortage, offer.minQuantity)}`}
            </button>
          </div>) : <span>No active linked supplier offer</span>}</td>
        </tr>)}</tbody></table></div> : <p>No articles are below their reorder point.</p>)}
    </section>
  </>
}
