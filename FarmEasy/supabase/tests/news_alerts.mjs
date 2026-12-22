import {readFileSync} from 'node:fs'
import {stripTypeScriptTypes} from 'node:module'
import {test} from 'node:test'
import assert from 'node:assert/strict'

const code = readFileSync(new URL('../functions/farm-alerts/index.ts',import.meta.url),'utf8')
  .replace(/^import .*$/gm,'')
  .replace(/async function accessToken[\s\S]*?type Device=/,'async function accessToken(){return "fixture"}\ntype Device=')
const build = new Function('Deno','fetch',stripTypeScriptTypes(code))

async function dispatch(changed,news=true,slots=[]) {
  let handler
  const sent=[],feeds=[]
  const devices=['Hindi','English','Marathi'].map(lang=>({lang,token:lang}))
  const server={env:{get:k=>k==='FCM_SERVICE_ACCOUNT_JSON'?'{}':'fixture'},serve:f=>{handler=f}}
  build(server,async (url,options)=>{
    if(url.endsWith('/claim_farm_tips')) return Response.json(slots)
    if(url.endsWith('/claim_farm_push')) return Response.json({news,devices})
    if(url.endsWith('/record_farm_feed')) return Response.json(changed(JSON.parse(options.body).source))
    if(url.endsWith('/messages:send')){
      sent.push(JSON.parse(options.body).message)
      return Response.json({})
    }
    feeds.push(url)
    if(url.includes('tv9marathi')) throw Error('one unavailable source')
    return new Response('<item><pubDate>Mon, 01 Jan 2024 01:00:00 +0530</pubDate></item>')
  })
  const response=await handler({method:'POST',json:async()=>({ticket:'00000000-0000-0000-0000-000000000000'})})
  assert.equal(response.status,200)
  return {sent,feeds}
}
for(const host of ['agrowon.esakal.com','www.kisanofindia.com','agriculturepost.com']){
  test(host+' updates reach every profile language',async()=>{
    const {sent,feeds}=await dispatch(source=>source.startsWith(host))
    assert.equal(new Set(feeds).size,9)
    assert.deepEqual(sent.map(m=>m.token),['Hindi','English','Marathi'])
    assert.ok(sent.every(m=>m.data.kind==='news'))
  })
}
test('simultaneous changes send once per device',async()=>{
  assert.equal((await dispatch(()=>true)).sent.length,3)
})
test('unchanged feeds send nothing',async()=>{
  assert.equal((await dispatch(()=>false)).sent.length,0)
})
test('market sync skips publishers',async()=>{
  const {sent,feeds}=await dispatch(()=>false,false)
  assert.equal(feeds.length,0)
  assert.equal(sent.length,3)
  assert.ok(sent.every(m=>m.data.kind==='market'))
})
test('reminders use the claimed device only and contain no personal details', async()=>{
  const {sent}=await dispatch(()=>false,true,[{token:'Hindi',slot:123}])
  assert.equal(sent.length,1)
  assert.equal(sent[0].token,'Hindi')
  assert.deepEqual(JSON.parse(JSON.stringify(sent[0].data)),{kind:'tip',tip_slot:'123'})
})
test('simultaneous news and reminder share one FCM delivery per device',async()=>{
  const {sent}=await dispatch(()=>true,true,[{token:'Marathi',slot:234}])
  assert.equal(sent.length,3)
  assert.equal(sent.filter(m=>m.data.tip_slot).length,1)
  assert.equal(sent[2].data.kind,'news')
  assert.equal(sent[2].data.tip_slot,'234')
})
