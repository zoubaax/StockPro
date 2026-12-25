import { useState } from 'react'
import { useQuery } from '../catalog/api'
import { Modal, Pager, Status } from '../catalog/Controls'
import NoticeForm from './NoticeForm'
import Inspection, { PlacementList } from './Inspection'
import './receiving.css'

function ReceiptCard({ receipt, inspect }) {
  const complete = Boolean(receipt.completedAt)
  return <section className="panel receipt">
    <div className="heading">
      <div><h2>{receipt.reference}</h2><small>{receipt.warehouse} · {receipt.client} · Due {receipt.due}</small></div>
      {complete ? <small>Confirmed {new Date(receipt.completedAt).toLocaleString()}</small>
        : <span>{receipt.operatorId ? 'Operator #' + receipt.operatorId : 'Manager only'}</span>}
    </div>
    <div className="scroll"><table>
      <thead><tr><th>Article / lot</th><th>Storage</th><th>Expected</th>
        {complete && <><th>Received</th><th>Rejected</th><th>Accepted</th><th>Notes</th></>}</tr></thead>
      <tbody>{receipt.lines.map(line => <tr key={line.id}>
        <td>{line.article}<small>{line.lot}</small></td><td>{line.storage}</td><td>{line.expected}</td>
        {complete && <><td>{line.received}</td><td>{line.rejected}</td>
          <td>{line.received - line.rejected}</td><td>{line.reason || '—'}</td></>}
      </tr>)}</tbody>
    </table></div>
    {complete && <details><summary>Recorded putaway</summary>
      <PlacementList lines={receipt.lines} placements={receipt.placements} />
    </details>}
    {!complete && inspect && <button className="action" onClick={() => inspect(receipt)}>Inspect delivery</button>}
  </section>
}

export default function Receptions({ role }) {
  const [completed, setCompleted] = useState(false)
  const [page, setPage] = useState(0)
  const [notice, setNotice] = useState(false)
  const [inspection, setInspection] = useState(null)
  const [message, setMessage] = useState('')
  const query = useQuery(`receptions?completed=${completed}&page=${page}`)
  function show(done, feedback = '') {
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
        <button aria-pressed={!completed} onClick={() => show(false)}>Expected</button>
        <button aria-pressed={completed} onClick={() => show(true)}>Completed</button>
      </div>
      <button onClick={query.reload}>↻ Refresh</button>
    </div>
    {message && <p className="proposal" role="status">{message}</p>}
    <Status query={query} />
    {query.data?.items.length === 0 && <section className="panel">
      <h2>{completed ? 'No completed receipts' : 'No upcoming deliveries'}</h2>
      <p>{role === 'ADMIN' && !completed ? 'Create a notice for a client and select the expected lots.'
        : 'Receipts in your scope will appear here.'}</p>
    </section>}
    {query.data?.items.map(receipt => <ReceiptCard key={receipt.id} receipt={receipt}
      inspect={role === 'ADMIN' ? null : setInspection} />)}
    <Pager page={page} more={query.data?.more} change={setPage} />
    {notice && <Modal title="New arrival notice" close={() => setNotice(false)}>
      <NoticeForm done={ref => show(false, ref + ' announced. Awaiting warehouse inspection.')} />
    </Modal>}
    {inspection && <Modal title={'Inspect ' + inspection.reference} close={() => setInspection(null)}>
      <Inspection receipt={inspection} done={confirmed} />
    </Modal>}
  </div>
}
