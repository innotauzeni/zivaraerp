-- Subtitles (WebVTT) for lesson videos, e.g. from the Studio's automatic transcript
ALTER TABLE lessons ADD COLUMN captions_key VARCHAR(255) NULL;
