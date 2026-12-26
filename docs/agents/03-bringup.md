# 03 — Host bring-up

## The loop

```bash
python3 dm/tools/patch_nso.py $W/data/v0/ExeFS/main $W/build/patched_v0 main   # and sdk
make -C dm/host GAME=<title ID> dmhost
$W/run/boot.sh <log name> [seconds] [VAR=value ...]
```

`boot.sh` runs `dmhost <patched dir>` with `DM_ROMFS`, `DM_SAVE`, `DM_TEMP`, `DM_MSL_DIR` set, under a perl `alarm` (a run that hits the time limit ends with `CRASH sig=14` — that is the alarm, not a crash). Logs go to `run/<name>.log`. Logs may contain non-UTF-8 bytes: use `grep -a` / `LC_ALL=C` when filtering.

This is the Mac loop, the fastest for a new title. On Android the same host runs in the test app: pack with `scripts/pack_android.py`, start the game with adb and read the log by stage ([android/TESTING.md, What the log says at each stage](../../android/TESTING.md#what-the-log-says-at-each-stage)); the markers below are the same.

## Reading the log

| Marker | Meaning |
|---|---|
| `>>> nnosInitialize`, `>>> nnMain` | Boot stages reached |
| `[RED] …` | Something unimplemented or wrong, printed once per kind. Collect them with `grep -aF "[RED]" log \| sort \| uniq -c` after every run |
| `UNIMPL <name>` | A forced NVN / SDK stub was called |
| `[nvn] frame N: … \| name=count …` | Per-frame NVN call counts (calls made on the frame thread; command buffers recorded elsewhere replay later) |
| `[longframe]` | A long frame, with submit / GPU / pipeline / upload breakdown |
| `memory up to frame N: resident … GPU allocated …` | Memory report (RSS, Metal allocated size). Printed when memory moves; steady growth here is a leak. A watchdog exits at 24 GB. Also: memory pools and how many are resident (pools join the residency set on first GPU use), finalized pool buffers still alive, the storage-sharing texture table, and on iOS `headroom to the system memory limit` (`os_proc_available_memory`, how far the app is from being killed for memory) |
| `CRASH sig=… pc=… lr=…` + registers + `bt:` + `stack scan` + thread dump | Crash report: see [05](05-debugging.md) |
| `thread 0x10xx 'name' … waits:<state> addr=…` | Thread dump: what each guest thread waits on (`address` = address arbiter, `mutex` = mutex with holder, `condvar`, `sync object`, `running/not waiting` = running); a thread waiting in an SVC also gets a `guest stack:` line, the words on its guest stack that point into a module (its callers when the code keeps no frame pointers) and x19–x28 |

Useful switches: `DM_FS=1` (file opens, and not-found probes), `DM_SVC=1` (memory SVCs and other syscalls), `DM_THR=1` (thread SVCs), `DM_WATCH=<s>` (dump all threads after s seconds), `DM_WATCH_STALL=<s>` (dump when the frame loop stops progressing).

## Validate text and glyphs

Reaching the title or presenting frames is not a text pass. On a test save, check three points: the first interactive title/menu prompt, a settings or dialog screen with several labels, and the first playable HUD or tutorial. Compare against the same game build, scene and language on a known-good run or the console when available. Check that words match, letters and digits are legible, and button icons are not `?` or boxes. Check English or another supported Latin language first, then a supported non-Latin language when available. Reopen a screen or advance the tutorial to exercise new glyphs, not just the first frame. A baked title logo does not count as text.

Record pass/fail/not tested for each screen and language in the game note. For a failure, keep a full screenshot (or a clear photo) of the affected screen and of an unaffected screen if possible, the expected label, and a boot-to-failure log. Record the app/host, game and shader-library builds, device and actual driver, language, scene/route, and non-default graphics settings. In the Android test app, repeat the same route on the system and Turnip drivers where supported; change only one option per comparison and keep both logs. See [Android testing](../../android/TESTING.md#7-send-the-log-back).

- **Wrong but legible words or one locale missing:** compare the selected in-game language and `DM_LANG`; use `DM_FS=1` to check localization file opens. Clean Latin with only unsupported scripts or button icons replaced by boxes points toward coverage or fallback: check `shared font type` / `[RED] shared font` lines and whether that UI actually uses a [shared font](../reference/services.md#settings-languages-and-fonts).
- **Blank, solid or scrambled glyphs despite correct art:** distinguish a [missing or refused shader](../../android/SHADERS.md#versions) from an [atlas binding or upload failure](../reference/rendering.md#textures-and-formats). Start with the full log and same-scene screenshots; for a graphics follow-up, isolate the text draw and inspect the sampled image and its update history. A shader in the offline map or a font asset on disk is not proof that the draw uses it correctly.

## Failure catalogue

The failures met so far are filed by subsystem, one entry per mechanism (symptom, cause, fix, the games it was found on): [rewriter](../reference/rewriter.md), [memory and address space](../reference/memory.md), [threads](../reference/threads.md), [services and SDK calls](../reference/services.md), [movies](../reference/movies.md), [audio](../reference/audio.md), [frame rate](../reference/frame-rate.md), [NVN objects](../reference/nvn-objects.md) and [game state](../reference/game-state.md); graphics in [rendering](../reference/rendering.md) and [shaders](../reference/shaders.md). Most new-title failures are one of them in a new form, so search the [symptom index](symptoms.md) for the assertion, `[RED]` text, abort site or visible result first, then read the entry and the game notes it names.

A new finding goes to one place: a general mechanism as an entry in its reference (with a line in the symptom index), a fact about one game in that game's note (`dm/games/<id>/README.md`).
