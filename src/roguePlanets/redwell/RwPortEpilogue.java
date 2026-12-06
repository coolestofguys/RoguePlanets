package roguePlanets.redwell;

/**
 * Sever: Ilse rides with the player to the next port they dock at, and walks away there. While $rw_ilseAboard is
 * set, the port's main menu offers "See Ilse off at the cargo ramp" (rules rw_ilseOff / rw_ilseOffDo / rw_ilseOffEnd
 * and the rule command rules/RwIlseLeaves), which plays this paragraph and clears the flag.
 */
public class RwPortEpilogue {

    static final String K_ABOARD = "$rw_ilseAboard";

    /** The walk-away paragraph. */
    public static String line() {
        return "Ilse is waiting at the top of the cargo ramp when you come down. This is where she leaves you. She "
            + "walks down the ramp into the crowd with "
            + (RwStory.flag("$rw_coreLeft") ? "the core in her pocket and " : "")
            + "the coil over her shoulder, and she doesn't ask the name of the port, and she doesn't look back. You decide "
            + "that's a good sign."
            + (RwStory.flag("$rw_coreLeft") ? " You'll never be sure what she took with her." : "");
    }

    /** Clears the flag once she has gone. */
    public static void gone() {
        RwStory.mem().unset(K_ABOARD);
    }
}
