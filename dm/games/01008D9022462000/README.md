<!-- PEANUTS: Android bring-up profile for The Rogue Prince of Persia (1.1.0) -->
# The Rogue Prince of Persia (`01008D9022462000`)

- **Status:** Android bring-up profile (1.1.0 / `v262144`, awaiting first phone run).
- **Engine & SDK:** Unity IL2CPP, FMOD, NintendoSDK `20.5.29` (same `sdk` and `subsdk0` builds as DAVE THE DIVER `010097F018538000`), NVN.
- **Builds:**
  - `v262144` (`1.1.0`): `main=292cbdeb9e2b141bec2ddd8504c747b1`, `subsdk0=1e59dde5383b9cfb60f3e67e92add78b`, `sdk=a5813da32d12ef17099152ca79c9b24d`.
- **Shaders:** 41,640 total (4,231 compute, 1 geometry, 18,706 pixel, 18,702 vertex; 18,126 variation pairs) split from RomFS UnityFS bundles + `globalgamemanagers.assets` and 11 built-in GLSLC outputs in `main`.
- **Memory:** `mem_reserve 0x140000000`, `mem_alias 0x118000000`, `mem_stack 0x10000000`, `app_pool 0xCD500000`, `sys_resource 0x1000000`.
- **Open:** Runtime verification on Android (note: `RomFS/Plugins/ubiservices.nro` is loaded via `nn::ro`).
