import { useState } from 'react'
import { request, useQuery } from '../catalog/api'
import { Modal, Pager, SaveForm, Status } from '../catalog/Controls'
import './waves.css'

function Assignment({ done }) {
  const sites = useQuery('warehouses')
  const [warehouse, setWarehouse] = useState('')
  const options = useQuery(warehouse ? 'waves/options?warehouse=' + warehouse : null)
  const [selected, setSelected] = useState([])
  const { orders = [], pickers = [] } = options.data ?? {}

  async function submit(data) {
    if (!selected.length) throw new Error('Select at least one validated order.')
    const id = await request('waves', { method: 'POST', body: {
      warehouse: Number(warehouse), picker: Number(data.get('picker')), orders: selected,
    } })
    done(id)
  }

  return <SaveForm submit={submit} label="Assign wave">
    <Status query={sites} />
    <label>Warehouse<select required value={warehouse} onChange={e => {
      setWarehouse(e.target.value)
      setSelected([])
    }}>
      <option value="">Choose warehouse</option>
      {sites.data?.map(s => <option key={s.id} value={s.id}>{s.name} · {s.code}</option>)}
    </select></label>
    <label>Picker<select name="picker" key={warehouse} required defaultValue="">
      <option value="">Choose picker</option>
      {pickers.map(p => <option key={p.id} value={p.id} disabled={p.active >= 2}>
        Picker #{p.id} · {p.active}/2 active
      </option>)}
    </select></label>
    {warehouse && <Status query={options} />}
    {options.data && <fieldset className="wave-options">
      <legend>Validated orders · {selected.length} selected</legend>
      {!pickers.some(p => p.active < 2) && <p>No available picker at this warehouse.</p>}
      {!orders.length && <p>No validated orders waiting for assignment.</p>}
      {orders.map(o => <label key={o.id}>
        <input type="checkbox" checked={selected.includes(o.id)}
          disabled={selected.length >= 50 && !selected.includes(o.id)}
          onChange={e => setSelected(e.target.checked ? [...selected, o.id] : selected.filter(id => id !== o.id))} />
        <span>#{o.id} · {o.client}</span><strong>{o.units} units</strong>
      </label>)}
    </fieldset>}
  </SaveForm>
}

function Wave({ wave, manager, confirm }) {
  const done = wave.picks.filter(p => p.pickedAt).length
  const units = wave.picks.reduce((total, p) => total + p.quantity, 0)
  return <article className="panel wave">
    <div className="heading">
      <div><h2>Wave #{wave.id} · {wave.warehouse}</h2>
        <small>Picker #{wave.picker} · {units} units · {new Date(wave.created).toLocaleString()}</small>
      </div>
      <strong>{done} / {wave.picks.length} picks</strong>
    </div>
    <progress aria-label="Picking progress" max={wave.picks.length} value={done} />
    {wave.picks.map((p, i) => {
      const prev = wave.picks[i - 1]
      return <div key={p.id}>
        {(prev?.zone !== p.zone || prev?.aisle !== p.aisle) &&
          <h3>Zone {p.zone} · Aisle {p.aisle}</h3>}
        <div className="pick-row">
          <strong>Bin {p.location}</strong>
          <span>{p.reference} · {p.designation}<small>Lot {p.lot} · Order #{p.orderId}</small></span>
          <strong>× {p.quantity}</strong>
          {p.pickedAt ? <span className="picked">✓ Picked</span> : manager ? <span>Pending</span> :
            <button className="action" onClick={() => confirm({ wave, pick: p })}>Confirm pick</button>}
        </div>
      </div>
    })}
    {wave.completed && <small>Completed {new Date(wave.completed).toLocaleString()}</small>}
  </article>
}

export default function Waves({ role }) {
  const manager = role === 'CHEF_ENTREPOT'
  const [completed, setCompleted] = useState(false)
  const [page, setPage] = useState(0)
  const [creating, setCreating] = useState(false)
  const [pending, setPending] = useState(null)
  const [message, setMessage] = useState('')
  const query = useQuery('waves?completed=' + completed + '&page=' + page)
  function show(done, feedback = '') {
    setPage(0)
    setCompleted(done)
    setMessage(feedback)
    query.reload()
  }
  async function pick() {
    const { wave, pick } = pending
    await request('waves/' + wave.id + '/picks/' + pick.id, { method: 'POST' })
    setPending(null)
    const last = wave.picks.every(p => p.pickedAt || p.id === pick.id)
    setMessage(last ? 'Wave #' + wave.id + ' moved to Completed.' : 'Pick recorded for order #' + pick.orderId + '.')
    query.reload()
  }
  return <section className="waves">
    <div className="heading"><h1>Picking waves</h1>
      {manager && <button className="action" onClick={() => setCreating(true)}>+ New wave</button>}
    </div>
    <div className="heading">
      <div className="buttons">
        <button aria-pressed={!completed} onClick={() => show(false)}>Active</button>
        <button aria-pressed={completed} onClick={() => show(true)}>Completed</button>
      </div>
      <button onClick={() => { setMessage(''); query.reload() }}>↻ Refresh</button>
    </div>
    {message && <p role="status">{message}</p>}
    <Status query={query} />
    {query.data?.items.length === 0 && <div className="panel">
      <h2>{completed ? 'No completed waves' : 'No active waves'}</h2>
      {!completed && <p>{manager ? 'Create a wave from orders validated by clients.' :
        'Your assigned picks will appear here, grouped by aisle.'}</p>}
    </div>}
    {query.data?.items.map(w => <Wave key={w.id} wave={w} manager={manager} confirm={setPending} />)}
    <Pager page={page} more={query.data?.more} change={setPage} />
    {creating && <Modal title="New picking wave" close={() => setCreating(false)}>
      <Assignment done={id => { setCreating(false); show(false, 'Wave #' + id + ' assigned.') }} />
    </Modal>}
    {pending && <Modal title={'Confirm pick · Order #' + pending.pick.orderId} close={() => setPending(null)}>
      <SaveForm label="Confirm quantity" submit={pick}>
        <p className="pick-review">Record <strong>{pending.pick.quantity} × {pending.pick.reference}</strong> from lot {pending.pick.lot}
          {' '}at {pending.pick.zone} / {pending.pick.aisle} / {pending.pick.location}? This removes the units from stock.</p>
      </SaveForm>
    </Modal>}
  </section>
}
