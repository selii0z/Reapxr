package fr.reapxr.games.core;
import java.util.UUID;
import static fr.reapxr.games.core.EquipmentIsolation.State;
import static fr.reapxr.games.core.InventoryMutationGate.*;
public final class InventoryMutationGateTest {
    private static int checks;
    private static void check(boolean ok){checks++; if(!ok)throw new AssertionError("check "+checks);}
    public static void main(String[] args){
        int[] buttons={-1,0,1,2,8,9,39,40,41,Integer.MAX_VALUE};
        for(var state:State.values()) for(var type:Click.values()) for(boolean menu:new boolean[]{false,true})
            for(boolean slot:new boolean[]{false,true}) for(boolean cursor:new boolean[]{false,true}) for(int button:buttons)for(boolean fits:new boolean[]{false,true}){
                boolean valid=state==State.NORMAL || state==State.MATCH && menu && slot && cursor &&
                    (type==Click.SWAP && fits && (button>=0 && button<=8 || button==40) || type==Click.QUICK_MOVE && (button==0 || button==1));
                check(click(state,menu,slot,cursor,type,button,fits)==valid);
            }
        UUID a=UUID.randomUUID(),b=UUID.randomUUID();var permit=new Travel(a,"arena");
        for(var state:State.values()){
            check(ordinaryMutation(state)==(state==State.NORMAL));
            for(boolean menu:new boolean[]{false,true}) for(boolean cursor:new boolean[]{false,true})
                check(offhandSwap(state,menu,cursor)==(state==State.NORMAL || state==State.MATCH&&menu&&cursor));
            check(travel(state,false,a,"survival",null)==(state==State.NORMAL));
            check(!travel(state,true,a,"arena",null));
            check(travel(state,true,a,"arena",permit));
            check(!travel(state,true,b,"arena",permit));
            check(!travel(state,true,a,"other",permit));
            check(!travel(state,false,null,"arena",permit));
            check(!travel(state,false,a,null,permit));
        }
        System.out.println("PASS: "+checks+" checks (cursor-free inventory mutations, trusted travel and foreign destinations)");
    }
}
