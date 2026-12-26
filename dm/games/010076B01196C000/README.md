# Chronos: Before the Ashes (`010076B01196C000`)

Base release (`v0` / `1.0.0`), Unreal Engine 4, 64-bit NVN, NintendoSDK 9.3.0. Modules `main`, `subsdk0` (`movie`), and `sdk`.

## Status

- Android profile verified: `patch_nso.py --target android` passes on `main` (`ue_cvar.py` `t.MaxFPS`/`rhi.SyncInterval`/`nvn.SyncInterval`/`r.Streaming.PoolSize`, `OBS_UE_REGION`), `subsdk0`, and `sdk` (`AddressRegionManager` + `AllocateAddressRegion`).
- `shader_split.py` extracts 12,177 NVN shaders (957 vertex, 10,927 pixel, 21 geometry, 272 compute).
- Device gameplay verification pending.
