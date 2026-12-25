import { useState } from 'react'
import { request, useQuery } from './api'
import { Field, Modal, Pager, SaveForm, Status } from './Controls'

function SiteEditor({ mode, site, item, done }) {
  const [zoneId, setZoneId] = useState('')
  const zone = site?.zones.find(z => z.id === Number(zoneId))
  const location = mode === 'Location' || mode === 'Capacity'

  async function save(form) {
    const { aisle, ...body } = Object.fromEntries(form)
    if (location) {
      body.volumeMm3 = Number(body.volumeMm3)
      body.weightG = Number(body.weightG)
      body.version = item?.version
    }
    const paths = {
      Warehouse: 'warehouses',
      Zone: `warehouses/${site?.id}/zones`,
      Aisle: `warehouses/zones/${zoneId}/aisles`,
      Location: `warehouses/aisles/${aisle}/locations`,
      Capacity: `warehouses/locations/${item?.id}`,
    }
    const id = await request(paths[mode], { method: item ? 'PUT' : 'POST', body })
    done(mode === 'Warehouse' ? id : site.id)
  }
  return <SaveForm submit={save}>
    {(mode === 'Aisle' || mode === 'Location') && <label>Zone
      <select required value={zoneId} onChange={e => setZoneId(e.target.value)}>
        <option value="">Select zone</option>{site.zones.map(z => <option key={z.id} value={z.id}>{z.code}</option>)}
      </select>
    </label>}
    {mode === 'Location' && <label>Aisle<select name="aisle" key={zoneId} required>
      <option value="">Select aisle</option>{zone?.aisles.map(a => <option key={a.id} value={a.id}>{a.name}</option>)}
    </select></label>}
    <Field name="code" label="Code" value={item?.code} readOnly={!!item} maxLength={40} />
    {mode === 'Warehouse' && <Field name="name" label="Warehouse name" maxLength={120} />}
    {location && <>
      <label>Type<select name="type" defaultValue={item?.type}>
        <option value="PICKING">Picking</option><option value="RESERVE">Reserve</option>
        <option value="FROID">Cold storage</option><option value="SOUS_DOUANE">Customs</option>
      </select></label>
      <Field type="number" name="volumeMm3" label="Maximum volume (mm³)" value={item?.volumeMm3} />
      <Field type="number" name="weightG" label="Maximum weight (g)" value={item?.weightG} />
    </>}
  </SaveForm>
}

export default function Locations({ role }) {
  const sites = useQuery('warehouses')
  const [selected, setSelected] = useState()
  const [page, setPage] = useState(0)
  const [modal, setModal] = useState()
  const site = sites.data?.find(s => s.id === selected) ?? sites.data?.[0]
  const locations = useQuery(site ? `warehouses/${site.id}/locations?page=${page}` : null)
  function select(id) {
    setSelected(id)
    setPage(0)
  }
  function done(id) {
    select(id)
    setModal(null)
    sites.reload()
    locations.reload()
  }
  return <>
    <div className="heading"><h1>Locations</h1>
      {role === 'ADMIN' && <button className="action" onClick={() => setModal({ mode: 'Warehouse' })}>+ Warehouse</button>}
    </div>
    <Status query={sites} />
    {sites.data?.length === 0 && <p>No warehouses available.</p>}
    {site && <section className="panel">
      <div className="heading">
        <label>Warehouse<select value={site.id} onChange={e => select(Number(e.target.value))}>
          {sites.data.map(s => <option key={s.id} value={s.id}>{s.name} · {s.code}</option>)}
        </select></label>
        <div className="buttons">
          <button onClick={() => setModal({ mode: 'Zone' })}>+ Zone</button>
          <button disabled={!site.zones.length} onClick={() => setModal({ mode: 'Aisle' })}>+ Aisle</button>
          <button disabled={!site.zones.some(z => z.aisles.length)} onClick={() => setModal({ mode: 'Location' })}>+ Location</button>
        </div>
      </div>
      {!site.zones.length && <p>Start by adding a zone, then create an aisle inside it.</p>}
      {site.zones.map(z => <details key={z.id}><summary>{z.code} · {z.aisles.length} aisles</summary>
        {z.aisles.map(a => a.name).join(' · ') || 'No aisles yet'}</details>)}
      <Status query={locations} />
      {locations.data?.items.length === 0 && site.zones.length > 0 && <p>No storage locations yet.</p>}
      {locations.data?.items.length > 0 && <div className="scroll"><table>
        <thead><tr>{['Zone / aisle', 'Code', 'Type', 'Volume (mm³)', 'Weight (g)', 'Status', ''].map(t => <th key={t}>{t}</th>)}</tr></thead>
        <tbody>{locations.data.items.map(row => <tr key={row.id}>
          <td>{row.zone} / {row.aisle}</td><td>{row.code}</td><td>{row.type}</td>
          <td>{row.volumeMm3.toLocaleString()}</td><td>{row.weightG.toLocaleString()}</td>
          <td>{row.blocked ? 'Blocked' : 'Open'}</td>
          <td><button onClick={() => setModal({ mode: 'Capacity', item: row })}>Configure</button></td>
        </tr>)}</tbody>
      </table></div>}
      <Pager page={page} more={locations.data?.more} change={setPage} />
    </section>}
    {modal && <Modal title={modal.item ? 'Configure location' : 'New ' + modal.mode.toLowerCase()} close={() => setModal(null)}>
      <SiteEditor {...modal} site={site} done={done} />
    </Modal>}
  </>
}
