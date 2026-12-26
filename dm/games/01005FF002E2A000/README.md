# Rayman Legends: Definitive Edition (`01005FF002E2A000`)

Update 1.2 (`v131072`). UbiArt Framework (`.ipk` archives with `.fxb` GLSLC NVN shader packs), NVN.

## Status

- Provisional Android profile: `patch_nso.py --target android` passes on `main`, `subsdk0`–`subsdk3`, and `sdk`; `shader_split.py` (`ipk_shaders`) extracts 11,786 NVN shaders (1,234 vertex, 10,552 pixel).
- Resolved: startup crash on `hwopus` (`sdk+0x100f18`, `HardwareOpusDecoder::GetWorkBufferSize`) — the game holds `nn::codec::HardwareOpusDecoder` by value and devirtualizes its member calls, bypassing the `OpusDecoder` vtable installed by `HardwareOpusDecoderC1Ei`; `dm/host/hle_codec.c` now forwards all direct `HardwareOpusDecoder::*` member calls to `nn::codec::OpusDecoder::*`.
- Device gameplay verification pending.
