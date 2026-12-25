import { useEffect, useState } from 'react'
import { request } from '../catalog/api'
import { Modal } from '../catalog/Controls'

const labels = {
  EN_ATTENTE_RESERVATION: 'Awaiting reservation',
  EN_LISTE_ATTENTE: 'Waitlisted',
  RESERVEE: 'Reserved',
  VALIDEE: 'Validated',
  EN_PREPARATION: 'Picking in progress',
  PREPAREE: 'Picked',
  COLIS_BLOQUE: 'Packing on hold',
  COLISEE: 'Packed',
  EXPEDIEE: 'Shipped',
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
  const [canJoin, setCanJoin] = useState(false)
  const waiting = order.status === 'EN_LISTE_ATTENTE'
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
    setCanJoin(false)
    setBusy(true)
    setCancel(false)
    try {
      await request('orders/' + order.id + '/' + action, { method: 'POST' })
      changed('Order #' + order.id + ' ' + message)
    } catch (e) {
      setCanJoin(e.code === 'WAITLIST_AVAILABLE')
      setError(e.message)
    }
    finally { setBusy(false) }
  }

  if (order.status === 'ANNULEE') return <p>{order.expiresAt ? 'Reserved stock released.' : 'Removed from the waiting list.'}</p>
  return <section className="reservation" aria-label="Stock reservation">
    {pending && <>
      <p>Reserve all items together using the earliest eligible lots. You’ll have 24 hours to validate.</p>
      <button className="action" disabled={busy}
        onClick={() => act('reserve', 'reserved. Check the lots and validate before the deadline.')}>Reserve stock</button>
    </>}
    {canJoin && pending && <div>
      <p role="alert">{error}</p>
      <p>Join the queue for this warehouse. You’ll have 4 hours to validate once all items are available.</p>
      <button className="action" disabled={busy}
        onClick={() => act('waitlist', 'joined the waiting list.')}>Join waiting list</button>
    </div>}
    {waiting && <>
      <p>Waiting since <strong>{new Date(order.queuedAt).toLocaleString()}</strong>. No stock is held yet.</p>
      <p>Refresh to check for an offer. You’ll have 4 hours to validate once stock is assigned.</p>
      <button disabled={busy} onClick={() => setCancel(true)}>Cancel waiting order</button>
    </>}
    {held && order.queuedAt && <strong>Waiting list offer · 4 hours to validate</strong>}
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
      <p>{waiting ? 'You will lose your place in the queue.' : 'This closes the order and releases all reserved units.'}</p>
      <div className="buttons">
        <button onClick={() => setCancel(false)}>Keep order</button>
        <button className="action" onClick={() => act('cancel', 'cancelled.')}>Cancel order</button>
      </div>
    </Modal>}
    {error && !canJoin && <p role="alert">{error}</p>}
  </section>
}
