import { useState } from 'react'
import { useQuery } from '../catalog/api'
import { Pager, Status } from '../catalog/Controls'
import OrderDetails from './OrderDetails'
import { Tracking, ShippingDocuments } from './Shipments'
import OrderWizard from './OrderWizard'
import Reservation, { OrderStatus } from './Reservation'
import './orders.css'

export default function Orders() {
  const [creating, setCreating] = useState(false)
  const [message, setMessage] = useState('')
  const [page, setPage] = useState(0)
  const query = useQuery('orders?page=' + page)

  function done(order) {
    setMessage('Order #' + order.id + ' submitted. Choose Reserve stock to hold the items.')
    setCreating(false)
    setPage(0)
    query.reload()
  }

  function refresh(feedback) {
    setMessage(feedback)
    query.reload()
  }

  if (creating) return <OrderWizard done={done} close={() => setCreating(false)} />

  return <section className="orders">
    <div className="heading">
      <h1>Outbound orders</h1>
      <div className="buttons">
        <button onClick={() => refresh('')}>↻ Refresh</button>
        <button className="action" onClick={() => { setMessage(''); setCreating(true) }}>+ New order</button>
      </div>
    </div>
    {message && <p role="status">{message}</p>}
    <Status query={query} />
    {query.data?.items.length === 0 && <div className="panel">
      <h2>No outbound orders yet</h2><p>Choose articles and a delivery address to place your first order.</p>
    </div>}
    {query.data?.items.map(order => <article className="panel" key={order.id}>
      <div className="heading">
        <div><h2>Order #{order.id}</h2><small>{new Date(order.created).toLocaleString()}</small></div>
        <OrderStatus status={order.status} />
      </div>
      {order.packingAlerts?.map(alert => <p role="status" key={alert.parcelId}>
        Parcel #{alert.parcelId} was released by a warehouse manager after a packing check on {new Date(alert.sentAt).toLocaleString()}.
      </p>)}
      <OrderDetails {...order} />
      {order.shipment ? <>
        <Tracking shipment={order.shipment} />
        <ShippingDocuments orderId={order.id} />
      </> : <Reservation order={order} changed={refresh} />}
    </article>)}
    <Pager page={page} more={query.data?.more} change={setPage} />
  </section>
}
