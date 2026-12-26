#!/usr/bin/env python3
"""Generate a single multi-game bundled host profile for Switch 2 (DM_SINGLE_HOST=1) from s2/dm/games/game.py.
Usage: s2_bundle.py <out_dir> <title_id>...
Writes:
  <out_dir>/game_profile.h
  <out_dir>/vk_prewarm_seed.h
  <out_dir>/game_profiles_data.c
"""
import re, sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import game as gamepy

# Scalar string fields: MACRO_SUFFIX -> struct field name
STR_FIELDS = [
    ('ID', 'id'),
    ('NAME', 'name'),
    ('ROMFS_MARKER', 'romfs_marker'),
    ('ARGS', 'args'),
    ('ENV', 'env'),
    ('FASTBOOT_ENV', 'fastboot_env'),
    ('DEVTOOLS', 'devtools'),
    ('FPS_PROFILE_CAPS', 'fps_profile_caps'),
    ('FPS_PROFILE_PLAN', 'fps_profile_plan'),
    ('FPS_PROFILE_MEMORY', 'fps_profile_memory'),
    ('UE_FPS_CVAR', 'ue_fps_cvar'),
    ('LANGUAGES', 'languages'),
    ('TEX_COPY_STAGING_BUILD', 'tex_copy_staging_build'),
    ('ROMFS_SUBST', 'romfs_subst'),
    ('RENDER_DEFAULT_OUT', 'render_default_out'),
]

# Scalar uint64_t fields
U64_FIELDS = [
    ('PROGRAM_ID', 'program_id'),
    ('MEM_RESERVE', 'mem_reserve'),
    ('MEM_ALIAS', 'mem_alias'),
    ('MEM_STACK', 'mem_stack'),
    ('APP_POOL', 'app_pool'),
    ('MEM_USED', 'mem_used'),
    ('SYS_RESOURCE', 'sys_resource'),
    ('CORE_MASK', 'core_mask'),
    ('STDALLOC_CAP', 'stdalloc_cap'),
    ('TEX_COPY_STAGING_PC', 'tex_copy_staging_pc'),
    ('SHADER_KEY_SKIP_OFF', 'shader_key_skip_off'),
    ('SHADER_KEY_SKIP_LEN', 'shader_key_skip_len'),
]

# Scalar int fields
INT_FIELDS = [
    ('NMOD', 'nmod'),
    ('NDETAIL', 'ndetail'),
    ('MEM_MAP_LIMIT', 'mem_map_limit'),
    ('PRESENT_DISPLAY', 'present_display'),
    ('CORE_PREEMPT', 'core_preempt'),
    ('ALLOC_BIG_ALIGN', 'alloc_big_align'),
    ('FPS_TARGET', 'fps_target'),
    ('FPS_HOLD', 'fps_hold'),
    ('FPS_LIMIT', 'fps_limit'),
    ('UE_TEXTURE_POOL', 'ue_texture_pool'),
    ('PRESENT_SNAP', 'present_snap'),
    ('PSO_MTL4', 'pso_mtl4'),
    ('ENC_THREAD', 'enc_thread'),
    ('PAD_LAYOUT', 'pad_layout'),
    ('OPMODE', 'opmode'),
    ('PERF_BOOST', 'perf_boost'),
    ('TEX_FLUSH_UPLOAD', 'tex_flush_upload'),
    ('RENDER_COND', 'render_cond'),
    ('TEX_DIRTY_UPLOAD', 'tex_dirty_upload'),
    ('TEX_DYN_SLOTS', 'tex_dyn_slots'),
    ('TEX_MIP_WRITEBACK', 'tex_mip_writeback'),
    ('TEX_SOFT', 'tex_soft'),
    ('OCCLUSION_SPLIT_PASS', 'occlusion_split_pass'),
    ('DLSS_INPUT_LOWER_DIV', 'dlss_input_lower_div'),
    ('DLSS_INPUT_UPPER_DIV', 'dlss_input_upper_div'),
    ('EVENT_WAIT', 'event_wait'),
    ('GPU_TS_SEGMENT', 'gpu_ts_segment'),
    ('DRAW_BARRIERS_GAME', 'draw_barriers_game'),
    ('VCONV_RANGE', 'vconv_range'),
    ('AV1_DAV1D', 'av1_dav1d'),
    ('LOW_RAM_PLACE_PART_MB', 'low_ram_place_part_mb'),
    ('LOW_RAM_IMG_CACHE_MAX_MB', 'low_ram_img_cache_max_mb'),
    ('LOW_RAM_APP_POOL_MB', 'low_ram_app_pool_mb'),
    ('NWINDOW_FN', 'nwindow_fn'),
    ('NSHAPE_TABLE', 'nshape_table'),
    ('NSUBGROUP_ONE_LANE', 'nsubgroup_one_lane'),
    ('NFS_NAN_ZERO', 'nfs_nan_zero'),
    ('NMESH_VEGETATION_CUT', 'nmesh_vegetation_cut'),
    ('NMESH_OCCLUSION', 'nmesh_occlusion'),
    ('NMESH_PREPASS_CUT', 'nmesh_prepass_cut'),
    ('NFPS_STEPS', 'nfps_steps'),
    ('NFPS_HALF_DRAW', 'nfps_half_draw'),
    ('NDRS_CTL', 'ndrs_ctl'),
    ('NRENDER_CFG', 'nrender_cfg'),
    ('NRT_POOL', 'nrt_pool'),
    ('NRES_LEVELS', 'nres_levels'),
]

