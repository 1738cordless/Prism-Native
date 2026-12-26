# Super Mario Maker 2 (`01009B90006DC000`)

Update 3.0.3 (`v458752`), SDK 7.3.2 (`sdk` build `fcf93a41...`, shared with Super Mario Odyssey and DRAGON QUEST XI S). Nintendo EPD (`sead` / `agl`), NVN.

## Status

- Android profile: `patch_nso.py --target android` passes on `main` and `sdk`; `shader_split.py` (with Zstd-in-SARC decompression for `Pack/*_Model.pack` `.zs` members) extracts 10,561 NVN shaders (4,112 vertex, 6,439 pixel, 9 compute, 1 geometry; 6,375 variation pairs) with 0 unreadable files.
- Fixed missing gameplay/Story Mode assets (previously 93% of draws skipped due to 3,920 shaders inside Zstd-compressed `.zs` members of `Pack/*_Model.pack` SARC archives being missed by `shader_split.py`).
- Fixed white/rainbow bloom flashes off Mario in 3D World courses on Adreno/Turnip: `DM_VK_NANSCAN=1` caught `1..82` NaN texels written by the 3D World `Block_UBER` opaque pass into the `1600x900` `B10G11R11_UFLOAT_PACK32` (`format 0x3f`) HDR scene buffer (`serial 59664`), which `agl`'s `800x450` and `400x225` bloom downsamples (`ecb4242efaf4042b`) smeared into bright flashes. Enabled `DM_VK_FS_NAN_GUARD` (`vka_spv_fs_nan_guard` in `vka_spvpatch.c`, recommended via `game.tsv`) to sanitize NaN fragment float colour output stores (`OpIsNan` + `OpSelect -> 0.0`) at runtime without rebuilding shader packs.
