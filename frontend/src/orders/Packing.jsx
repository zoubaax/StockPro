import { useState } from 'react'
import { request, useQuery } from '../catalog/api'
import { Field, Modal, Pager, SaveForm, Status } from '../catalog/Controls'
import './packing.css'

const tabs = { PREPAREE: 'Ready to pack', COLIS_BLOQUE: 'Blocked', COLISEE: 'Packed' }
const grams = n => n.toLocaleString() + ' g'

function Inspection({ job, done }) {
  const [boxes, setBoxes] = useState([{ measured: '', quantities: job.lines.map(l => l.quantity) }])
  function change(i, patch) {
    setBoxes(boxes.map((b, j) => i === j ? { ...b, ...patch } : b))
  }
  const remaining = job.lines.map((l, j) =>
    l.quantity - boxes.reduce((sum, box) => sum + Number(box.quantities[j]), 0))
  async function submit() {
    if (remaining.some(n => n !== 0)) throw new Error('Match each picked quantity across all parcels.')
    const body = { boxes: boxes.map(box => ({
      measured: Number(box.measured),
      items: job.lines.map((l, j) => ({ lineId: l.id, quantity: Number(box.quantities[j]) }))
        .filter(item => item.quantity > 0),
    })) }
    if (body.boxes.some(b => !b.items.length)) throw new Error('Remove empty parcels before submitting.')
    done(await request('packing/' + job.id, { method: 'POST', body }))
  }
  return <SaveForm submit={submit} label="Check and save">
    <p className="pack-wide">Match the picked quantities. Split items between parcels to keep incompatible classes separate.</p>
    {boxes.map((box, i) => {
      const expected = job.lines.reduce((sum, line, j) => sum + line.grams * Number(box.quantities[j]), 0)
      return <fieldset className="pack-box pack-wide" key={i}>
        <legend>Parcel {i + 1}</legend>
        {job.lines.map((line, j) => <label className="pack-item" key={line.id}>
          <span>{line.reference} · {line.designation}
            <small>{grams(line.grams)} each · {line.quantity} picked{line.hazard && ' · Class ' + line.hazard}</small>
          </span>
          <input required type="number" min="0" max={line.quantity} step="1" value={box.quantities[j]}
            onChange={e => change(i, { quantities: box.quantities.map((v, k) => j === k ? e.target.value : v) })} />
        </label>)}
        <label>Measured weight (g)
          <input required type="number" min="1" step="1" value={box.measured}
            onChange={e => change(i, { measured: e.target.value })} />
        </label>
        <small>Expected {grams(expected)} · tolerance ±5%</small>
        {box.measured && Math.abs(Number(box.measured) - expected) > expected / 20 &&
          <p className="pack-warning">Outside tolerance. This parcel will be blocked for review.</p>}
        {boxes.length > 1 && <button type="button" onClick={() => setBoxes(boxes.filter((_, j) => j !== i))}>
          Remove parcel
        </button>}
      </fieldset>
    })}
    <div className="pack-wide">
      {remaining.map((n, j) => n !== 0 && <p key={j} className="pack-warning">
        {job.lines[j].reference} · {Math.abs(n)} {n > 0 ? 'left to pack' : 'over the picked quantity'}
      </p>)}
      <button type="button" disabled={boxes.length >= 100} onClick={() =>
        setBoxes([...boxes, { measured: '', quantities: remaining.map(n => Math.max(0, n)) }])}>+ Add parcel</button>
    </div>
  </SaveForm>
}

export default function Packing({ role }) {
  const manager = role === 'CHEF_ENTREPOT'
  const [state, setState] = useState(manager ? 'COLIS_BLOQUE' : 'PREPAREE')
  const [page, setPage] = useState(0)
  const [editing, setEditing] = useState(null)
  const [message, setMessage] = useState('')
  const query = useQuery('packing?state=' + state + '&page=' + page)
  function show(next, feedback = '') {
    setMessage(feedback)
    setState(next)
    setPage(0)
    setEditing(null)
    query.reload()
  }
  function done(job) {
    const count = job.parcels.filter(p => p.blocked).length
    show(job.state, 'Order #' + job.id + (count ? ' · Blocked parcels: ' + count : ' · Packing complete'))
  }
  async function release(data) {
    const justification = data.get('reason').trim()
    if (!justification) throw new Error('Explain why this parcel can be released.')
    done(await request('packing/' + editing.job.id + '/parcels/' + editing.parcel.id + '/release',
      { method: 'POST', body: { justification } }))
  }
  return <section className="packing">
    <div className="heading"><h1>Packing</h1><button onClick={() => { setMessage(''); query.reload() }}>↻ Refresh</button></div>
    <div className="buttons pack-tabs">{Object.entries(tabs).map(([key, label]) =>
      <button key={key} aria-pressed={key === state} onClick={() => show(key)}>{label}</button>)}</div>
    {message && <p role="status">{message}</p>}
    <Status query={query} />
    {query.data?.items.length === 0 && <div className="panel">
      <h2>{state === 'COLIS_BLOQUE' ? 'No parcels on hold' : state === 'COLISEE' ? 'No packed orders' : 'No orders ready to pack'}</h2>
      {state === 'PREPAREE' && <p>Orders appear here after the last pick is confirmed.</p>}
    </div>}
    {query.data?.items.map(job => <article className="panel pack-job" key={job.id}>
      <div className="heading"><h2>Order #{job.id} · {job.warehouse}</h2>
        {job.state === 'EXPEDIEE' && <strong>Shipped</strong>}
        {!manager && state === 'PREPAREE' && <button className="action" onClick={() => setEditing({ job })}>Pack order</button>}
      </div>
      {state === 'PREPAREE' && job.lines.map(l => <p key={l.id}>
        {l.quantity} × {l.reference} · {l.designation} · {grams(l.grams)} each {l.hazard && ' · Class ' + l.hazard}
      </p>)}
      {job.parcels.map(p => <section key={p.id} className="pack-result">
        <strong>Parcel #{p.id} · {p.blocked ? 'Blocked' : p.releasedAt ? 'Released' : 'Passed'}</strong>
        <p>{p.contents.map(c => c.quantity + ' × ' + job.lines.find(l => l.id === c.lineId).reference
          + (c.hazard ? ' (class ' + c.hazard + ')' : '')).join(' · ')}</p>
        <p>Measured {grams(p.measured)} · Expected {grams(p.expected)}</p>
        {p.reason && <p className={p.blocked ? 'pack-warning' : ''}>{p.reason}</p>}
        {p.justification && <p>Release reason · {p.justification}</p>}
        {manager && p.blocked && <button className="action" onClick={() => setEditing({ job, parcel: p })}>Review release</button>}
      </section>)}
    </article>)}
    <Pager page={page} more={query.data?.more} change={setPage} />
    {editing && <Modal title={editing.parcel ? 'Release parcel #' + editing.parcel.id : 'Pack order #' + editing.job.id}
      close={() => setEditing(null)}>
      {editing.parcel ? <SaveForm submit={release} label="Release and alert client">
        <p className="pack-wide pack-warning">{editing.parcel.reason}</p>
        <Field name="reason" label="Required justification" maxLength={500} />
      </SaveForm> : <Inspection job={editing.job} done={done} />}
    </Modal>}
  </section>
}
