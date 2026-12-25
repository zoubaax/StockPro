export default function OrderDetails({ lines, warehouse, address, carrier, shipment }) {
  return <div className="order-details">
    {lines.map(line => <div className="order-line" key={line.articleId}>
      <span><strong>{line.reference}</strong> · {line.designation}</span>
      <strong>× {line.quantity.toLocaleString()}</strong>
    </div>)}
    <div className="order-line"><strong>Total units</strong>
      <strong>{lines.reduce((sum, l) => sum + l.quantity, 0).toLocaleString()}</strong>
    </div>
    <div className="route-details">
      <div><small>Ship from</small>{warehouse}<small>{shipment ? 'Requested carrier' : 'Carrier'}</small>{carrier}</div>
      <div><small>Deliver to</small>{address.destinataire}<br />{address.rue}<br />
        {address.codePostal} {address.ville}, {address.pays}</div>
    </div>
  </div>
}
