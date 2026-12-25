import { Field, SaveForm } from '../catalog/Controls'
import { request } from '../catalog/api'

const timeZone = 'Africa/Casablanca'
export const today = () => new Date().toLocaleDateString('sv-SE', { timeZone })
const time = instant => new Date(instant).toLocaleString('en-GB', { timeZone, dateStyle: 'medium', timeStyle: 'short' })

export function DockSummary({ receipt }) {
  const slot = receipt.slot
  if (!slot) return null
  const reminder = slot.sentAt ? 'Reminder sent ' + time(slot.sentAt)
    : receipt.completedAt || Date.parse(slot.startsAt) <= Date.now() ? 'No reminder sent'
    : Date.parse(slot.reminderAt) <= Date.now() ? 'Reminder pending'
    : 'Reminder scheduled for ' + time(slot.reminderAt)
  return <div className="dock-summary">
    <strong>Dock {slot.dock}</strong>
    <span>{slot.from} – {slot.to} · Casablanca</span>
    <span>{slot.carrier}</span>
    {slot.email && <small>{reminder} · {slot.email}</small>}
  </div>
}

export function DockForm({ receipt, done, remove }) {
  const { slot, version } = receipt
  const endpoint = 'receptions/' + receipt.id + '/dock'
  async function submit(data) {
    const body = { ...Object.fromEntries(data), version }
    await request(endpoint, { method: 'PUT', body })
    done(receipt.reference + ' booked for ' + body.day + ' at ' + body.from + '.', body.day)
  }
  if (remove) return <SaveForm label="Remove booking" submit={async () => {
    await request(endpoint + '?version=' + version, { method: 'DELETE' })
    done('Booking removed. The arrival notice remains open.')
  }}>
    <p className="wide">Free dock {slot.dock} for {receipt.reference}? This stops any pending reminder.</p>
  </SaveForm>
  return <SaveForm label="Save booking" submit={submit}>
    <p className="wide">{receipt.warehouse} · {receipt.reference} · Casablanca time</p>
    <Field label="Dock code" name="dock" value={slot?.dock} maxLength={24}
      pattern="[A-Za-z0-9_\-]{1,24}" placeholder="A-01" />
    <Field label="Arrival date" type="date" name="day" min={today()}
      value={receipt.due < today() ? today() : receipt.due} />
    <Field label="Start" type="time" name="from" value={slot?.from} />
    <Field label="End" type="time" name="to" value={slot?.to} />
    <Field label="Carrier" name="carrier" value={slot?.carrier} maxLength={120} />
    <Field label="Carrier email" type="email" name="email" value={slot?.email} maxLength={254} />
    <small className="wide">A reminder is scheduled one hour before arrival. For shorter notice, it is sent on the next minute check before arrival.</small>
  </SaveForm>
}
