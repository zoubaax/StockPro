function Carton({ x, y, scale = 1, orange = false }) {
  return <g transform={`translate(${x} ${y}) scale(${scale})`}>
    <path d="M0 0 40 -20V-59L0 -39Z" fill={orange ? '#df572b' : '#c59963'}/>
    <path d="M0 0 -37 -18V-57L0 -39Z" fill={orange ? '#ff8549' : '#f5ce91'}/>
    <path d="M0 -39 -37 -57 3 -77 40 -59Z" fill={orange ? '#ffb475' : '#ffe3af'}/>
    <path d="M-22 -36V-50L18 -70 26 -66 -14 -46V-32Z" fill="#fff1ca" opacity=".8"/>
    <path d="M6 -20 21 -27V-15L6 -8Z" fill="#fffcf0"/>
    <path d="M9 -13V-18M12 -15V-20M16 -17V-22" stroke="#375853" strokeWidth="1.6"/>
  </g>
}

function Rack() {
  return <g>
    {[0, 1, 2, 3].map(i => <path key={i} d={`M${60 + i * 74} ${256 - i * 37}v-150l7 -3v150Z`} fill="#3e665d"/>)}
    {[0, 1, 2].map(level => <g key={level} transform={`translate(0 ${-50 * level})`}>
      <path d="M59 250 292 134 341 158 108 275Z" fill="#93b4a6"/>
      <path d="M59 250 108 275V283L59 258Z" fill="#517c72"/>
      <path d="M108 275 341 158V166L108 283Z" fill="#fb723b"/>
      {[0,1,2,3,4,5].map(i => <Carton key={i} x={114+i*37} y={266-i*18.5}
        scale={0.84} orange={(i+level*2)%5 === 1} />)}
    </g>)}
    {[0,1,2,3].map(i => <g key={i} transform={`translate(${108+i*75} ${283-i*37.5})`}>
      <path d="M0 0V-151L8 -155V-4Z" fill="#153f39"/>
      <path d="M0 0 -6 -3V-154L0 -151Z" fill="#548276"/>
      <path d="M-6 -154 2 -158 8 -155 0 -151Z" fill="#a2beb0"/>
    </g>)}
  </g>
}

function Forklift() {
  return <g transform="translate(343 350)">
    <path d="M-83 -25 42 34 190 -40 65 -98Z" fill="#447a68" opacity=".16"/>
    <path d="M61 -32 136 -69 141 -66 67 -28ZM36 -46 111 -83 116 -80 42 -42Z" fill="#173f39"/>
    <path d="M-42 -18 14 -46 67 -21 11 8Z" fill="#143c36"/>
    <path d="M-48 -35 5 -61 65 -32 13 -5Z" fill="#648e7e"/>
    <path d="M-46 -42V-92L-5 -112 44 -88V-38L10 -19Z" fill="#c5e9dc" opacity=".65"/>
    <path d="M-43 -34V-93M10 -11V-67M46 -31V-85M-6 -49V-108" stroke="#204941" strokeWidth="6"/>
    <path d="M-49 -95 -5 -117 50 -90 7 -68Z" fill="#436e63"/>
    <path d="M-49 -95 7 -68V-61L-49 -88ZM7 -68 50 -90V-83L7 -61Z" fill="#163c36"/>
    <path d="M-19 -53 2 -43 21 -53V-44L2 -33 -19 -43Z" fill="#40655d"/>
    <path d="M-19 -53V-70L2 -60V-43Z" fill="#193e36"/>
    <path d="M-63 -36 -42 -47 20 -17 -1 -6Z" fill="#ffab65"/>
    <path d="M-63 -36 -1 -6V20L-63 -10Z" fill="#ff7c39"/>
    <path d="M-1 -6 65 -39V-13L-1 20Z" fill="#de5222"/>
    <path d="M-54 -24 -40 -17M-24 -9 -9 -2" stroke="#ffe3a5" strokeWidth="4"/>
    {[7,52].map(x => <g key={x} transform={`translate(${x} ${15-x/2}) skewY(-25)`}>
      <circle r="13" fill="#112f2e"/><circle r="6" fill="#8eaba1"/><circle r="3" fill="#37594d"/>
    </g>)}
    <path d="M30 -49V-136L68 -117V-25M30 -115 68 -96M30 -74 68 -55" stroke="#183d37" fill="none" strokeWidth="7"/>
    <path d="M-23 -106V-115" stroke="#ff722f" strokeWidth="8"/>
    <Carton x={104} y={-52} scale={1.25}/>
  </g>
}

export default function Depot() {
  return <svg className="depot" viewBox="0 -30 600 485" aria-hidden="true">
    <path d="M12 261 308 113 588 253V266L292 414 12 274Z" fill="#a4c5b5"/>
    <path d="M12 261 308 113 588 253 292 401Z" fill="#d0e5d9"/>
    <path d="M292 401 588 253V266L292 414Z" fill="#7eaa99"/>
    <path d="M118 303 394 165M165 325 440 188M314 374 560 251" stroke="#fffef4" strokeWidth="3" strokeDasharray="15 9"/>
    <Rack/>
    <Carton x={409} y={206} scale={0.95}/>
    <Carton x={449} y={226} scale={0.95} orange/>
    <Carton x={410} y={166} scale={0.95}/>
    <Carton x={184} y={343}/>
    <Carton x={227} y={364} orange/>
    <Carton x={184} y={301}/>
    <Forklift/>
  </svg>
}
