# Mortal Shell: Complete Edition (`0100154019A7C000`)

- **Engine**: Unreal Engine 4.25 (`Dungeonhaven`), NVN, NintendoSDK 13.3.5 (`subsdk0` = `multimedia`)
- **Registered build**: `1.2.0` (`v131072` / merged `v0`), `main=6d9f6c7b79f5197ffddd18f60bbcd829`, `subsdk0=d0f13015e5badf2243d60a2bc9b978dd`, `sdk=3644a6760469451cabc99f00c540acc2`
- **Memory**: NPDM `sys_resource = 0x5000000` (80 MiB; enables `IsVirtualAddressMemoryEnabled` required by UE 4.25 `SwitchPlatformMemory::StaticInit`, with `OBS_UE_REGION` capping the 62 GiB region to Android's 16 GiB alias VA space), 136.1 MiB loaded NSOs (`mem_used = 0x8900000`), 8 GB handheld Vulkan memory caps (`ue_texture_pool = 800`, `low_ram_place_part_mb = 256`, `low_ram_img_cache_max_mb = 1024`).
- **Shaders**: UE 4.25 pak v9 frozen `FMemoryImage` index (`Dungeonhaven/Content/Paks/Dungeonhaven-Switch.pak`, parsed by `uepak.py`), containing `ShaderArchive-Global-GLSL_SWITCH.ushaderbytecode` and `ShaderArchive-Dungeonhaven-GLSL_SWITCH.ushaderbytecode`.
- **Status**: Added for on-device bring-up on Android.
