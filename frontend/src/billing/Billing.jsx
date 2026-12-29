import { useState } from 'react'
import { api, request, useQuery } from '../catalog/api'
import { Field, SaveForm, Status } from '../catalog/Controls'
import './billing.css'

const methods = {
  BANK_TRANSFER: 'Bank transfer', DIRECT_DEBIT: 'Direct debit', SIMULATED_CARD: 'Simulated card', LEGACY: 'Earlier payment',
}

function InvoiceRow({ invoice, role, refresh }) {
  const [open, setOpen] = useState(false)
  const detail = useQuery(open ? `billing/invoices/${invoice.id}` : null)
  const [message, setMessage] = useState('')
  async function pay(form) {
    await request(`billing/invoices/${invoice.id}/payments`, { method: 'POST', body: {
      eventId: crypto.randomUUID(), amount: Number(form.get('amount')), reference: form.get('reference'), method: form.get('method'),
    } })
    setMessage('Payment record saved.')
    detail.reload()
    refresh()
  }
  async function credit(form) {
    await request(`billing/invoices/${invoice.id}/credit-notes`, { method: 'POST', body: {
      eventId: crypto.randomUUID(), amount: Number(form.get('amount')), reason: form.get('reason'),
    } })
    detail.reload()
    refresh()
  }
  async function download() {
    const response = await fetch(`${api}billing/invoices/${invoice.id}/pdf`, { credentials: 'same-origin', cache: 'no-store', redirect: 'error' })
    if (!response.ok) throw new Error('Could not download the invoice PDF.')
    const url = URL.createObjectURL(await response.blob())
    const link = document.createElement('a'); link.href = url; link.download = `stockpro-invoice-${invoice.id}.pdf`; link.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  }
  const balance = detail.data?.invoice ?? invoice
  const remaining = Math.round(balance.totalAmount * 100 - balance.paidAmount * 100 - balance.creditedAmount * 100) / 100
  return <>
    <tr><td>{invoice.periodStart} – {invoice.periodEnd}</td><td>#{invoice.clientId}</td>
      <td>{invoice.totalAmount} {invoice.currency}</td><td>{invoice.paidAmount} {invoice.currency}</td><td>{invoice.creditedAmount} {invoice.currency}</td>
      <td><span className={`invoice-status ${invoice.status.toLowerCase()}`}>{invoice.status}</span></td>
      <td className="invoice-actions"><button className="secondary" onClick={() => setOpen(!open)}>{open ? 'Hide' : 'Details'}</button>
        <button className="secondary" onClick={() => download().catch(error => setMessage(error.message))}>PDF</button></td></tr>
    {open && <tr><td colSpan="7"><div className="invoice-detail"><Status query={detail}/>
      {detail.data && <><h3>Invoice lines</h3><ul>{detail.data.lines.map(line => <li key={line.id}>{line.description}<strong>{line.amount} {line.currency}</strong></li>)}</ul>
        <h3>Credit notes</h3>
        {detail.data.creditNotes.length ? <ul>{detail.data.creditNotes.map(note =>
          <li key={note.id}>{note.reason}<strong>{note.amount} {invoice.currency}</strong></li>)}</ul> : <p>No credit notes issued.</p>}
        <h3>Payments</h3>{detail.data.payments.length ? <ul>{detail.data.payments.map(payment => <li key={payment.id}>{methods[payment.method]} · {payment.reference}<strong>{payment.amount} {invoice.currency}</strong></li>)}</ul> : <p>No payments recorded.</p>}
      </>}
      {message && <p role="status">{message}</p>}
      <p className="my-4 font-semibold">Balance due: {remaining.toFixed(2)} {invoice.currency}</p>
      {remaining > 0 && (role === 'ADMIN' || role === 'COMPTABLE') && <SaveForm submit={credit} label="Issue credit note">
        <Field name="amount" label="Credit amount" type="number" min="0.01" step="0.01" max={remaining.toFixed(2)} />
        <Field name="reason" label="Reason for credit" maxLength={120} />
      </SaveForm>}
      {remaining > 0 && (role === 'CLIENT' || role === 'COMPTABLE' || role === 'ADMIN') && <SaveForm submit={pay} label="Record payment">
        <Field name="amount" label={`Amount due: ${remaining.toFixed(2)} ${invoice.currency}`} type="number" min="0.01" step="0.01" max={remaining.toFixed(2)} />
        <label>Payment method<select name="method" required>
          {Object.entries(methods).filter(([key]) => key !== 'LEGACY').map(([key, label]) =>
            <option key={key} value={key}>{label}</option>)}
        </select></label>
        <Field name="reference" label="Payment reference" maxLength={120} />
      </SaveForm>}
    </div></td></tr>}
  </>
}

