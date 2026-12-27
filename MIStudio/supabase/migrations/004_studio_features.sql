-- Run once in Supabase SQL Editor: remote switches for the new studio tools.
-- pro_only = true means free users cannot use it. Change any of these later from OWNER > LIMITS.
insert into public.feature_flags (key, enabled, pro_only, value, description) values
 ('free_transition_styles', true, false, '{"per_group": 3}', 'Free users get the first N transition styles in each group (of 20)'),
 ('advanced_color_enabled', true, true, '{}', 'Temperature, tint, hue, vignette, black and white and looks need Pro'),
 ('recording_advanced_enabled', true, true, '{}', 'Choosing recording resolution, frame rate, bitrate and audio needs Pro'),
 ('audio_studio_enabled', true, true, '{}', 'Equalizer and pan need Pro'),
 ('usb_audio_enabled', true, true, '{}', 'USB sound card and mixer input needs Pro')
on conflict (key) do nothing;
