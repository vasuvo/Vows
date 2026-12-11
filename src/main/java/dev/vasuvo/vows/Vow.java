package dev.vasuvo.vows;

/**
 * A player's effective vow. A player waiting out the conflict grace period is still
 * {@link #PEACE} — the switch only lands when the grace task fires.
 */
public enum Vow {
    PEACE("Vow of Peace"),
    CONFLICT("Vow of Conflict");

    private final String displayName;

    Vow(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
