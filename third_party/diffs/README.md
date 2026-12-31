# Diffs from the MIT originals

All `timer_clean*.c` files in this repository are MIT-derived from
Rootbeer/Pisces-Lantern; **they are not clean-room code**. The clean-room
component is the separate `cleanroot` daemon (`cleanroom/cleanroot.c`).

| Port | Origin | Diff |
|---|---|---|
- `third_party/timer_clean_488.c`: origin `origin/rootbeer-lantern-timer_clean_488.c`; diff `diffs/timer_clean_488.diff`.
- `third_party/timer_clean_v29.c`: origin `origin/rootbeer-lantern-timer_clean_488.c`; diff `diffs/timer_clean_v29.diff` (target constants only + header).
- `third_party/timer_clean_public.c`: origin `origin/pisces-lantern-timer_clean.c`; diff `diffs/timer_clean_public.diff` (header only).

Inspect with `git apply --check` or read the unified diff files directly.
