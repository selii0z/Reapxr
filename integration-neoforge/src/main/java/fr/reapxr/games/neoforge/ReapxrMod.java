package fr.reapxr.games.neoforge;

import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;

/** Diagnostic entrypoint only. No gameplay, inventory or combat hooks installed. */
@Mod(ReapxrMod.ID)
public final class ReapxrMod {
    public static final String ID="reapxr";
    public ReapxrMod(){
        System.getLogger("REAPXR").log(System.Logger.Level.WARNING,"REAPXR development bootstrap: gameplay disabled pending validated native wiring");
        new ReapxrDiagnosticHooks().register(NeoForge.EVENT_BUS);
    }
}
