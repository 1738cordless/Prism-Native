# VOEZ (`0100A7F002830000`)

- **Engine:** Unity 5.6.3p2 IL2CPP, Nintendo SDK 3.5.3 (`nnSdk-3_5_3-Release`), NVN
- **Version:** `1.10` (`v851968`)
- **Status:** Boots at 60 fps on Turnip Duo v15.3 (Retroid Pocket Duo, Adreno 722, Android 16); splash MP4 crash (`sdk+0x2ae854` `android::RefBase::RefBase(NULL)` ← `subsdk0+0x29067c` `SampleTable::SampleTable` ← `MPEG4Extractor::parseChunk`) fixed in core `dm/gfx/hle_nv.c` by forwarding `nv::SetGraphicsAllocator` to the SDK so `NvOsAlloc` / `android::HeapObject::operator new` uses the game heap instead of exhausting the SDK's 16 KB `.bss` fallback pool. Awaiting re-test past the splash screen on device.
- **Depth mode:** `depth_mode gl` (`near = -w`), confirmed from device log.
