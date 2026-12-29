package roguePlanets;

import java.util.HashMap;
import java.util.Map;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.rules.MemKeys;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;

/**
 * The memory map our own conversation windows hand out (InteractionDialogPlugin.getMemoryMap).
 *
 * Our conversations don't use rules.csv, so they used to return an empty map. Some other mods (Exotica Technologies,
 * for one) run rules on every dialog that opens and expect the usual "local" memory to be there; with an empty map
 * they crashed the game. This gives them a complete map: the real global, player and faction memory, and a
 * throwaway local memory, so whatever their rules write lands nowhere and nothing of ours or the entity's changes.
 */
public final class DialogMemory {
    private DialogMemory() { }

    public static Map<String, MemoryAPI> create() {
        Map<String, MemoryAPI> map = new HashMap<String, MemoryAPI>();
        try {
            MemoryAPI scratch = Global.getFactory().createMemory();
            map.put(MemKeys.LOCAL, scratch);
            map.put(MemKeys.FACTION, Global.getFactory().createMemory());
            if (Global.getSector() != null) {
                map.put(MemKeys.GLOBAL, Global.getSector().getMemory());
                if (Global.getSector().getCharacterData() != null) {
                    map.put(MemKeys.PLAYER, Global.getSector().getCharacterData().getMemory());
                }
            }
        } catch (Throwable t) {
            Global.getLogger(DialogMemory.class).warn("Rogue Planets: could not build a dialog memory map", t);
        }
        return map;
    }
}
