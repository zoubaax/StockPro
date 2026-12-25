import { useState } from 'react'
import { request, useQuery } from '../catalog/api'
import { Field, Pager, SaveForm, Status } from '../catalog/Controls'

function LotPicker({ clientId, lines, add }) {
  const [reference, setReference] = useState('')
  const [page, setPage] = useState(0)
  const query = useQuery('articles?' + new URLSearchParams({ client: clientId, reference, page, size: 10 }))
  const lots = new Map()
  for (const row of query.data?.items ?? []) {
    if (row.lotId) lots.set(row.lotId, row)
  }
  return <section className="lot-picker">
    <label>Find lots by article reference
      <input type="search" value={reference} onChange={e => { setPage(0); setReference(e.target.value) }} />
    </label>
    <Status query={query} />
    {query.data && !lots.size && <p>No active lots. Register the article and lot in Articles first.</p>}
    {[...lots.values()].map(row => <div className="lot-choice" key={row.lotId}>
      <span>{row.reference} · {row.lot}<small>{row.designation}</small></span>
      <button type="button" disabled={lines.some(l => l.lotId === row.lotId)} onClick={() => add(row)}>+ Add</button>
    </div>)}
    <Pager page={page} more={query.data?.more} change={setPage} />
  </section>
}

export default function NoticeForm({ done }) {
  const sites = useQuery('warehouses')
  const clients = useQuery('articles/clients')
  const [warehouse, setWarehouse] = useState('')
  const [client, setClient] = useState('')
  const [lines, setLines] = useState([])
  const operators = useQuery(warehouse ? 'receptions/operators?warehouse=' + warehouse : null)

  async function submit(data) {
    if (!lines.length) throw new Error('Add at least one lot.')
    const body = {
      reference: data.get('reference').trim(), due: data.get('due'),
      warehouseId: Number(warehouse), clientId: Number(client),
      operatorId: Number(data.get('operator')) || null,
      lines: lines.map(({ lotId }) => ({
        lotId, quantity: Number(data.get('qty-' + lotId)), storage: data.get('type-' + lotId),
      })),
    }
    await request('receptions', { method: 'POST', body })
    done(body.reference)
  }

  return <SaveForm label="Announce arrival" submit={submit}>
    <Field label="Arrival reference" name="reference" maxLength={80} />
    <Field label="Expected date" name="due" type="date" />
    <Status query={sites} /><Status query={clients} />
    <label>Warehouse<select required value={warehouse} onChange={e => setWarehouse(e.target.value)}>
      <option value="">Select warehouse</option>
      {sites.data?.map(s => <option key={s.id} value={s.id}>{s.name} · {s.code}</option>)}
    </select></label>
    <label>Client<select required value={client} onChange={e => { setClient(e.target.value); setLines([]) }}>
      <option value="">Select client</option>
      {clients.data?.map(c => <option key={c.id} value={c.id}>{c.name}</option>)}
    </select></label>
    {warehouse && <>
      <Status query={operators} />
      <label className="wide">Receiving assignment<select name="operator" key={warehouse}>
        <option value="">Warehouse manager only</option>
        {operators.data?.map(id => <option key={id} value={id}>Operator #{id} or warehouse manager</option>)}
      </select></label>
    </>}
    {client && <LotPicker key={client} clientId={client} lines={lines} add={row => setLines([...lines, row])} />}
    {lines.map(line => <fieldset key={line.lotId}>
      <legend>{line.reference} · {line.lot}</legend>
      <Field label="Expected units" type="number" name={'qty-' + line.lotId} max={2147483647} />
      <label>Storage type<select name={'type-' + line.lotId} required defaultValue="">
        <option value="">Select type</option>
        <option value="RESERVE">Reserve</option><option value="PICKING">Picking</option>
        <option value="FROID">Cold storage</option><option value="SOUS_DOUANE">Customs</option>
      </select></label>
      <button type="button" onClick={() => setLines(lines.filter(l => l !== line))}>Remove</button>
    </fieldset>)}
  </SaveForm>
}
