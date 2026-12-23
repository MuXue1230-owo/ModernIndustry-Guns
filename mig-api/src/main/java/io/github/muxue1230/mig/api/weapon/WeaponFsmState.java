package io.github.muxue1230.mig.api.weapon;

/**
 * 12-state deterministic server-authoritative firearm finite state machine.
 */
public enum WeaponFsmState {
    IDLE,
    READY,
    FIRING,
    CYCLING,
    BOLT_LOCKED_EMPTY,
    RELOADING_TAC,
    RELOADING_DRY,
    CHAMBERING,
    FAULTED,
    CLEARING_STAGE_1,
    CLEARING_STAGE_2,
    INSPECTING
}
