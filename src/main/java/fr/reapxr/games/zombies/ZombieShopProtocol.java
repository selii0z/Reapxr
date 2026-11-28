package fr.reapxr.games.zombies;

import java.io.*;
import java.util.*;

/** Fixed-size shop messages; identity is supplied exclusively by the authenticated server connection. */
public final class ZombieShopProtocol {
    private ZombieShopProtocol() {}
    public static final int REQUEST_BYTES=30, RESPONSE_BYTES=40, ALL_OFFERS=(1<<ZombieShopRules.OFFERS.size())-1;
    public enum Status { OPEN, OK, DENIED, UNAVAILABLE, FAILED, WAITING, CLOSED }
    public record Request(UUID token,long sequence,int offer,int quantity) {
        public Request {Objects.requireNonNull(token);if(sequence<=0||offer<0||quantity<0||quantity>10||offer==0&&quantity!=0||offer!=0&&quantity!=1&&quantity!=5&&quantity!=10)throw new IllegalArgumentException("request");}
    }
    public record Response(UUID token,long sequence,Status status,long points,int wave,int availability) {
        public Response {Objects.requireNonNull(token);Objects.requireNonNull(status);if(sequence<0||points<0||wave<1||availability<0||(availability&~ALL_OFFERS)!=0||status==Status.OPEN&&sequence!=0||status!=Status.OPEN&&sequence==0)throw new IllegalArgumentException("response");}
        public Set<Integer> offers(){var ids=new HashSet<Integer>();for(int i=0;i<ZombieShopRules.OFFERS.size();i++)if((availability&(1<<i))!=0)ids.add(ZombieShopRules.OFFERS.get(i).id());return Set.copyOf(ids);}
    }
    public static byte[] encode(Request p)throws IOException {var b=new ByteArrayOutputStream();try(var o=new DataOutputStream(b)){o.writeByte(1);uuid(o,p.token());o.writeLong(p.sequence());o.writeInt(p.offer());o.writeByte(p.quantity());}return b.toByteArray();}
    public static byte[] encode(Response p)throws IOException {var b=new ByteArrayOutputStream();try(var o=new DataOutputStream(b)){o.writeByte(1);uuid(o,p.token());o.writeLong(p.sequence());o.writeByte(p.status().ordinal());o.writeLong(p.points());o.writeInt(p.wave());o.writeShort(p.availability());}return b.toByteArray();}
    public static Request request(byte[] b)throws IOException {try(var i=input(b,REQUEST_BYTES)){return new Request(uuid(i),i.readLong(),i.readInt(),i.readUnsignedByte());}catch(IllegalArgumentException ex){throw new IOException("invalid request",ex);}}
    public static Response response(byte[] b)throws IOException {try(var i=input(b,RESPONSE_BYTES)){UUID token=uuid(i);long seq=i.readLong();int s=i.readUnsignedByte();if(s>=Status.values().length)throw new IOException("status");return new Response(token,seq,Status.values()[s],i.readLong(),i.readInt(),i.readUnsignedShort());}catch(IllegalArgumentException ex){throw new IOException("invalid response",ex);}}
    private static DataInputStream input(byte[] b,int length)throws IOException {if(b==null||b.length!=length||b[0]!=1)throw new IOException("invalid shop packet");var i=new DataInputStream(new ByteArrayInputStream(b));i.readByte();return i;}
    private static void uuid(DataOutputStream o,UUID u)throws IOException{o.writeLong(u.getMostSignificantBits());o.writeLong(u.getLeastSignificantBits());}
    private static UUID uuid(DataInputStream i)throws IOException{return new UUID(i.readLong(),i.readLong());}
}