# Array macros emitted as static const arrays per game and pointed to from dm_s2_profile_t
# (MACRO_SUFFIX, field_name, c_type, extra_wrap_braces)
ARRAY_FIELDS = [
    ('MODULES', 'modules', 'const char *', False),
    ('DETAIL', 'detail', 'const char *', False),
    ('DISPLAY_VERSIONS', 'display_versions', 'dm_s2_disp_ver_t', True),
    ('WINDOW_FN', 'window_fn', 'dm_s2_window_fn_t', False),
    ('SHAPE_TABLE', 'shape_table', 'dm_s2_shape_table_t', False),
    ('SUBGROUP_ONE_LANE', 'subgroup_one_lane', 'uint64_t', False),
    ('FS_NAN_ZERO', 'fs_nan_zero', 'uint64_t', False),
    ('MESH_VEGETATION_CUT', 'mesh_vegetation_cut', 'uint64_t', False),
    ('MESH_OCCLUSION', 'mesh_occlusion', 'uint64_t', False),
    ('MESH_PREPASS_CUT', 'mesh_prepass_cut', 'dm_s2_u64x4_t', False),
    ('FPS_STEPS', 'fps_steps', 'dm_s2_fps_steps_t', False),
    ('FPS_HALF_DRAW', 'fps_half_draw', 'dm_s2_fps_half_t', False),
    ('DRS_CTL', 'drs_ctl', 'dm_s2_drs_ctl_t', False),
    ('RENDER_CFG', 'render_cfg', 'dm_s2_rcfg_t', False),
    ('RT_POOL', 'rt_pool', 'dm_s2_rtpool_t', False),
    ('RES_LEVELS', 'res_levels', 'dm_s2_res_levels_t', False),
]

FIXED_FIELDS = {'RENDER_QUALITY'}

KNOWN = ({k for k, _ in STR_FIELDS} | {k for k, _ in U64_FIELDS} |
         {k for k, _ in INT_FIELDS} | {k for k, *_ in ARRAY_FIELDS} | FIXED_FIELDS)

def parse_header(text, gid):
    out = {}
    for line in text.splitlines():
        m = re.match(r'^#define\s+DM_GAME_(\w+)\s+(.*)$', line)
        if m:
            k, v = m.group(1), m.group(2).strip()
            if k not in KNOWN:
                raise SystemExit(f's2_bundle.py: unknown macro DM_GAME_{k} in {gid}')
            out[k] = v
    return out

def emit_bytes(name, data):
    if not data:
        return f'static const uint8_t {name}[1] = {{0}};'
    chunks = []
    for i in range(0, len(data), 24):
        chunks.append(','.join(str(b) for b in data[i:i+24]))
    return f'static const uint8_t {name}[{len(data)}] __attribute__((aligned(8))) = {{\n' + ',\n'.join(chunks) + '\n};'

def write_if_changed(p: Path, text: str):
    p.parent.mkdir(parents=True, exist_ok=True)
    if p.exists() and p.read_text(encoding='utf-8') == text:
        return
    tmp = p.with_name(p.name + '.tmp')
    tmp.write_text(text, encoding='utf-8')
    tmp.replace(p)

