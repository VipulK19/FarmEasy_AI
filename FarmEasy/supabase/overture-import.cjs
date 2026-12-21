// Run with Node 20+ on the regional JSON export described in DEALER_LOCATOR.md.
const fs = require('node:fs')
const rows = []
const confidence = new Map()
for (const p of JSON.parse(fs.readFileSync(process.argv[2], 'utf8'))) {
  const a = p.addresses?.find(x => x.region === 'IN-MH')
  if (!a || !(p.confidence >= .4) || /closed/i.test(p.operating_status)) continue
  if (!p.sources.every(s => s.license === 'CDLA-Permissive-2.0') ||
      !p.sources.some(s => s.dataset === 'meta')) continue
  const name = p.name.trim()
  if (/infotech|interiors|project|petrochemical|sanskar|garage|play group|daycare|salon|auto seed|school|kids|preschool|playgroup|kindergarten|child|hospital|academy|pre[- ]?primary|contractor|transport|landscape design|fish|baby|college|foundation|research|association|institute|education|university|consultancy|farming|pumpkin|truck|wedding|restaurant|day care|english medium|poultry|dairy|aquarium|hospital/i.test(name) ||
      /education|school|family_service|learning|government|event|child|medical|religious|real_estate|hospital|transportation|restaurant/i.test(p.basic_category)) continue
  const categories = []
  if (/\bseeds?\b|बियाणे|बीज भंडार/i.test(name)) categories.push('seed')
  if (/fertili[sz]ers?|खत भंडार/i.test(name)) categories.push('fertilizer')
  if (/pesticides?|insecticides?|कीटकनाशक/i.test(name)) categories.push('pesticide')
  if (/power tiller|agro? (equipment|machin|engineer|tools)|farm (machin|equipment|tools)|agricultur(al|e) (equip|machin|tools|implement)|कृषी अवजारे/i.test(name)) categories.push('equipment')
  if (/\btractors?\b|ट्रॅक्टर/i.test(name)) categories.push('tractor')
  if (/irrigation|drip system|ठिबक|सिंचन/i.test(name)) categories.push('irrigation')
  if (/nurser(y|ies)|रोपवाटिका|नर्सरी/i.test(name)) categories.push('nursery')
  if (/(kr[ui]shi|krushi|krishi|कृषी|कृषि|कृशी)\s*(se[wv]a|udyog|kendra|सेवा|उद्योग|केंद्र)|agro (traders|agencies|services|centre|center|sales|inputs)|agri (inputs|services|solutions)/i.test(name)) categories.push('service')
  if (!categories.length) continue
  const phone = p.phones?.find(n => /^\+91[1-9]\d{9}$/.test(n)) || ''
  const page = p.socials?.find(s => /^https:\/\/www\.facebook\.com\/\d+\/?$/.test(s)) || null
  if (!phone && !page && !a.freeform) continue
  // Same shop and number across nearby pages. Retain separate branches.
  const key = s => s.toLowerCase().replace(/[^\p{L}\p{M}\d]/gu,'')
  if (rows.some(r => phone && r.phone === phone && key(r.name) === key(name) &&
      Math.hypot(r.lat-p.lat, r.lon-p.lon) < .025)) continue
  confidence.set('overture:'+p.id,p.confidence)
  rows.push({id:'overture:'+p.id,name,categories,lat:p.lat,lon:p.lon,
    address:[a.freeform,a.locality,a.postcode].filter(Boolean).join(', '),phone,page})
}

// Repeated public pages sometimes point to a city centre instead of the shop.
const unique = new Map()
for (const row of rows) {
  const key = row.phone && row.address.length>12 ? JSON.stringify([row.name,row.phone,row.address]) : row.id
  const prev = unique.get(key)
  if (!prev || confidence.get(row.id)>confidence.get(prev.id)) unique.set(key,row)
}
const records = Array.from(unique.values())
fs.writeFileSync(process.argv[3], JSON.stringify(records))
const data = Buffer.from(JSON.stringify(records)).toString('base64')
fs.writeFileSync(process.argv[3]+'.sql',`insert into public.dealer_directory(id,name,categories,lat,lon,address,phone,business_page)
select id,name,categories,lat,lon,address,phone,page from jsonb_to_recordset(convert_from(decode('${data}','base64'),'UTF8')::jsonb)
as p(id text,name text,categories text[],lat float8,lon float8,address text,phone text,page text)
on conflict(id) do update set name=excluded.name,categories=excluded.categories,lat=excluded.lat,
lon=excluded.lon,address=excluded.address,phone=excluded.phone,business_page=excluded.business_page,updated_at=now();`)
console.log(records.length,records.filter(p=>p.phone).length)
