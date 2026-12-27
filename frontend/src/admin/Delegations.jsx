import { useState } from 'react'
import { request, useQuery } from '../catalog/api'
import { Field, SaveForm, Status } from '../catalog/Controls'

export default function Delegations() {
  const [revision, setRevision] = useState(0)
  const [error, setError] = useState('')
  const query = useQuery(`delegations?v=${revision}`)
  const warehouses = useQuery('delegations/eligible')
  const colleagues = useQuery('delegations/managers')
  const myWarehouses = warehouses.data ?? []
  const mine = query.data ?? []
  const staff = colleagues.data ?? []

  async function create(form) {
    setError('')
    try {
      await request('delegations', { method: 'POST', body: {
        warehouseId: Number(form.get('warehouseId')), delegateSub: form.get('delegateSub'), days: Number(form.get('days')),
      } })
      setRevision(value => value + 1)
    } catch (e) { setError(e.message) }
  }
  async function revoke(id) {
    setError('')
    try { await request(`delegations/${id}`, { method: 'DELETE' }); setRevision(value => value + 1) }
    catch (e) { setError(e.message) }
  }

  return <>
    <div className="heading"><div><div className="eyebrow">Warehouse access · F-35</div><h1>Delegations</h1></div></div>
    <section className="panel"><h2>Delegate warehouse management</h2>
      <p>Choose a warehouse assigned directly to you and another warehouse manager. Access ends automatically after 1–30 days.</p>
      <Status query={warehouses}/><Status query={colleagues}/>
      <SaveForm submit={create} label="Create delegation">
        <label>Warehouse<select name="warehouseId" required defaultValue="">
          <option value="">Choose warehouse</option>{myWarehouses.map(w => <option key={w.id} value={w.id}>{w.code} · {w.name}</option>)}
        </select></label>
        <label>Colleague<select name="delegateSub" required defaultValue="">
          <option value="">Choose warehouse manager</option>{staff.map(user => <option key={user.id} value={user.id}>{user.firstName} {user.lastName} · {user.username}</option>)}
        </select></label>
        <Field name="days" label="Duration (days)" type="number" min={1} max={30} value={7}/>
      </SaveForm>
    </section>
    {error && <p role="alert">{error}</p>}
    <section className="panel"><h2>Delegation history</h2><Status query={query}/>
      {query.data && (mine.length ? <div className="scroll"><table><thead><tr>
        <th>Warehouse</th><th>From</th><th>To</th><th>Starts</th><th>Expires</th><th>Status</th><th /></tr></thead>
        <tbody>{mine.map(row => <tr key={row.id}><td>{row.warehouse}</td><td>{row.fromSub}</td><td>{row.toSub}</td>
          <td>{new Date(row.startsAt).toLocaleString()}</td><td>{new Date(row.expiresAt).toLocaleString()}</td>
          <td>{row.active ? 'Active' : row.revokedAt ? 'Revoked' : 'Expired'}</td>
          <td>{row.active && <button onClick={() => revoke(row.id)}>Revoke</button>}</td>
        </tr>)}</tbody></table></div> : <p>No delegations yet.</p>)}
    </section>
  </>
}
