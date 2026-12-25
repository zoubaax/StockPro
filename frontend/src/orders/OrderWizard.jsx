import { useState } from 'react'
import { request, useQuery } from '../catalog/api'
import { Pager, Status } from '../catalog/Controls'
import OrderDetails from './OrderDetails'

const steps = ['Client', 'Articles', 'Quantities', 'Address', 'Carrier', 'Review']
const fields = [
  ['destinataire', 'Recipient', 120], ['rue', 'Street address', 200],
  ['ville', 'City', 100], ['codePostal', 'Postal code', 20], ['pays', 'Country', 80],
]

function ProductPicker({ items, change }) {
  const [term, setTerm] = useState('')
  const [page, setPage] = useState(0)
  const query = useQuery('orders/products?' + new URLSearchParams({ q: term, page }))
  return <>
    <label>Find articles by reference or name
      <input type="search" value={term} onChange={e => { setTerm(e.target.value); setPage(0) }} />
    </label>
    <Status query={query} />
    {query.data?.items.length === 0 && <p>No matching active articles.</p>}
    {query.data?.items.map(product => {
      const selected = items.some(i => i.id === product.id)
      return <label className="order-line" key={product.id}>
        <span>{product.reference} · {product.designation}</span>
        <input type="checkbox" checked={selected} onChange={() => change(selected
          ? items.filter(i => i.id !== product.id) : [...items, { ...product, quantity: '1' }])} />
      </label>
    })}
    <Pager page={page} more={query.data?.more} change={setPage} />
    <small>{items.length} of 50 articles selected</small>
  </>
}

function post(path, body) {
  return request(path, { method: 'POST', body })
}

export default function OrderWizard({ done, close }) {
  const context = useQuery('orders/context')
  const [step, setStep] = useState(0)
  const [warehouse, setWarehouse] = useState('')
  const [items, setItems] = useState([])
  const [address, setAddress] = useState({})
  const [carrier, setCarrier] = useState('')
  const [token, setToken] = useState('')
  const [review, setReview] = useState(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  async function cancel() {
    if (!token) return close()
    setBusy(true)
    try { await post('orders/discard', { token }) }
    catch (e) { setError(e.message); setToken(''); return }
    finally { setBusy(false) }
    close()
  }

  async function next(event) {
    event.preventDefault()
    setError('')
    setBusy(true)
    try {
      if (step === 2) {
        const basket = await post('orders/selection', {
          warehouseId: Number(warehouse),
          items: items.map(i => ({ articleId: i.id, quantity: Number(i.quantity) })),
        })
        setToken(basket.token)
      }
      if (step === 4) {
        const summary = await post('orders/review', { token, address, carrier })
        setReview(summary)
        setToken(summary.basket.token)
      }
      if (step === 5) return done(await post('orders', { token }))
      setStep(step + 1)
    } catch (e) { setError(e.message) }
    finally { setBusy(false) }
  }

  return <section className="orders">
    <div className="heading"><h1>New outbound order</h1>
      <button disabled={busy} onClick={cancel}>Cancel</button>
    </div>
    <Status query={context} />
    {context.data && <form className="panel order-wizard" onSubmit={next}>
      <ol>{steps.map((name, i) => <li key={name} aria-current={step === i ? 'step' : undefined}>
        {i + 1}. {name}
      </li>)}</ol>
      <fieldset disabled={busy} key={step}>
        {step === 0 && <>
          <label>Client<input readOnly value={context.data.client} /></label>
          <label>Fulfillment warehouse<select required value={warehouse} onChange={e => setWarehouse(e.target.value)}>
            <option value="">Select warehouse</option>
            {context.data.warehouses.map(w => <option key={w.id} value={w.id}>{w.name}</option>)}
          </select></label>
        </>}
        {step === 1 && <ProductPicker items={items} change={setItems} />}
        {step === 2 && items.map(item => <label className="order-line" key={item.id}>
          <span>{item.reference} · {item.designation}</span>
          <input type="number" required min="1" max="2147483647" value={item.quantity}
            onChange={e => setItems(items.map(i => i.id === item.id ? { ...i, quantity: e.target.value } : i))} />
        </label>)}
        {step === 3 && fields.map(([name, label, max]) => <label key={name}>{label}
          <input required maxLength={max} pattern=".*\S.*" value={address[name] ?? ''}
            onChange={e => setAddress({ ...address, [name]: e.target.value })} />
        </label>)}
        {step === 4 && <label>Carrier name<input required maxLength={120} pattern=".*\S.*" value={carrier}
          onChange={e => setCarrier(e.target.value)} /></label>}
        {step === 5 && <>
          <h2>{context.data.client}</h2>
          <OrderDetails {...review.basket} address={review.address} carrier={review.carrier} />
          <p>After submission, select Reserve stock and validate within 24 hours of reservation.</p>
        </>}
      </fieldset>
      {error && <p role="alert">{error}</p>}
      <div className="order-actions">
        {step > 0 && <button type="button" disabled={busy} onClick={() => { setStep(step - 1); setError('') }}>← Back</button>}
        <button className="action" disabled={busy || (step === 1 && (!items.length || items.length > 50))}>
          {busy ? 'Saving…' : step === 5 ? 'Submit order' : 'Continue →'}
        </button>
      </div>
    </form>}
  </section>
}
