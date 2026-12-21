// Offline OSM import, no user location sent to the map data supplier.
const fs = require("node:fs")
const parse = require("osm-pbf-parser")
const [input,output] = process.argv.slice(2)
const approved = new Set(fs.readFileSync(require("node:path").join(__dirname,"dealer-reviewed-ids.txt"),"utf8").trim().split(/\s+/))
const found=[], ways=[], required=new Map()
function identify(t) {
  const name=(t.name || t["name:en"] || "").trim()
  if (!name || !(t.shop || t.office || t.craft || t.building==="retail" || t.landuse==="plant_nursery" || /nursery|tractor[s ]|kr[ui]shi (seva|kendra)|irrigation|fertili[sz]er|कृष[िी] सेवा/i.test(name))) return
  if (/^(kindergarten|school|college|hospital)$/.test(t.amenity) ||
      /colony|township|canal|tank|stadium|parking|irrigation project|contractor|infotech|convent|turtle|tutorials|school|university|college|track|garden$|farm house|udyan|athletic ground|garden park|consultancy|finance|temple|society|hospital|government|department|preschool|kindergarten|pre.primary|playgroup|बालवाडी|day care|children|animal feed|grocery|tractor repair/i.test(name)) return
  if (/^(supermarket|convenience|greengrocer|farm|butcher|bakery|clothes|pharmacy|beauty|car_repair|tyres|dairy|mall|food|florist)$/.test(t.shop)) return
  const s = [t.shop,t.agrarian,t.craft,name].join(" ").replaceAll("_"," ")
  const categories=[]
  if (/\bseeds?\b|बियाण|बीज/i.test(s)) categories.push("seed")
  if (/fertili[sz]|खत भांडार|खते|खाद भंडार/i.test(s)) categories.push("fertilizer")
  if (/pesticid|insecticid|agro.?chemical|कीटकनाश|कीटनाश/i.test(s)) categories.push("pesticide")
  if (/(farm|agri\w*) (equipment|implement|tools|engines)|कृषी अवजार/i.test(s)) categories.push("equipment")
  if (/tractor|agricultural machinery|farm machinery|ट्रॅक्टर|ट्रैक्टर/i.test(s)) categories.push("tractor")
  if (/irrigation|ठिबक|सिंचन/i.test(s)) categories.push("irrigation")
  if (/nurser(y|ies)|nursary|rop[a]?vatika|garden centre|रोपवाटिका|नर्सरी/i.test(s)) categories.push("nursery")
  if (/\bagrarian\b|agri(cultur\w*)? (service|input|suppl)|kr[ui]sh[iy] (seva|sewa|kendra)|agro (seva|service|centre|center|agency|agencies|input)|कृष[िी] (सेवा|केंद्र|भंडार)/i.test(s)) categories.push("service")
  if(!categories.length || /^(nursery|green garden|garden|yadav|bharat|badiya farm|b r rathi|baraamati|historic dhanya kothar|marine magic|chondhe park|budhbazar|j.v.banna home)$/i.test(name)) return
  return {name,categories,address:t["addr:full"]||[...new Set(["housenumber","street","place","suburb","village","city","district","state","postcode"].map(k=>t["addr:"+k]).filter(Boolean))].join(", "),
    phone:t["contact:phone"]||t.phone||t["contact:mobile"]||t.mobile||"",hours:t.opening_hours||""}
}
function scan(visit,done) {
  fs.createReadStream(input).on("error",e=>{throw e}).pipe(parse()).on("data",batch=>batch.forEach(visit)).on("end",done)
}
function add(d,lat,lon){
  found.push({...d,lat:+lat.toFixed(7),lon:+lon.toFixed(7)})
}
scan(o=>{
  if(o.type==="relation" || !o.tags)return
  const data=identify(o.tags)
  if(!data)return
  data.id="osm:"+o.type+":"+o.id
  if(o.type==="node")add(data,o.lat,o.lon)
  else if(o.type==="way" && o.refs.length){
    const refs=[...new Set(o.refs)]
    refs.forEach(id=>required.set(id,null))
    ways.push({data,refs})
  }
},()=>{
  console.log(found.length,"nodes",ways.length,"ways")
  scan(o=>{
    if(o.type==="node" && required.has(o.id))required.set(o.id,[o.lat,o.lon])
  },()=>{
    for(const {data,refs} of ways){
      const points=refs.map(id=>required.get(id))
      if(points.some(p=>!p))continue
      const avg=i=>points.reduce((sum,p)=>sum+p[i],0)/points.length
      add(data,avg(0),avg(1))
    }
    // New matches require review before they can enter the public directory.
    fs.writeFileSync(output+".candidates",JSON.stringify(found.filter(d=>!approved.has(d.id)),null,2))
    const ready = found.filter(d=>approved.has(d.id))
    fs.writeFileSync(output,JSON.stringify(ready))
    // Produce a reviewable SQL import. Only OSM IDs are eligible, never mark them verified.
    const payload=Buffer.from(JSON.stringify(ready)).toString('base64')
    fs.writeFileSync(output+".sql",`insert into public.dealer_directory(id,name,categories,address,phone,hours,lat,lon)
select id,name,categories,address,phone,hours,lat,lon from
jsonb_to_recordset(convert_from(decode('${payload}', 'base64'),'UTF8')::jsonb)
as p(id text,name text,categories text[],address text,phone text,hours text,lat float8,lon float8)
where id like 'osm:%'
on conflict(id) do update set name=excluded.name,categories=excluded.categories,
address=excluded.address,phone=excluded.phone,hours=excluded.hours,lat=excluded.lat,lon=excluded.lon,updated_at=now();\n`)
    console.log(ready.length, "reviewed")
    console.log(found.length,"OpenStreetMap listings")
  })
})
