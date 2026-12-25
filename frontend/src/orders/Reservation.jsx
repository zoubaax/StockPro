import { useEffect, useState } from 'react'
import { request } from '../catalog/api'
import { Modal } from '../catalog/Controls'

const labels = {
  EN_ATTENTE_RESERVATION: 'Awaiting reservation',
  RESERVEE: 'Reserved',
  VALIDEE: 'Validated',
  ANNULEE: 'Cancelled',
}

export function OrderStatus({ status }) {
  return <span className="order-status">{labels[status] ?? status}</span>
}

export default function Reservation({ order, changed }) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [cancel, setCancel] = useState(false)
  const [expired, setExpired] = useState(false)
  const held = order.status === 'RESERVEE'
  const pending = order.status === 'EN_ATTENTE_RESERVATION'

  useEffect(() => {
    if (!held) return
    const delay = Date.parse(order.expiresAt) - Date.now()
    const timer = setTimeout(() => setExpired(true), Math.max(0, delay))
    return () => clearTimeout(timer)
  }, [held, order.expiresAt])

  async function act(action, message) {
    setError('')
    setBusy(true)
    setCancel(false)
    try {
      await request('orders/' + order.id + '/' + action, { method: 'POST' })
      changed('Order #' + order.id + ' ' + message)
    } catch (e) { setError(e.message) }
    finally { setBusy(false) }
  }

  if (order.status === 'ANNULEE') return <p>Reserved stock released.</p>
  return <section className="reservation" aria-label="Stock reservation">
    {pending && <>
      <p>Reserve all items together using the earliest eligible lots. You’ll have 24 hours to validate.</p>
      <button className="action" disabled={busy}
        onClick={() => act('reserve', 'reserved. Check the lots and validate before the deadline.')}>Reserve stock</button>
    </>}
    {order.allocations.length > 0 && <div className="lot-summary">
      <strong>Reserved lots</strong>
      {order.allocations.map(a => <div className="order-line" key={JSON.stringify([a.reference, a.lot])}>
        <span>{a.reference} · {a.lot}<small>{a.expiry ? 'Expires ' + a.expiry : 'No expiry date'}</small></span>
        <strong>× {a.quantity.toLocaleString()}</strong>
      </div>)}
    </div>}
    {held && (expired ? <p>Validation deadline passed. Refresh to check the automatic release.</p> : <>
      <p>Validate by <strong>{new Date(order.expiresAt).toLocaleString()}</strong> or the order will be cancelled.</p>
      <div className="buttons">
        <button className="action" disabled={busy}
          onClick={() => act('validate', 'validated. Stock remains reserved for picking.')}>Validate order</button>
        <button disabled={busy} onClick={() => setCancel(true)}>Cancel order</button>
      </div>
    </>)}
    {cancel && <Modal title={'Cancel order #' + order.id + '?'} close={() => setCancel(false)}>
      <p>This closes the order and releases all reserved units.</p>
      <div className="buttons">
        <button onClick={() => setCancel(false)}>Keep order</button>
        <button className="action" onClick={() => act('cancel', 'cancelled. Stock released.')}>Release stock and cancel</button>
      </div>
    </Modal>}
    {error && <p role="alert">{error}</p>}
  </section>
}
