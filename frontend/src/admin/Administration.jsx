import { useState } from 'react'
import { request, useQuery } from '../catalog/api'
import { Field, Modal, Pager, SaveForm, Status } from '../catalog/Controls'

const roles = ['ADMIN', 'CHEF_ENTREPOT', 'PREPARATEUR', 'ACHETEUR', 'TRANSITAIRE', 'COMPTABLE', 'CLIENT']

function EditAction({ onClick, item }) {
  return <button className="inline-flex min-h-9 items-center justify-center gap-2 rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm font-semibold text-slate-700 transition hover:border-emerald-700/30 hover:bg-slate-50 hover:text-emerald-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-orange-500" aria-label={`Edit ${item}`} title={`Edit ${item}`} onClick={onClick}>
    <svg className="h-4 w-4 fill-none stroke-current stroke-[1.7]" aria-hidden="true" viewBox="0 0 20 20" focusable="false">
      <path d="M11.8 4.1 15.9 8.2M3.5 16.5l3.4-.7 8.5-8.5a1.8 1.8 0 0 0-2.5-2.5l-8.5 8.5-.9 3.2Z" />
    </svg>
    <span>Edit</span>
  </button>
}

function AccountEditor({ item, clients, warehouses, done }) {
  async function save(form) {
    const role = form.get('role')
    const body = {
      email: form.get('email'), firstName: form.get('firstName'), lastName: form.get('lastName'), role,
      clientId: role === 'CLIENT' ? Number(form.get('clientId')) : null,
      warehouseIds: form.getAll('warehouseIds').map(Number),
    }
    if (item) body.enabled = form.get('enabled') === 'on'
    else { body.username = form.get('username'); body.password = form.get('password') }
    await request(item ? `admin/users/${item.id}` : 'admin/users', { method: item ? 'PUT' : 'POST', body })
    done()
  }
  const role = item?.roles?.[0] ?? 'CLIENT'
  return <SaveForm submit={save} label={item ? 'Save account' : 'Create account'}>
    {!item && <><Field name="username" label="Username" maxLength={80}/>
      <Field name="password" label="Temporary password" type="password" minLength={12} maxLength={128}/></>}
    <Field name="email" label="Email" type="email" value={item?.email} maxLength={254}/>
    <Field name="firstName" label="First name" value={item?.firstName} maxLength={80}/>
    <Field name="lastName" label="Last name" value={item?.lastName} maxLength={80}/>
    <label>Role<select name="role" defaultValue={role}>{roles.map(value => <option key={value}>{value}</option>)}</select></label>
    <label>Client<select name="clientId" defaultValue={item?.clientId ?? ''}>
      <option value="">No client</option>{clients.map(value => <option key={value.id} value={value.id}>{value.code} · {value.name}</option>)}
    </select></label>
    <label>Warehouse assignments<select name="warehouseIds" multiple defaultValue={item?.warehouseIds?.map(String) ?? []} size={Math.min(5, Math.max(2, warehouses.length))}>
      {warehouses.map(value => <option key={value.id} value={value.id}>{value.code} · {value.name}</option>)}
    </select><small>Use Ctrl/Command to choose multiple warehouses.</small></label>
    {item && <label className="check-field"><input type="checkbox" name="enabled" defaultChecked={item.enabled}/>Account enabled</label>}
  </SaveForm>
}

function ClientEditor({ item, done }) {
  async function save(form) {
    await request(item ? `admin/clients/${item.id}` : 'admin/clients', { method: item ? 'PUT' : 'POST', body: {
      code: form.get('code'), name: form.get('name'), version: item?.version ?? null,
    } })
    done()
  }
  return <SaveForm submit={save} label={item ? 'Save client' : 'Create client'}>
    <Field name="code" label="Client code" value={item?.code} maxLength={40} disabled={!!item}/>
    <Field name="name" label="Organization name" value={item?.name} maxLength={160}/>
  </SaveForm>
}

function WarehouseEditor({ item, done }) {
  async function save(form) {
    await request(item ? `admin/warehouses/${item.id}` : 'admin/warehouses', { method: item ? 'PUT' : 'POST', body: {
      code: form.get('code'), name: form.get('name'), version: item?.version ?? null,
    } })
    done()
  }
  return <SaveForm submit={save} label={item ? 'Save warehouse' : 'Create warehouse'}>
    <Field name="code" label="Warehouse code" value={item?.code} maxLength={40} disabled={!!item}/>
    <Field name="name" label="Warehouse name" value={item?.name} maxLength={120}/>
  </SaveForm>
}

