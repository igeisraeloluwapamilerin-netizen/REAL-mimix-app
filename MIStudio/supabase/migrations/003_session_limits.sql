-- Run once in Supabase SQL Editor: free users get 10 minutes per session (cuts at 10, they can start another 10).
update public.feature_flags
set value = jsonb_set(value, '{period}', '"session"')
where key in ('free_streaming_enabled', 'recording_enabled');
