package fr.reapxr.games.core;
/** Proposed difficulty multipliers, deterministic integer XP. Not bot AI. */
public enum BotDifficulty {
    DEBUTANT(50), NORMAL(100), CONFIRME(125), VETERAN(150), ELITE(200);
    private final int percent;
    BotDifficulty(int percent){this.percent=percent;}
    public int percent(){return percent;}
    public long xp(long base){if(base<0)throw new IllegalArgumentException("Negative XP");return Math.addExact(Math.multiplyExact(base/100,percent),(base%100)*percent/100);}
}
