package fr.reapxr.games.core;

import java.util.Set;

/** Shared roster admission, preserving legacy formats and the canonical BR60. */
public final class RoyaleFormats {
    private static final Set<Integer> SUPPORTED=Set.of(16,32,60,64,100);
    private RoyaleFormats(){}
    public static boolean supports(int fighters){return SUPPORTED.contains(fighters);}
}
