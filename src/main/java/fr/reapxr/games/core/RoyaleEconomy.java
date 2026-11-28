package fr.reapxr.games.core;
import java.util.*;

/** Match-local, server-authoritative loot and station catalogue. No Minecraft item creation. */
public final class RoyaleEconomy {
    public enum Rarity { COMMON, UNCOMMON, RARE, EPIC, LEGENDARY }
    public enum ChestTier { STANDARD, RARE, EPIC, LEGENDARY }
    public enum Purchase { AMMO(500), PLATES(750), HEAL(1000), UAV(4000), SELF_REVIVE(3000), BUYBACK(4000), LOADOUT(10000), AIRSTRIKE(6000), GAS_MASK(2000); public final int price;Purchase(int p){price=p;} }
    public enum ContractType { BOUNTY(4000), SUPPLY(3000), RECON(2500), MOST_WANTED(6000), SUPPLY_RUN(2000), EXCEPTIONAL_CHEST(3500);public final int reward;ContractType(int reward){this.reward=reward;} }
    public enum DropType { LOADOUT, PUBLIC_SUPPLY, LEGENDARY }
    public record Weapon(String id,Rarity rarity,List<String> attachments){public Weapon{Objects.requireNonNull(id);Objects.requireNonNull(rarity);attachments=List.copyOf(attachments);}}
    public record Gun(String id,List<String> compatibleAttachments){public Gun{if(id==null||id.isBlank())throw new IllegalArgumentException("Gun");compatibleAttachments=List.copyOf(new LinkedHashSet<>(compatibleAttachments));}}
    public record Chest(String id,ChestTier tier,Weapon weapon,int cash,int plates,Optional<String> accessory){public Chest{Objects.requireNonNull(id);Objects.requireNonNull(tier);Objects.requireNonNull(weapon);Objects.requireNonNull(accessory);}}
    private final Map<String,Chest> chests=new LinkedHashMap<>();private final Set<String> opened=new HashSet<>();
    public static Rarity rollWeapon(Random rng){int n=rng.nextInt(100);return n<40?Rarity.COMMON:n<70?Rarity.UNCOMMON:n<90?Rarity.RARE:n<98?Rarity.EPIC:Rarity.LEGENDARY;}
    public static ChestTier rollChest(Random rng){int n=rng.nextInt(100);return n<60?ChestTier.STANDARD:n<85?ChestTier.RARE:n<97?ChestTier.EPIC:ChestTier.LEGENDARY;}
    public static ChestTier rollChest(Random rng,boolean rich){if(!rich)return rollChest(rng);int n=rng.nextInt(100);return n<30?ChestTier.STANDARD:n<65?ChestTier.RARE:n<90?ChestTier.EPIC:ChestTier.LEGENDARY;}
    public static Rarity rollWeapon(Random rng,boolean rich){if(!rich)return rollWeapon(rng);int n=rng.nextInt(100);return n<20?Rarity.COMMON:n<45?Rarity.UNCOMMON:n<75?Rarity.RARE:n<95?Rarity.EPIC:Rarity.LEGENDARY;}
    public static Weapon weapon(Gun gun,Rarity rarity,Random rng){List<String> a=new ArrayList<>(gun.compatibleAttachments);Collections.shuffle(a,rng);int n=switch(rarity){case COMMON->0;case UNCOMMON->1;case RARE->2;case EPIC->3+rng.nextInt(2);case LEGENDARY->a.size();};return new Weapon(gun.id,rarity,a.subList(0,Math.min(n,a.size())));}
    /** Preferred base-pack path: no duplicate accessory slots in loot. */
    public static Weapon weapon(ArmoryCatalog catalog,String id,Rarity rarity,Random rng){
        int n=switch(rarity){case COMMON->0;case UNCOMMON->1;case RARE->2;case EPIC->3+rng.nextInt(2);case LEGENDARY->Integer.MAX_VALUE;};
        return new Weapon(id,rarity,catalog.randomAttachments(id,n,rng));
    }
    public RoyaleEconomy(Collection<String> candidateIds,int count,ArmoryCatalog catalog,Random rng){
        this(candidateIds,count,catalog,rng,false);
    }
    public RoyaleEconomy(Collection<String> candidateIds,int count,ArmoryCatalog catalog,Random rng,boolean rich){
        this(candidateIds,count,catalog.weapons().values().stream().sorted(Comparator.comparing(ArmoryCatalog.Weapon::id)).map(w->new Gun(w.id(),new ArrayList<>(new TreeSet<>(w.accessories().keySet())))).toList(),rng,catalog,rich);
    }
    /** Legacy abstract fixture path; production should use the catalogue constructor. */
    public RoyaleEconomy(Collection<String> candidateIds,int count,List<Gun> arsenal,Random rng){this(candidateIds,count,arsenal,rng,null,false);}
    private RoyaleEconomy(Collection<String> candidateIds,int count,List<Gun> arsenal,Random rng,ArmoryCatalog catalog,boolean rich){
        List<String> ids=new ArrayList<>(new LinkedHashSet<>(candidateIds));if(count<0||count>ids.size()||arsenal.isEmpty()||ids.stream().anyMatch(x->x==null||x.isBlank()))throw new IllegalArgumentException("Loot config");Collections.shuffle(ids,rng);
        for(String id:ids.subList(0,count)){ChestTier tier=rollChest(rng,rich);Gun gun=arsenal.get(rng.nextInt(arsenal.size()));Rarity rarity=rollWeapon(rng,rich);int cash=500*(tier.ordinal()+1);int plates=1+tier.ordinal();Optional<String> accessory=gun.compatibleAttachments.isEmpty()?Optional.empty():Optional.of(gun.compatibleAttachments.get(rng.nextInt(gun.compatibleAttachments.size())));Weapon loot=catalog==null?weapon(gun,rarity,rng):weapon(catalog,gun.id,rarity,rng);chests.put(id,new Chest(id,tier,loot,cash,plates,accessory));}
    }
    public Set<String> locations(){return Set.copyOf(chests.keySet());}
    public Optional<Chest> unopened(String id){return opened.contains(id)?Optional.empty():Optional.ofNullable(chests.get(id));}
    /** Call only after server confirms reach, unopened world container, and fighter eligibility. */
    public Optional<Chest> open(String id){Chest c=chests.get(id);return c!=null&&opened.add(id)?Optional.of(c):Optional.empty();}
}
