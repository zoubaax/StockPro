import { useState } from 'react'
import { request, useQuery } from '../catalog/api'
import { SaveForm, Status } from '../catalog/Controls'
import './anomalies.css'

function ThresholdEditor({ zones, thresholds, changed }) {
  const [zoneId, setZoneId] = useState('')
  const current = thresholds.find(item => String(item.zoneId) === zoneId)
  async function save(form) {
    await request(`inventory/cold-zones/${zoneId}/threshold`, { method: 'PUT', body: {
      minimumCelsius: Number(form.get('minimumCelsius')), maximumCelsius: Number(form.get('maximumCelsius')),
    } })
    changed('Cold-zone limits saved.')
  }
  return <section className="panel"><div className="section-heading"><div><span className="section-kicker">Cold storage</span><h2>Temperature limits</h2></div></div>
    <p>Set the allowed temperature range for each zone containing cold storage locations.</p>
    {!zones.length ? <p>No cold zones are available in your warehouse scope.</p> : <>
      <label>Cold zone<select value={zoneId} onChange={event => setZoneId(event.target.value)}>
        <option value="">Choose zone</option>{zones.map(zone => <option key={zone.id} value={zone.id}>{zone.warehouseCode} · {zone.code}</option>)}
      </select></label>
      {zoneId && <SaveForm key={`${zoneId}-${current?.updatedAt ?? ''}`} submit={save} label="Save limits">
        <label>Minimum (°C)<input name="minimumCelsius" type="number" step="0.1" min="-100" max="100" required defaultValue={current?.minimumCelsius ?? ''} /></label>
        <label>Maximum (°C)<input name="maximumCelsius" type="number" step="0.1" min="-100" max="100" required defaultValue={current?.maximumCelsius ?? ''} /></label>
        {current && <small>Last updated {new Date(current.updatedAt).toLocaleString()}</small>}
      </SaveForm>}
    </>}
  </section>
}

function TemperatureEntry({ zones, thresholds, changed }) {
  const [zoneId, setZoneId] = useState('')
  const configured = thresholds.some(item => String(item.zoneId) === zoneId)
  async function submit(form) {
    await request('inventory/temperatures', { method: 'POST', body: {
      eventId: crypto.randomUUID(), zoneId: Number(zoneId), temperatureCelsius: Number(form.get('temperatureCelsius')),
      observedAt: new Date().toISOString(),
    } })
    changed('Temperature reading recorded.')
  }
  return <section className="panel"><div className="section-heading"><div><span className="section-kicker">Temperature intake</span><h2>Record a reading</h2></div></div>
    <p>Out-of-range readings create an alert immediately.</p>
    <label>Cold zone<select value={zoneId} onChange={event => setZoneId(event.target.value)}>
      <option value="">Choose zone</option>{zones.map(zone => <option key={zone.id} value={zone.id}>{zone.warehouseCode} · {zone.code}</option>)}
    </select></label>
    {zoneId && (configured ? <SaveForm key={zoneId} submit={submit} label="Record reading">
      <label>Temperature (°C)<input name="temperatureCelsius" type="number" step="0.1" min="-100" max="100" required /></label>
    </SaveForm> : <p role="status">Set temperature limits for this zone before recording readings.</p>)}
  </section>
}

export default function InventoryAlerts({ role }) {
  const [message, setMessage] = useState('')
  const zones = useQuery('inventory/cold-zones')
  const thresholds = useQuery('inventory/cold-zones/thresholds')
  const alerts = useQuery('inventory/alerts?page=0&size=50')
  function changed(text) {
    setMessage(text)
    thresholds.reload()
    alerts.reload()
  }
  const zoneRows = zones.data ?? []
  const thresholdRows = thresholds.data ?? []
  return <section className="anomaly-review">
    <div className="heading"><div><div className="eyebrow">Inventory · F-21</div><h1>Inventory alerts</h1></div>
      <button className="secondary" onClick={() => alerts.reload()}>Refresh alerts</button></div>
    <p>Review critical cycle-count variances and cold-zone temperature breaches in your warehouse scope.</p>
    {message && <p role="status">{message}</p>}
    <Status query={zones} /><Status query={thresholds} /><Status query={alerts} />
    {role !== 'PREPARATEUR' && zones.data && thresholds.data && <ThresholdEditor zones={zoneRows} thresholds={thresholdRows} changed={changed} />}
    {zones.data && thresholds.data && <TemperatureEntry zones={zoneRows} thresholds={thresholdRows} changed={changed} />}
    {alerts.data && <section className="panel"><div className="section-heading"><div><span className="section-kicker">Latest 50</span><h2>Alert history</h2></div></div>
      {alerts.data.length ? <div className="anomaly-table-wrap"><table><thead><tr><th>Detected</th><th>Alert</th><th>Warehouse</th><th>Zone</th><th>Source</th></tr></thead>
        <tbody>{alerts.data.map(alert => <tr key={alert.id}><td>{new Date(alert.createdAt).toLocaleString()}</td>
          <td><span className={`anomaly-badge ${alert.alertType === 'CRITICAL_VARIANCE' ? 'rejetee' : 'en_verification'}`}>
            {alert.alertType === 'CRITICAL_VARIANCE' ? 'Critical variance' : 'Cold-zone temperature'}</span><br />{alert.summary}</td>
          <td>#{alert.warehouseId}</td><td>{alert.zoneId ? `Zone #${alert.zoneId}` : '—'}</td>
          <td>{new Date(alert.observedAt).toLocaleString()}</td></tr>)}</tbody></table></div> : <p>No alerts have been recorded.</p>}
    </section>}
  </section>
}
