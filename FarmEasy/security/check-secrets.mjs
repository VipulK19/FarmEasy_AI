// Run from the Git root. Report filenames only, never matching content.
import {execFileSync} from 'node:child_process'
import {readFileSync,lstatSync} from 'node:fs'
import assert from 'node:assert/strict'

const privateFile = /(^|\/)(?:\.env(?:\.(?!example$|sample$).+)?|local\.properties|key\.properties|keystore\.properties|.*\.(?:keystore|jks|p12|pfx|pem|key)|.*firebase-adminsdk.*\.json)$/i
const credential = /(?:sb_secret_|gsk_|nvapi-|sk-proj-)[\w-]{20,}|-----BEGIN (?:RSA |EC )?PRIVATE KEY-----|postgres(?:ql)?:\/\/[^:\s]+:[^@\s]{6,}@|eyJ[\w-]{8,}\.[\w-]{40,}\.[\w-]{12,}|(?:RAZORPAY_(?:WEBHOOK|KEY)_SECRET|SUPABASE_SERVICE_ROLE_KEY|TWILIO_AUTH_TOKEN)\s*[:=]\s*["']?(?!fake|fixture|placeholder)[A-Za-z0-9_-]{18,}/i
assert(credential.test('sb_secret_'+'x'.repeat(25)))
assert(!credential.test('sb_publishable_'+'x'.repeat(25)))
assert(privateFile.test('config/signing.jks'))
assert(!privateFile.test('.env.example'))
// The Vault migration validates a PEM header with a SQL LIKE pattern.
// Exclude only that predicate, keeping the rest of the migration in scope.
const headerCheck = "initial_key like '-----BEGIN " + "PRIVATE KEY-----%'"
const scanText = (file, text) => file === 'FarmEasy/supabase/migrations/20261221073500_farm_sender_vault.sql'
  ? text.replace(headerCheck, '') : text
assert(credential.test(scanText('FarmEasy/supabase/migrations/20261221073500_farm_sender_vault.sql',
  headerCheck + '\n-----BEGIN ' + 'PRIVATE KEY-----\n')))
const files=execFileSync('git',['ls-files','--cached','--others','--exclude-standard','-z'],{encoding:'utf8'}).split('\0').filter(Boolean)
let checked=0
for(const file of files){
  const stat=lstatSync(file,{throwIfNoEntry:false})
  if(!stat?.isFile())continue
  if(!privateFile.test(file)){
    if(/\.(?:jpg|png|webp|tflite|jar)$/i.test(file))continue
    checked++
    if(!credential.test(scanText(file,readFileSync(file,'utf8'))))continue
  }
  console.error('Review possible credential in',JSON.stringify(file))
  process.exitCode=1
}
console.log('Checked',checked,'files')