export default function Administration() {
  const [section, setSection] = useState('Users')
  const [q, setQ] = useState('')
  const [page, setPage] = useState(0)
  const [revision, setRevision] = useState(0)
  const [modal, setModal] = useState(null)
  const users = useQuery(`admin/users?q=${encodeURIComponent(q)}&page=${page}&v=${revision}`)
  const clients = useQuery(`admin/clients?v=${revision}`)
  const warehouses = useQuery(`admin/warehouses?v=${revision}`)
  function done() { setModal(null); setRevision(value => value + 1) }
  const title = section === 'Users' ? 'Users and roles' : section
  return <>
    <div className="heading"><div><div className="eyebrow">Administration · F-33</div><h1>{title}</h1></div>
      <button className="action inline-flex items-center gap-2" onClick={() => setModal({ kind: section, item: null })}><svg className="h-4 w-4 fill-none stroke-current stroke-2" viewBox="0 0 20 20" aria-hidden="true"><path d="M10 3v14M3 10h14"/></svg>Add {section === 'Users' ? 'user' : section.slice(0, -1).toLowerCase()}</button>
    </div>
    <section className="panel">
      <div className="buttons">{['Users', 'Clients', 'Warehouses'].map(value =>
        <button key={value} aria-pressed={section === value} onClick={() => { setSection(value); setPage(0) }}>{value}</button>)}</div>
      {section === 'Users' ? <>
        <div className="filters"><label>Search users<input type="search" maxLength={120} value={q}
          onChange={event => { setQ(event.target.value); setPage(0) }}/></label></div><Status query={users}/>
        {users.data && (users.data.items.length ? <div className="scroll"><table><thead><tr>
          <th>User</th><th>Role</th><th>Client</th><th>Warehouses</th><th>Status</th><th /></tr></thead><tbody>
          {users.data.items.map(user => <tr key={user.id}><td><strong>{user.username}</strong><small>{user.email}</small></td>
            <td>{user.roles.join(', ') || 'No role'}</td><td>{clients.data?.find(c => c.id === user.clientId)?.name ?? '—'}</td>
            <td>{user.warehouseIds.map(id => warehouses.data?.find(w => w.id === id)?.code ?? id).join(', ') || '—'}</td>
            <td>{user.enabled ? 'Enabled' : 'Disabled'}</td><td><EditAction item={user.username} onClick={() => setModal({ kind: 'Users', item: user })}/></td>
          </tr>)}</tbody></table></div> : <p>No users found.</p>)}
        <Pager page={page} more={users.data?.more} change={setPage}/>
      </> : section === 'Clients' ? <>
        <Status query={clients}/>{clients.data && (clients.data.length ? <div className="scroll"><table><thead><tr><th>Code</th><th>Client</th><th /></tr></thead><tbody>
          {clients.data.map(item => <tr key={item.id}><td>{item.code}</td><td>{item.name}</td>
            <td><EditAction item={item.name} onClick={() => setModal({ kind: 'Clients', item })}/></td></tr>)}
        </tbody></table></div> : <p>No clients found.</p>)}
      </> : <>
        <Status query={warehouses}/>{warehouses.data && (warehouses.data.length ? <div className="scroll"><table><thead><tr><th>Code</th><th>Warehouse</th><th /></tr></thead><tbody>
          {warehouses.data.map(item => <tr key={item.id}><td>{item.code}</td><td>{item.name}</td>
            <td><EditAction item={item.name} onClick={() => setModal({ kind: 'Warehouses', item })}/></td></tr>)}
        </tbody></table></div> : <p>No warehouses found.</p>)}
      </>}
    </section>
    {modal && <Modal title={`${modal.item ? 'Edit' : 'Add'} ${modal.kind === 'Users' ? 'user' : modal.kind.slice(0, -1).toLowerCase()}`}
      close={() => setModal(null)}>{modal.kind === 'Users' ? <AccountEditor item={modal.item}
        clients={clients.data ?? []} warehouses={warehouses.data ?? []} done={done}/> :
        modal.kind === 'Clients' ? <ClientEditor item={modal.item} done={done}/> :
          <WarehouseEditor item={modal.item} done={done}/>}</Modal>}
  </>
}
