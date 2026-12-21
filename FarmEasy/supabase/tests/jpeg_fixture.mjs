// Node test resolution of the same pinned module used by Deno.
import {registerHooks} from 'node:module'
import jpeg from '../../build/security/node_modules/jpeg-js/index.js'
registerHooks({resolve(specifier,context,next){
  return next(specifier==='npm:jpeg-js@0.4.4' ? new URL('../../build/security/node_modules/jpeg-js/index.js',import.meta.url).href : specifier,context)
}})
export const testImage=jpeg.encode({width:16,height:16,data:Buffer.alloc(1024,130),comments:['private metadata']}).data
