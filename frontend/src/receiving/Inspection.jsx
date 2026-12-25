import { useState } from 'react'
import { request } from '../catalog/api'
import { SaveForm } from '../catalog/Controls'

export function PlacementList({ lines, placements }) {
  if (!placements.length) return <p>No accepted units. Stock will remain unchanged.</p>
  return <ul>{placements.map(p => <li key={p.lineId + '-' + p.locationId}>
    {lines.find(line => line.id === p.lineId)?.lot} · {p.quantity} units → {p.path}
  </li>)}</ul>
}

export default function Inspection({ receipt, done }) {
  const [checks, setChecks] = useState(() => receipt.lines.map(line => ({
    lineId: line.id, received: '', rejected: '', reason: '',
  })))
  const [plan, setPlan] = useState(null)
  function update(index, field, value) {
    setChecks(previous => previous.map((check, i) => i === index ? { ...check, [field]: value } : check))
    setPlan(null)
  }
  async function submit() {
    const body = { checks: checks.map(check => ({
      ...check, received: Number(check.received), rejected: Number(check.rejected), reason: check.reason.trim(),
    })) }
    const path = 'receptions/' + receipt.id
    if (plan === null) {
      setPlan(await request(path + '/suggestions', { method: 'POST', body }))
      return
    }
    try {
      const result = await request(path + '/confirm', { method: 'POST', body: { ...body, placements: plan } })
      done(result)
    } catch (error) {
      setPlan(null)
      throw error
    }
  }
  return <SaveForm label={plan === null ? 'Review putaway' : 'Confirm receipt'} submit={submit}>
    <p>{receipt.warehouse} · {receipt.client}</p>
    {receipt.lines.map((line, index) => {
      const check = checks[index]
      const counted = check.received !== '' && check.rejected !== ''
      const variance = Number(check.received) - line.expected
      const accepted = Number(check.received) - Number(check.rejected)
      return <fieldset key={line.id}>
        <legend>{line.article} · Lot {line.lot}</legend>
        <small className="wide">Expected {line.expected} · {line.storage}{line.expiry && ' · Expires ' + line.expiry}</small>
        <label>Received units<input required type="number" min="0" max="2147483647"
          value={check.received} onChange={e => update(index, 'received', e.target.value)} /></label>
        <label>Rejected on inspection<input required type="number" min="0" max={check.received}
          value={check.rejected} onChange={e => update(index, 'rejected', e.target.value)} /></label>
        {counted && <strong className="wide">Accepted {accepted} · Variance {variance > 0 ? '+' : ''}{variance}</strong>}
        <label className="wide">Inspection notes
          <input required={variance !== 0 || Number(check.rejected) > 0} maxLength={500}
            placeholder="Required for discrepancies or rejections" value={check.reason}
            onChange={e => update(index, 'reason', e.target.value)} />
        </label>
      </fieldset>
    })}
    {plan !== null && <div className="proposal wide" role="status">
      <h2>Proposed putaway</h2>
      <PlacementList lines={receipt.lines} placements={plan} />
      <small>Confirmation closes this receipt and posts only accepted units.</small>
    </div>}
  </SaveForm>
}