def main():
    if len(sys.argv) < 3:
        sys.exit('usage: s2_bundle.py <out_dir> <title_id>...')
    out_dir = Path(sys.argv[1])
    gids = sys.argv[2:]

    parsed = []
    for gid in gids:
        g = gamepy.load(gid)
        macros = parse_header(gamepy.header(g), gid)
        seed_p = g.dir / 'vk_prewarm.bin'
        progs_p = g.dir / 'vk_progs.bin'
        edit_p = g.dir / 'shader_edits.bin'
        eopt_p = g.dir / 'shader_edits_optional.bin'
        parsed.append((
            gid, macros,
            seed_p.read_bytes() if seed_p.is_file() else b'',
            progs_p.read_bytes() if progs_p.is_file() else b'',
            edit_p.read_bytes() if edit_p.is_file() else b'',
            eopt_p.read_bytes() if eopt_p.is_file() else b'',
        ))

    # --- game_profile.h ---
    h = [
        f'// Generated by s2/dm/games/s2_bundle.py ({len(parsed)} Switch 2 profiles); do not edit',
        '#pragma once',
        '#include <stddef.h>',
        '#include <stdint.h>',
        '#define DM_SINGLE_HOST 1',
        '#define NX_PROFILE_EDITS 1',
        '#define NX_PROFILE_EDITS_OPTIONAL 1',
        '',
        'typedef struct { const char *build, *ver; } dm_s2_disp_ver_t;',
        'typedef struct { const char *build; uint64_t wfn, hfn; unsigned w, h; } dm_s2_window_fn_t;',
        'typedef struct { const char *build, *variant; uint64_t off[7]; } dm_s2_shape_table_t;',
        'typedef uint64_t dm_s2_u64x4_t[4];',
        'typedef struct { const char *build; uint64_t ptr_off; uint32_t mode, count; uint8_t nderef; uint16_t deref[3]; } dm_s2_fps_steps_t;',
        'typedef struct { const char *module, *build; uint64_t off; uint8_t mask; } dm_s2_fps_half_t;',
        'typedef struct { const char *build; uint64_t params, pick, budget, preset; } dm_s2_drs_ctl_t;',
        'typedef struct {',
        '    const char *build;',
        '    uint64_t table;',
        '    unsigned n, stride;',
        '    unsigned out_off, ren_off;',
        '    unsigned sz[8][4];',
        '    unsigned orig_w, orig_h;',
        '    unsigned max_w, max_h;',
        '    unsigned min_h;',
        '} dm_s2_rcfg_t;',
        'typedef struct {',
        '    const char *build;',
        '    const char *module;',
        '    uint64_t off;',
        '    uint32_t word;',
        '    unsigned base_mb;',
        '    unsigned nt;',
        '    unsigned mb[4], max_w[4], max_h[4];',
        '    unsigned out_h;',
        '} dm_s2_rtpool_t;',
        'typedef struct { const char *build; uint64_t table; unsigned n, nl; struct { uint64_t off; unsigned len; } l[12]; } dm_s2_res_levels_t;',
        '',
        'typedef struct {',
    ]
    for _, fn in STR_FIELDS:
        h.append(f'    const char *{fn};')
    for _, fn in U64_FIELDS:
        h.append(f'    uint64_t {fn};')
    for _, fn in INT_FIELDS:
        h.append(f'    int {fn};')
    for _, fn, ct, _ in ARRAY_FIELDS:
        if ct == 'dm_s2_u64x4_t':
            h.append(f'    const uint64_t (*{fn})[4];')
        elif ct.startswith('const '):
            h.append(f'    {ct} const *{fn};')
        else:
            h.append(f'    const {ct} *{fn};')
    h.append('    size_t ndisplay_versions;')
    h.append('    int render_quality[4];')
    h.append('    const uint8_t *vk_prewarm_seed;')
    h.append('    size_t vk_prewarm_seed_len;')
    h.append('    const uint8_t *vk_progs_seed;')
    h.append('    size_t vk_progs_seed_len;')
    h.append('    const uint8_t *shader_edits;')
    h.append('    size_t shader_edits_len;')
    h.append('    const uint8_t *shader_edits_opt;')
    h.append('    size_t shader_edits_opt_len;')
    h.append('} dm_s2_profile_t;')
    h.append('')
    h.append('extern const dm_s2_profile_t *g_dm_profile;')
    h.append('void dm_game_profile_select(const char *id);')
    h.append('')
    for mk, fn in STR_FIELDS + U64_FIELDS + INT_FIELDS:
        h.append(f'#define DM_GAME_{mk} (g_dm_profile->{fn})')
    for mk, fn, _, _ in ARRAY_FIELDS:
        h.append(f'#define DM_GAME_{mk} (g_dm_profile->{fn})')
    h.append('#define DM_GAME_NDISPLAY_VERSIONS (g_dm_profile->ndisplay_versions)')
    h.append('#define DM_GAME_RENDER_QUALITY (g_dm_profile->render_quality)')
    h.append('')

    # --- vk_prewarm_seed.h ---
    seed_h = [
        '// Generated by s2/dm/games/s2_bundle.py; do not edit',
        '#pragma once',
        '#include "game_profile.h"',
        '#define dm_vk_prewarm_seed (g_dm_profile->vk_prewarm_seed)',
        '#define dm_vk_prewarm_seed_len (g_dm_profile->vk_prewarm_seed_len)',
        '#define dm_vk_progs_seed (g_dm_profile->vk_progs_seed)',
        '#define dm_vk_progs_seed_len (g_dm_profile->vk_progs_seed_len)',
        '',
    ]

    # --- game_profiles_data.c ---
    c = [
        f'// Generated by s2/dm/games/s2_bundle.py ({len(parsed)} Switch 2 profiles); do not edit',
        '#include "game_profile.h"',
        '#include <strings.h>',
        '',
    ]
    entries = []
    for gid, m, sb, pb, eb, eob in parsed:
        # Emit static const arrays for this game
        for mk, fn, ct, wrap in ARRAY_FIELDS:
            val = m[mk]
            if wrap:
                val = '{' + val + '}'
            if ct == 'dm_s2_u64x4_t':
                c.append(f'static const uint64_t arr_{fn}_{gid}[][4] = {val};')
            elif ct.startswith('const '):
                c.append(f'static {ct} const arr_{fn}_{gid}[] = {val};')
            else:
                c.append(f'static const {ct} arr_{fn}_{gid}[] = {val};')
        c.append(emit_bytes(f'seed_{gid}', sb))
        c.append(emit_bytes(f'progs_{gid}', pb))
        c.append(emit_bytes(f'edit_{gid}', eb))
        c.append(emit_bytes(f'eopt_{gid}', eob))

        fields = []
        for mk, fn in STR_FIELDS:
            fields.append(f'.{fn} = {m[mk]}')
        for mk, fn in U64_FIELDS:
            fields.append(f'.{fn} = {m[mk]}')
        for mk, fn in INT_FIELDS:
            fields.append(f'.{fn} = {m[mk]}')
        for mk, fn, _, _ in ARRAY_FIELDS:
            fields.append(f'.{fn} = arr_{fn}_{gid}')
        fields.append(f'.ndisplay_versions = sizeof(arr_display_versions_{gid}) / sizeof(arr_display_versions_{gid}[0])')
        fields.append(f'.render_quality = {m["RENDER_QUALITY"]}')
        fields.append(f'.vk_prewarm_seed = {f"seed_{gid}" if sb else "NULL"}')
        fields.append(f'.vk_prewarm_seed_len = {len(sb)}')
        fields.append(f'.vk_progs_seed = {f"progs_{gid}" if pb else "NULL"}')
        fields.append(f'.vk_progs_seed_len = {len(pb)}')
        fields.append(f'.shader_edits = {f"edit_{gid}" if eb else "NULL"}')
        fields.append(f'.shader_edits_len = {len(eb)}')
        fields.append(f'.shader_edits_opt = {f"eopt_{gid}" if eob else "NULL"}')
        fields.append(f'.shader_edits_opt_len = {len(eob)}')
        entries.append('    {\n        ' + ',\n        '.join(fields) + '\n    }')

    c.append('static const dm_s2_profile_t g_dm_profiles[] = {\n' + ',\n'.join(entries) + '\n};')
    c.append('const dm_s2_profile_t *g_dm_profile = &g_dm_profiles[0];')
    c.append('void dm_game_profile_select(const char *id) {')
    c.append('    if (!id || !*id) return;')
    c.append('    for (size_t i = 0; i < sizeof g_dm_profiles / sizeof *g_dm_profiles; i++) {')
    c.append('        if (!strcasecmp(g_dm_profiles[i].id, id)) { g_dm_profile = &g_dm_profiles[i]; return; }')
    c.append('    }')
    c.append('}')
    c.append('')

    write_if_changed(out_dir / 'game_profile.h', '\n'.join(h))
    write_if_changed(out_dir / 'vk_prewarm_seed.h', '\n'.join(seed_h))
    write_if_changed(out_dir / 'game_profiles_data.c', '\n'.join(c))
    print(f's2_bundle.py: generated {len(parsed)} Switch 2 profiles in {out_dir}')

if __name__ == '__main__':
    main()
