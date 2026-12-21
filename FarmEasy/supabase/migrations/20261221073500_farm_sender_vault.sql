-- Only the authenticated sender function may initialize this named Vault entry.
create function public.farm_sender_key(initial_key text default null, certificate text default null)
returns text language plpgsql security definer set search_path='' as $$
declare existing text;
begin
 perform pg_advisory_xact_lock(hashtextextended('farm_fcm_sender',0));
 select decrypted_secret into existing from vault.decrypted_secrets where name='farm_fcm_sender';
 if existing is null and initial_key like '-----BEGIN PRIVATE KEY-----%' and certificate like '-----BEGIN CERTIFICATE-----%' then
   perform vault.create_secret(initial_key,'farm_fcm_sender');
   perform vault.create_secret(certificate,'farm_fcm_certificate');
   return initial_key;
 end if;
 return existing;
end $$;
revoke all on function public.farm_sender_key(text,text) from public,anon,authenticated;
grant execute on function public.farm_sender_key(text,text) to service_role;
