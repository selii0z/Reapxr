package fr.reapxr.games.core;
/** Capture logic in ticks. 20 ticks/s assumed, tune via rules. No neutralization step. */
public final class DominationPoint {
    public enum Team { BLUE, RED }
    public record State(Team owner, Team capturing, double progress, boolean contested) {}
    private Team owner,capturing;
    private double progress;
    private boolean contested;
    public State state(){return new State(owner,capturing,progress,contested);}
    public State tick(int blue,int red){
        if(blue<0||red<0)throw new IllegalArgumentException();
        contested=blue>0&&red>0;
        if(contested||blue+red==0)return state();
        Team present=blue>0?Team.BLUE:Team.RED;
        if(present==owner){capturing=null;progress=0;return state();}
        if(present!=capturing){capturing=present;progress=0;}
        int count=Math.max(blue,red);
        int ticks=switch(count){case 1->200;case 2->140;case 3->100;default->60;};
        progress+=1.0/ticks;
        if(progress>=1.0-1e-9){owner=present;capturing=null;progress=0;}
        return state();
    }
}
