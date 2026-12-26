<!-- PEANUTS: Android bring-up profile for Darkwood -->
# Darkwood (`010033500B7B6000`)

- **Status:** Android bring-up profile (Unity IL2CPP, 64-bit NVN).
- **Build:** `main=f70bab0641292e4788e486919957f8b6`, `subsdk0=b2bfdeddd143de2d821031fe668d097b`, `sdk=e29be8ad6778527aa248310d0c71a8a5`.

## Startup memory (v327680)

`nninitStartup` (`main+0x2265300`) asks for pool minus used memory, rounded down to 2 MiB (`0xc9400000` in the Android log). The old profile left only `0x8000000` of heap address space, so startup fell back to 32 MiB. Later `CreateThread` received a null result from `aligned_alloc` for an 8 MiB stack (`main+0x15b7240`); the host refused the SDK's `MapMemory` and the abort observer deliberately trapped at `main+0x15dca74`.

The profile now reports the NPDM's zero system resource and uses the normal 4 GiB layout for a game that opens a heap, leaving `0xd0000000` for the heap. Offline replay of the matching `nninitStartup` accepted the original request without falling back; startup on Android has not been verified.
