package com.winlator.winhandler;

import com.winlator.inputcontrols.GamepadState;

/**
 * DS Forever: player 1's state as the game gets it (WinHandler.holdOut's body; WinHandler loads a native library at its class init, so
 * the off-device tests reach this one alone - MenuTriggersMarkTest). [s] itself, or a copy with hold to cast's forced controls up and its
 * kept controls down, the fire's mark on every free trigger (fix/hold-tweaks), and the DS menu's ZL / ZR hold-back (the 1536 DS menu).
 */
final class PadOut {
    private PadOut() {}

    static GamepadState holdOut(GamepadState s) {
        int m, k, mk;
        float free;
        boolean trig;
        try {
            m = com.jrees.wowcompanion.HoldCast.forcedMask();
            k = com.jrees.wowcompanion.HoldCast.keptMask();
            mk = com.jrees.wowcompanion.HoldCast.markCode();
            free = com.jrees.wowcompanion.HoldCast.TRIG_FREE;
            // DS Forever, the 1536 DS menu: a room on single screen mode's menu stage owns ZL / ZR - their pull is not the game's
            trig = com.jrees.wowcompanion.SetupBridge.INSTANCE.getRoomTriggers();
        } catch (Throwable t) {
            return s;
        }
        if (s == null) return s;
        boolean band = (s.triggerL > 0f && s.triggerL < free) || (s.triggerR > 0f && s.triggerR < free);
        if (m == 0 && k == 0 && mk == 0 && !band && !trig) return s;
        GamepadState o = new GamepadState();
        o.copy(s);
        // int/1536: the menu's hold-back and the fire's mark share the triggers - a held-back trigger is FREE for the game (no pull), so
        // the launcher's code goes on it as on any free one (HoldCast.trigOut): a mark mid-hold is never zeroed away, and the code (under
        // TRIG_FREE, far below the game's trigger button) is never a ZL / ZR press
        o.triggerL = com.jrees.wowcompanion.HoldCast.trigOut(s.triggerL, trig, mk);
        o.triggerR = com.jrees.wowcompanion.HoldCast.trigOut(s.triggerR, trig, mk);
        o.buttons = (short) ((s.buttons | (k & 0x0F)) & ~(m & 0x0F));      // A / B / X / Y (PadMap m232: B bound keeps its press too)
        // (after the buttons: they are made from s, whose L2 / R2 bits are the player's pull)
        if (trig) {
            o.setPressed(com.winlator.inputcontrols.ExternalController.IDX_BUTTON_L2, false);
            o.setPressed(com.winlator.inputcontrols.ExternalController.IDX_BUTTON_R2, false);
        }
        for (int i = 0; i < 4; i++) {
            if ((k & (1 << (4 + i))) != 0) o.dpad[i] = true;
            if ((m & (1 << (4 + i))) != 0) o.dpad[i] = false;
        }
        return o;
    }

    /**
     * fix/double-tap-code: the memory file's trigger axis (SDL's signed short, -32767 = up) for player 1's value [raw] after [holdOut].
     * The player's pull keeps the launcher's square-root curve. A value under HoldCast.TRIG_FREE is never a pull there (holdOut puts
     * the launcher's code on every free trigger, else 0): it is the code (HoldCast.markValue = (code + 0.5) / 255) and goes on the axis
     * LINEAR at code / 255, so the add-on's 255ths read it back whole. Through the curve the codes never landed on a whole 255th
     * (3 read as ~29.9, 6 as ~40.7): the router never saw the armed code (every device log "mk=0") nor a double tap's code (the second
     * action never ran: the user, "the double click visually looks like it is working, however nothing is actually happening").
     * [coded] = false (another player's state, never through holdOut): the curve for every value, as before.
     * fix/trig-code-mid (1636 still "Button lights, nothing casts", mk=0 on every fire): the code sat EXACTLY on its 255th, and the
     * game's road takes it from there with truncations - SDL's own trigger mapping drops the fraction ((int) of the 0..32767 trigger),
     * which leaves every odd code a hair UNDER its whole value (3 -> 2.996, 7 -> 6.996), so any later floor (a byte by division, a
     * 16-bit to 8-bit shift) reads it one lower: the armed 3 as 2 (never "armed": mk=0) and X's 7 as 6, the A's own code. The code now
     * sits a quarter of a 255th ABOVE its whole value ([CODE_LIFT]): a floor reads it whole, a rounding reads it whole, and the add-on's
     * float read (|x - c| < 0.35) still matches it.
     */
    static final float CODE_LIFT = 0.25f;

    static short trigAxis(float raw, boolean coded) {
        float v = Math.max(0f, Math.min(1f, raw));
        float free;
        try { free = com.jrees.wowcompanion.HoldCast.TRIG_FREE; } catch (Throwable t) { free = 0.1f; }
        if (coded && v > 0f && v < free) {
            int code = (int) Math.floor(v * 255f);
            if (code <= 0) return (short) -32_767;
            return (short) (Math.round((code + CODE_LIFT) / 255f * 65_534f) - 32_767);
        }
        return (short) (Math.round((float) Math.sqrt(v) * 65_534f) - 32_767);
    }
}
