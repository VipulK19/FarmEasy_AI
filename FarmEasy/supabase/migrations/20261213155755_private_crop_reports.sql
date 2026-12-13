alter table public.disease_analyses
  alter column confidence drop not null,
  add column if not exists report jsonb;
alter table public.disease_analyses add constraint private_report_path
  check (report is null or (image_storage_path is not null and
    image_storage_path = farmer_id::text || '/' || id::text || '.jpg'
    and jsonb_typeof(report) = 'object' and (confidence is null or confidence between 0 and 1)));
grant select, insert on public.disease_analyses to authenticated;

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('crop-reports', 'crop-reports', false, 1000000, array['image/jpeg']);

create policy "Read own crop photos" on storage.objects for select to authenticated
  using (bucket_id = 'crop-reports' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "Upload own crop photos" on storage.objects for insert to authenticated
  with check (bucket_id = 'crop-reports' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "Remove own crop photos" on storage.objects for delete to authenticated
  using (bucket_id = 'crop-reports' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "Remove own crop reports" on public.disease_analyses for delete to authenticated
  using (farmer_id = (select auth.uid()) and report is not null);
grant delete on public.disease_analyses to authenticated;
