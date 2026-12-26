# Bloodroots (`010091400D238000`)

- **Engine**: Unity 2018.4.4f1 (IL2CPP), NVN, NintendoSDK 8.3.3 (`subsdk0` = `multimedia`)
- **Registered build**: `1.0.1` (`v65536` / merged `v0`), `main=f9f0378c8909464d9ed2acad09cea834`, `subsdk0=87a23da43d5578d6bbfe9051522bc961`, `sdk=b540b7722bf411f8d8a41e6c1457b73a`
- **Memory**: NPDM `sys_resource = 0x1000000` (16 MiB), 119.6 MiB loaded NSOs (`mem_used = 0x7800000`).
- **Shaders**: Unity 2018.4 NVN shaders in `Data/*.assets` and `Data/Resources/` (stripped type trees decoded via `unityfs.SHADER_2018_3`).
- **Resolved: Freeze after launch / frame 65 while audio keeps running** ([Unity's stream buffer handshake loses a wake-up](../../../docs/reference/threads.md#unitys-stream-buffer-handshake-loses-a-wake-up-on-apple-cores)): Unity 2018.4.4f1's `ThreadedStreamBuffer` Dekker handshake has 131 plain `ldr` sites after `stlr` in `main` (1 reader sleep, 1 writer sleep, 91 inlined writers, 38 inlined readers). `patches.py` turns all 131 plain loads into `ldar`.
- **Status**: Playable bring-up profile on Android (`patches.py` fixes the `ThreadedStreamBuffer` freeze).
