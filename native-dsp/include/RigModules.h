/* RigModules.h — engine module registry (ids shared with Kotlin RigCatalog).
   Auto-generated section is duplicated in rig/RigModels.kt — keep in sync. */
#pragma once
#include <cstdint>

namespace rig {

enum ModuleId : int32_t {
    MOD_NONE = 0,
    /* dynamics */
    MOD_GATE, MOD_COMP,
    /* overdrive */
    MOD_TS808, MOD_KLON, MOD_RODENT, MOD_FUZZ, MOD_DARKGLASS, MOD_METAL,
    /* amps */
    MOD_TWIN65, MOD_TOPBOOST30, MOD_PLEXI59, MOD_DUALRECT, MOD_6505,
    MOD_BASS810HEAD, MOD_WOODWORK, MOD_KEYS, MOD_NAM,
    /* cab / eq */
    MOD_CAB412V30, MOD_CAB212JEN, MOD_CAB810, MOD_ACBODY, MOD_IR_CUSTOM, MOD_EQ7,
    /* modulation */
    MOD_CHORUS, MOD_PHASER4, MOD_FLANGER, MOD_TREMOLO, MOD_ROTARY,
    /* delay */
    MOD_BBD_ECHO, MOD_DIG_DELAY,
    /* pitch */
    MOD_POLY_SHIFT, MOD_SUB_OCT, MOD_WAH,
    /* reverb */
    MOD_SPRING63, MOD_HALL_SHIMMER,
    /* utility */
    MOD_VOLPED,
    MOD_COUNT
};

/* per-module param count used by the Kotlin drawer; engine params live in
   the RigSlotC.params array, normalised per module convention. */
int32_t module_param_count(int32_t id);
const char* module_badge(int32_t id);

} /* namespace rig */
