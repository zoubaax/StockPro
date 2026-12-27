import { useQuery } from './catalog/api'
import { Status } from './catalog/Controls'

const width = 760
const height = 324
const plot = { left: 66, right: 22, top: 20, bottom: 48 }
const innerWidth = width - plot.left - plot.right
const innerHeight = height - plot.top - plot.bottom

function axisMaximum(value) {
  if (value <= 0) return 4
  const rough = value / 4
  const magnitude = 10 ** Math.floor(Math.log10(rough))
  const factor = rough / magnitude
  const step = factor <= 1 ? 1 : factor <= 2 ? 2 : factor <= 5 ? 5 : 10
  return step * magnitude * 4
}

function xAt(index, length) {
  return plot.left + index * innerWidth / Math.max(1, length - 1)
}

function yAt(value, maximum) {
  return plot.top + innerHeight - value / maximum * innerHeight
}

function seriesPath(points, key, maximum) {
  return points.map((point, index) => `${index ? 'L' : 'M'}${xAt(index, points.length).toFixed(1)},${yAt(point[key], maximum).toFixed(1)}`).join(' ')
}

function hourLabel(value) {
  return new Date(value).toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' })
}

function dayLabel(value) {
  return new Date(`${value}T12:00:00`).toLocaleDateString([], { month: 'short', day: 'numeric' })
}

function countLabel(value) {
  return new Intl.NumberFormat().format(value)
}

function ChartCard({ points, title, subtitle, unit, refresh, daily = false }) {
  const maximum = axisMaximum(Math.max(0, ...points.flatMap(point => [point.current, point.previous])))
  const ticks = Array.from({ length: 5 }, (_, index) => maximum * index / 4)
  const xTicks = (daily ? [0, 2, 4, 6, 8, 10, 13] : [0, 4, 8, 12, 16, 20, 23]).filter(index => index < points.length)
  const formatLabel = point => daily ? dayLabel(point.date) : hourLabel(point.at)
  const period = daily ? '14 days' : '24 hours'
  return <section className="panel activity-chart">
    <div className="chart-heading">
      <div><span className="section-kicker">Activity</span><h2>{title}</h2><p>{subtitle}</p></div>
      <button className="chart-refresh" onClick={refresh} aria-label={`Refresh ${title}`}>↻</button>
    </div>
    <div className="chart-legend">
      <span><i className="legend-current" />Current {period}</span>
      <span><i className="legend-previous" />Previous {period}</span>
    </div>
    <div className="chart-viewport">
      <svg className="activity-chart-svg" viewBox={`0 0 ${width} ${height}`} role="img"
        aria-label={`${title}, ${daily ? 'daily' : 'hourly'} values compared with the prior ${period}`}>
        <title>{title}</title>
        <desc>Solid blue shows current values. Dotted gray shows the previous period.</desc>
        {ticks.map((tick, index) => {
          const y = yAt(tick, maximum)
          return <g key={index}>
            <line x1={plot.left} x2={width - plot.right} y1={y} y2={y} className="chart-gridline" />
            <text x={plot.left - 11} y={y + 4} textAnchor="end" className="chart-axis-label">{countLabel(Math.round(tick))}</text>
          </g>
        })}
        <rect x={plot.left} y={plot.top} width={innerWidth} height={innerHeight} rx="7" className="chart-frame" />
        <text x="17" y={plot.top + innerHeight / 2} textAnchor="middle"
          transform={`rotate(-90 17 ${plot.top + innerHeight / 2})`} className="chart-axis-title">{unit}</text>
        {points.length > 1 && <>
          <path d={seriesPath(points, 'previous', maximum)} className="chart-line chart-line-previous" />
          <path d={seriesPath(points, 'current', maximum)} className="chart-line chart-line-current" />
          {points.map((point, index) => <g key={point.at}>
            <circle cx={xAt(index, points.length)} cy={yAt(point.current, maximum)} r="3.2" className="chart-point-current">
            <title>{formatLabel(point)}: {point.current} {unit.toLowerCase()}</title>
            </circle>
            <circle cx={xAt(index, points.length)} cy={yAt(point.previous, maximum)} r="2.5" className="chart-point-previous">
            <title>Previous period, {formatLabel(point)}: {point.previous} {unit.toLowerCase()}</title>
            </circle>
          </g>)}
        </>}
        {xTicks.map(index => <text key={index} x={xAt(index, points.length)} y={height - 13}
          textAnchor="middle" className="chart-axis-label">{formatLabel(points[index])}</text>)}
      </svg>
    </div>
  </section>
}

export default function DashboardChart({ role }) {
  const buyer = role === 'ACHETEUR'
  const query = useQuery(buyer ? 'procurement/purchase-orders/activity' : 'me/dashboard/activity')
  if (query.error) return <section className="panel activity-chart"><Status query={query} /></section>
  if (!query.data) return <section className="panel activity-chart activity-loading"><Status query={query} /></section>
  if (buyer) return <div className="dashboard-charts single-chart">
    <ChartCard points={query.data.purchases} title="Purchase orders · last 14 days"
      subtitle="Daily orders compared with the previous 14-day period" unit="Orders" refresh={query.reload} daily />
  </div>
  return <div className="dashboard-charts">
    <ChartCard points={query.data.orders} title="Outbound orders · last 24 hours"
      subtitle="Hourly order volume compared with the previous period" unit="Orders" refresh={query.reload} />
    <ChartCard points={query.data.movements} title="Stock movement · last 24 hours"
      subtitle="Units moved compared with the previous 24-hour period" unit="Units moved" refresh={query.reload} />
  </div>
}
