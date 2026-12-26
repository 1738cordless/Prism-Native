<!-- PEANUTS: Android bring-up profile for Sifu (v0 base game) -->
# Sifu (`01007B5017A12000`)

- **Status:** Android bring-up profile (base `v0` / `1.0.0`, awaiting first phone run).
- **Engine & SDK:** Unreal Engine 4, Wwise, NintendoSDK `13.3.2`, NVN.
- **Builds:**
  - `v0` (`1.0.0`): `main=5e75b30dea9aa0abafd0a0f5a52a1aa9`, `subsdk0=a8cb97803f7f442a3b6cce1c7cd4ee4a`, `sdk=357efc198e728cb5d55265aff304f03c`.
- **Shaders:** 22,858 total (792 compute, 69 geometry, 17,235 pixel, 4,762 vertex) extracted from `pakchunk0-Switch.pak` (`ShaderArchive-Global` + `ShaderArchive-Sifu`, uncompressed).
- **Memory:** Android UE4 layout (`mem_reserve 0xF0000000`, `mem_alias 0xC8000000`, `mem_stack 0x10000000`, `app_pool 0xCD500000`, `sys_resource 0x5000000`).