function Charges({ clients, changed }) {
  const charges = useQuery('billing/charges')
  async function create(form) {
    await request('billing/charges', { method: 'POST', body: {
      clientId: Number(form.get('clientId')), description: form.get('description'), amount: Number(form.get('amount')),
    } })
    changed('Monthly charge rule saved.')
    charges.reload()
  }
  async function toggle(item) {
    await request(`billing/charges/${item.id}?active=${!item.active}`, { method: 'PATCH' })
    charges.reload()
  }
  return <section className="panel billing-panel"><div className="section-heading"><div><span className="section-kicker">Account setup</span><h2>Monthly charges</h2></div></div>
    <p>Enter approved recurring fees per client. These rates are used when the monthly invoice is generated.</p>
    <SaveForm submit={create} label="Add monthly charge">
      <label>Client<select name="clientId" required defaultValue=""><option value="">Choose client</option>{clients.map(client =>
        <option key={client.id} value={client.id}>{client.code} · {client.name}</option>)}</select></label>
      <Field name="description" label="Charge description" maxLength={200}/>
      <Field name="amount" label="Monthly amount (MAD)" type="number" min="0.01" step="0.01"/>
    </SaveForm>
    <Status query={charges}/>
    {charges.data && <div className="anomaly-table-wrap"><table><thead><tr><th>Client</th><th>Description</th><th>Amount</th><th>Status</th><th /></tr></thead>
      <tbody>{charges.data.map(item => <tr key={item.id}><td>#{item.clientId}</td><td>{item.description}</td><td>{item.amount} {item.currency}</td>
        <td>{item.active ? 'Active' : 'Paused'}</td><td><button className="secondary" onClick={() => toggle(item)}>{item.active ? 'Pause' : 'Resume'}</button></td></tr>)}</tbody></table></div>}
  </section>
}

