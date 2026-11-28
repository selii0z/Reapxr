package fr.reapxr.games.zombies;
import java.util.*;

/** Pure UI projection. Server commerce revalidates every purchase. */
public final class ZombieShopView {
    private ZombieShopView(){}
    public enum Category { WEAPONS, AMMO }
    public enum State { READY, LOCKED_WAVE, INSUFFICIENT_POINTS, OUTSIDE_SHOP, UNAVAILABLE }
    public record Row(int id,String name,int wave,int units,long price,State state){}
    public static List<Row> rows(ZombieHud.View view,Category category,int quantity,Set<Integer> available){
        Objects.requireNonNull(view);Objects.requireNonNull(category);available=Set.copyOf(available);
        if(quantity!=1&&quantity!=5&&quantity!=10)throw new IllegalArgumentException("quantity");
        int count=category==Category.WEAPONS?1:quantity;int wave=Math.max(1,view.wave().completed());
        boolean shop=view.shop()&&view.life()==ZombieRun.Life.ACTIVE&&view.wave().phase()!=ZombieRun.Phase.FIGHT;
        var rows=new ArrayList<Row>();for(var o:ZombieShopRules.OFFERS){if(o.ammo()!=(category==Category.AMMO))continue;long price=ZombieShopRules.totalPrice(o,count);
            State state=!shop?State.OUTSIDE_SHOP:!available.contains(o.id())?State.UNAVAILABLE:wave<o.unlockWave()?State.LOCKED_WAVE:view.wave().points()<price?State.INSUFFICIENT_POINTS:State.READY;
            rows.add(new Row(o.id(),o.label(),o.unlockWave(),ZombieShopRules.totalUnits(o,count),price,state));}
        return List.copyOf(rows);
    }
}
