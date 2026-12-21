import test from 'node:test'
import assert from 'node:assert/strict'
import {testImage} from './jpeg_fixture.mjs'
const {cleanJpeg}=await import('../functions/_shared/jpeg.ts')
const {savePhoto}=await import('../functions/_shared/crop-upload.ts')

test('image decoding, dimension limit and metadata removal',()=>{
  const result=cleanJpeg(testImage,1000000,1024)
  assert.ok(testImage.includes('private metadata'))
  assert.ok(result && !Buffer.from(result).includes('private metadata'))
  assert.equal(cleanJpeg(testImage,1000000,8),null)
  assert.equal(cleanJpeg(testImage,32,1024),null)
  assert.equal(cleanJpeg(Uint8Array.of(255,216,255,217),1000000,1024),null)
})
test('photo upload uses authenticated owner and canonical bytes',async()=>{
  const owner=crypto.randomUUID(), id=crypto.randomUUID()
  globalThis.Deno={env:{get:()=> 'fixture'}}
  let saved=0
  globalThis.fetch=async(url,opts)=>{
    if(url.endsWith('/auth/v1/user'))return Response.json({id:owner})
    assert.ok(url.endsWith('/crop-reports/'+owner+'/'+id+'.jpg'))
    assert.ok(!Buffer.from(opts.body).includes('private metadata'))
    saved++
    return Response.json({})
  }
  const request=(body,key=id)=>savePhoto(new Request('https://example.invalid',{method:'POST',body,headers:{'X-Report-Id':key}}),'Bearer test')
  assert.equal((await request(testImage)).status,200)
  assert.equal((await request(testImage,'invalid')).status,400)
  assert.equal((await request(new Uint8Array(1000001))).status,413)
  assert.equal(saved,1)
})