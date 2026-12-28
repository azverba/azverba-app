# Design system (web + Android share tokens)
- Direction: calm, data-forward "learning control center". Deep ink + one teal accent, generous whitespace.
- Tokens: surface/ink/accent/success/warn/danger; light + dark sets; 8-pt spacing; radii 8/12/16.
- Type: Inter (Latin), IBM Plex Sans Arabic (Arabic); body 16/24; numerals tabular in charts.
- RTL: logical CSS properties only (margin-inline, padding-inline, inset-inline); mirrored icons for directional arrows; `dir` set from profile.ui_language.
- Charts: skill radar, trend lines, weakness bars - every value comes from API data; empty state when no data (never placeholders).
- Accessibility: WCAG AA contrast, visible focus, reduced-motion respected.
