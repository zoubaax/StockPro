import { useState } from 'react'
import { useQuery } from '../catalog/api'
import { Modal, Pager, Status } from '../catalog/Controls'
import NoticeForm from './NoticeForm'
import Inspection, { PlacementList } from './Inspection'
import { DockForm, DockSummary, today } from './DockSchedule'
import './receiving.css'

function ReceiptCard({ receipt, inspect, book, compact }) {
  const complete = Boolean(receipt.completedAt)
  return <section className="panel receipt">
    <div className="heading">
      <div><h2>{receipt.reference}</h2><small>{receipt.warehouse} · {receipt.client} · Due {receipt.due}</small></div>
      {complete ? <small>Confirmed {new Date(receipt.completedAt).toLocaleString()}</small>
        : <span>{receipt.operatorId ? 'Operator #' + receipt.operatorId : 'Manager only'}</span>}
    </div>
    <DockSummary receipt={receipt} />
    {!compact && <div className="scroll"><table>
      <thead><tr><th>Article / lot</th><th>Storage</th><th>Expected</th>
        {complete && <><th>Received</th><th>Rejected</th><th>Accepted</th><th>Notes</th></>}</tr></thead>
      <tbody>{receipt.lines.map(line => <tr key={line.id}>
        <td>{line.article}<small>{line.lot}</small></td><td>{line.storage}</td><td>{line.expected}</td>
        {complete && <><td>{line.received}</td><td>{line.rejected}</td>
          <td>{line.received - line.rejected}</td><td>{line.reason || '—'}</td></>}
      </tr>)}</tbody>
    </table></div>}
    {complete && <details><summary>Recorded putaway</summary>
      <PlacementList lines={receipt.lines} placements={receipt.placements} />
    </details>}
    {!complete && <div className="buttons dock-actions">
      {book && <button onClick={() => book({ receipt })}>{receipt.slot ? 'Edit booking' : 'Book dock'}</button>}
      {book && receipt.slot && <button onClick={() => book({ receipt, remove: true })}>Remove booking</button>}
      {inspect && <button className="action" onClick={() => inspect(receipt)}>Inspect delivery</button>}
    </div>}
  </section>
}

export default function Receptions({ role }) {
  const [planning, setPlanning] = useState(false)
  const [day, setDay] = useState(today)
  const [booking, setBooking] = useState(null)
  const [completed, setCompleted] = useState(false)
  const [page, setPage] = useState(0)
  const [notice, setNotice] = useState(false)
  const [inspection, setInspection] = useState(null)
  const [message, setMessage] = useState('')
  const query = useQuery(planning ? `receptions/schedule?day=${day}&page=${page}` : `receptions?completed=${completed}&page=${page}`)
  function show(done, feedback = '', schedule = false) {
    setBooking(null)
    setPlanning(schedule)
    setPage(0)
    setCompleted(done)
    setMessage(feedback)
    setInspection(null)
    setNotice(false)
    query.reload()
  }
  function confirmed(receipt) {
    const units = receipt.placements.reduce((sum, p) => sum + p.quantity, 0)
    show(true, receipt.reference + ' confirmed. ' + units + ' units added to stock.')
  }
  return <div className="receiving">
    <div className="heading">
      <h1>Receptions</h1>
      {role === 'ADMIN' && <button className="action" onClick={() => setNotice(true)}>+ Arrival notice</button>}
    </div>
    <div className="heading">
      <div className="buttons">
        <button aria-pressed={!completed && !planning} onClick={() => show(false)}>Expected</button>
        <button aria-pressed={planning} onClick={() => show(false, '', true)}>Dock schedule</button>
        <button aria-pressed={completed} onClick={() => show(true)}>Completed</button>
      </div>
      <button onClick={query.reload}>↻ Refresh</button>
    </div>
    {planning && <label className="dock-day">Arrival date · Casablanca
      <input type="date" value={day} onChange={e => {
        if (e.target.value) { setDay(e.target.value); setPage(0); setMessage('') }
      }} />
    </label>}
    {message && <p className="proposal" role="status">{message}</p>}
    <Status query={query} />
    {query.data?.items.length === 0 && <section className="panel">
      <h2>{planning ? 'No open dock bookings for this date' : completed ? 'No completed receipts' : 'No upcoming deliveries'}</h2>
      <p>{planning ? 'Check another date or open Expected to view arrival notices.' : role === 'ADMIN' && !completed ? 'Create a notice for a client and select the expected lots.'
        : 'Receipts in your scope will appear here.'}</p>
    </section>}
    {query.data?.items.map(receipt => <ReceiptCard key={receipt.id} receipt={receipt}
      compact={planning} book={role === 'PREPARATEUR' ? null : setBooking}
      inspect={role === 'ADMIN' ? null : setInspection} />)}
    <Pager page={page} more={query.data?.more} change={setPage} />
    {booking && <Modal title={booking.remove ? 'Remove booking' : 'Dock appointment'} close={() => setBooking(null)}>
      <DockForm {...booking} done={(feedback, date) => {
        if (date) setDay(date)
        show(false, feedback, planning || Boolean(date))
      }} />
    </Modal>}
    {notice && <Modal title="New arrival notice" close={() => setNotice(false)}>
      <NoticeForm done={ref => show(false, ref + ' announced. Awaiting warehouse inspection.')} />
    </Modal>}
    {inspection && <Modal title={'Inspect ' + inspection.reference} close={() => setInspection(null)}>
      <Inspection receipt={inspection} done={confirmed} />
    </Modal>}
  </div>
}
