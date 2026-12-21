-- Apply only after releasing the updated crop-report function and Android client.
-- Authenticated readers and deletion stay owner-scoped. Only the function stores new files.
drop policy if exists "Upload own crop photos" on storage.objects;
