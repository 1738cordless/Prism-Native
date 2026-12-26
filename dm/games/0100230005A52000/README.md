# Lovers in a Dangerous Spacetime (`0100230005A52000`)

<!-- PEANUTS: a Peanuts Native profile and note (Banana Native has none for this title). -->

Update 1.0.3 (`v196608`). SDK 1.6.0 (`NintendoSdk_nnSdk-1_6_0`). Unity 5.5.0p1 (IL2CPP) with NVN graphics and FMOD audio. Modules `main`, `subsdk0` (`nnDisplay`), `subsdk1` (`NintendoSDK_libcurl`), `subsdk2` (`NintendoSDK_NVN`), `subsdk3` (`NintendoSDK_movie`), `subsdk4` (`nn::swkbd`) and `sdk`.

**Status (current): verified pack/shader/rewriter build on PC; not yet run on a device.** All 7 NSO modules rewrite cleanly for Android (`patch_nso.py --target android`), and all 548 shaders translate and pass `spirv-val --target-env vulkan1.3`.

## Builds

| Module | Build ID |
|---|---|
| `main` | `26afe49089aaf4488d3cbd476d84081b` |
| `subsdk0` | `7759402990738748f119e6b038c8c4d0` |
| `subsdk1` | `ea61d2f28b8d78ebd911134a2a6ff45a` |
| `subsdk2` | `dfd767c4e5e8e681b329a71b0d80712c` |
| `subsdk3` | `c0eb98ae81e293d258ad171a246ddabe` |
| `subsdk4` | `0966d164d8fe502943fb44a0163ba8f5` |
| `sdk` | `96f688a953f4f50d9eb17bb0cd5976aa` |

## What it needs

| Setting | Where | Why |
|---|---|---|
| `mem_reserve 0x100000000`, `mem_alias 0x10000000`, `mem_stack 0x10000000`, `app_pool 0xCD500000`, `sys_resource 0x0` | `game.tsv` | the survey's guess (`dm/games/profile_guess.py`): `main` sets a heap of at most pool − 64 MB, and the NPDM declares 0 MB system resource. Total rewritten module footprint stays under the default 64 MB `mem_used`. |
| `modules main subsdk0 subsdk1 subsdk2 subsdk3 subsdk4 sdk` | `game.tsv` | every module `main` imports from (SDK 1.6.0 ships display, libcurl, NVN, movie and swkbd in separate subsdks). |

No rewriter cut and no host rule of its own.

## Files and shaders

- RomFS: 44 files under `Data/` (serialized assets, `global-metadata.dat`, FMOD banks, `Resources/unity default resources`, `Resources/unity_builtin_extra`). No asset bundles; every serialized file strips type trees.
- `unityfs.py` adds `SHADER_5_5` for Unity 5.5.0p1 stripped `Shader` objects (class 48, type hash `4496e93f2179252104401c8dda0a1751`): all 69 objects across `Data/` read to their exact byte ends and decode 686 Switch NVN subprograms.
- `shader_split.py` found 548 unique shaders: 264 pixel, 284 vertex (544 from `Data/`, 4 embedded GLSLC outputs in `main`).
- The Vulkan library: 548 of 548 translate, 563 modules, every one valid for `spirv-val --target-env vulkan1.3` (1.1 MB).

## Open

- First on-device boot and gameplay run (Turnip and system driver).
