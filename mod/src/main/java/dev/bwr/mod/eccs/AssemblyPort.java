package dev.bwr.mod.eccs;

/** Physical connection roles. A flange does not join steam and water circuits. */
public enum AssemblyPort {
    STEAM_INLET, STEAM_EXHAUST, WATER_SUCTION, WATER_DISCHARGE,
    /** The feed pump turbine's second admission flange, for low-pressure (hot reheat) steam; it takes whatever its line supplies. Appended: older code and saves know the first four only. */
    STEAM_INLET_LP;

    /** A steam admission flange (either of them). */
    public boolean isSteamInlet() { return this == STEAM_INLET || this == STEAM_INLET_LP; }

    public boolean isSteam() {
        return this == STEAM_INLET || this == STEAM_EXHAUST || this == STEAM_INLET_LP;
    }
}