function MonthlyGeneration({ changed }) {
  const [period, setPeriod] = useState(() => {
    const date = new Date(); date.setMonth(date.getMonth() - 1)
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}`
  })
  async function generate() {
    const result = await request(`billing/invoices/generate?period=${period}`, { method: 'POST', body: {} })
    changed(`Generated ${result.invoices} invoice(s) for ${period}.`)
  }
  return <section className="billing-generate panel"><div><span className="section-kicker">Monthly billing</span><h2>Generate invoice batch</h2>
    <p>Creates one invoice per client with warehouse activity, recurring charges or customs fees. A period can be generated only once.</p></div>
    <SaveForm submit={generate} label="Generate invoices"><label>Billing month<input type="month" required value={period} onChange={event => setPeriod(event.target.value)}/></label></SaveForm>
  </section>
}

function ReleaseStock({ id, done }) {
  const destinations = useQuery(`billing/customs-cases/${id}/destinations`)
  async function release(form) {
    await request(`billing/customs-cases/${id}/release?destination=${form.get('destination')}`, { method: 'POST' })
    done()
  }
  return <>
    <Status query={destinations} />
    {destinations.data?.length === 0 && <p>No empty reserve location available.</p>}
    {destinations.data?.length > 0 && <SaveForm submit={release} label="Release stock">
      <label>Reserve location<select name="destination" required defaultValue="">
        <option value="">Choose location</option>
        {destinations.data.map(row => <option key={row.id} value={row.id}>{row.code}</option>)}
      </select></label>
    </SaveForm>}
  </>
}

function CustomsCases({ clients, changed, role }) {
  const [client, setClient] = useState('')
  const stock = useQuery(client ? `billing/customs-stock?clientId=${client}` : null)
  const links = useQuery('billing/customs-links')
  function reload() {
    cases.reload()
    links.reload()
    stock.reload()
  }
  const cases = useQuery('billing/customs-cases?page=0&size=50')
  async function submit(form) {
    await request('billing/customs-cases', { method: 'POST', body: {
      id: crypto.randomUUID(), stockId: Number(form.get('stockId')), clientId: Number(form.get('clientId')), nomenclatureCode: form.get('nomenclatureCode'),
      originCountry: form.get('originCountry'), customsValueMad: Number(form.get('customsValueMad')),
    } })
    changed('Customs case stored. A failed customs quote will retry automatically.')
    reload()
  }
  return <section className="panel billing-panel"><div className="section-heading"><div><span className="section-kicker">Customs</span><h2>Customs cases</h2></div></div>
    <SaveForm submit={submit} label="Request customs quote">
      <label>Client<select name="clientId" required value={client} onChange={event => setClient(event.target.value)}><option value="">Choose client</option>{clients.map(client =>
        <option key={client.id} value={client.id}>{client.code} · {client.name}</option>)}</select></label>
      <label>Stock in customs<select key={client} required name="stockId" defaultValue="">
        <option value="">{stock.data?.length === 0 ? 'No stock on hold' : 'Choose lot'}</option>
        {stock.data?.map(row => <option key={row.id} value={row.id}>{row.lot} · {row.location} · {row.quantity} units</option>)}
      </select></label>
      <Field name="nomenclatureCode" label="Tariff code" minLength={6} maxLength={10} pattern="[0-9]{6,10}"/>
      <Field name="originCountry" label="Origin country (ISO alpha-2)" minLength={2} maxLength={2} pattern="[A-Za-z]{2}"/>
      <Field name="customsValueMad" label="Customs value (MAD)" type="number" min="0.01" step="0.01"/>
    </SaveForm>
    <Status query={cases}/><Status query={links}/>
    {client && <Status query={stock}/>}
    <button className="secondary" onClick={reload}>Refresh cases</button>
    {cases.data && <div className="anomaly-table-wrap"><table><thead><tr><th>Created</th><th>Client</th><th>Tariff / Origin</th><th>Value</th><th>Customs taxes</th><th>Status</th><th>Stock</th></tr></thead>
      <tbody>{cases.data.map(item => {
        const link = links.data?.find(row => row.caseId === item.id)
        return <tr key={item.id}><td>{new Date(item.createdAt).toLocaleString()}</td><td>#{item.clientId}</td>
        <td>{item.nomenclatureCode} / {item.originCountry}</td><td>{item.customsValueMad} MAD</td>
        <td>{item.totalTaxesMad == null ? '—' : `${item.totalTaxesMad} MAD`}</td><td>{item.status}{item.lastError && <small> · {item.lastError.includes('credit limit') ? 'Credit limit exceeded' : 'Retry pending'}</small>}</td>
        <td>{link && <>{link.lot} · {link.location}
          {link.destination ? <p>Released to {link.destination}</p> :
            item.status !== 'EN_ATTENTE_DOUANE' && role !== 'COMPTABLE' && <ReleaseStock id={item.id} done={reload}/>}
        </>}</td></tr>})}</tbody></table></div>}
  </section>
}

export default function Billing({ role }) {
  const [message, setMessage] = useState('')
  const clientOptions = useQuery(['COMPTABLE', 'ADMIN', 'TRANSITAIRE'].includes(role) ? 'billing/clients' : null)
  const invoices = useQuery(['CLIENT', 'COMPTABLE', 'ADMIN'].includes(role) ? 'billing/invoices?page=0&size=50' : null)
  const showAccounting = role === 'COMPTABLE' || role === 'ADMIN'
  const showCustoms = role === 'TRANSITAIRE' || role === 'COMPTABLE' || role === 'ADMIN'
  function changed(text) { setMessage(text); invoices.reload() }
  return <section className="billing-page">
    <div className="heading"><div><div className="eyebrow">Finance · F-22 / F-24</div><h1>{role === 'TRANSITAIRE' ? 'Customs clearance' : 'Billing & invoices'}</h1></div></div>
    {message && <p role="status">{message}</p>}
    {showAccounting && clientOptions.data && <>
      <Charges clients={clientOptions.data} changed={changed}/>
      <MonthlyGeneration changed={changed}/>
    </>}
    {showCustoms && clientOptions.data && <CustomsCases role={role} clients={clientOptions.data} changed={changed} />}
    {['CLIENT', 'COMPTABLE', 'ADMIN'].includes(role) && <section className="panel billing-panel"><div className="section-heading"><div><span className="section-kicker">Invoices</span><h2>{role === 'CLIENT' ? 'Your invoices' : 'Client invoices'}</h2></div>
      <button className="secondary" onClick={() => invoices.reload()}>Refresh</button></div>
      <Status query={invoices}/>
      {invoices.data && (invoices.data.length ? <div className="anomaly-table-wrap"><table><thead><tr><th>Period</th><th>Client</th><th>Total</th><th>Paid</th><th>Credits</th><th>Status</th><th /></tr></thead>
        <tbody>{invoices.data.map(invoice => <InvoiceRow key={invoice.id} invoice={invoice} role={role} refresh={() => invoices.reload()}/>)}</tbody></table></div> : <p>No invoices found.</p>)}
    </section>}
  </section>
}
