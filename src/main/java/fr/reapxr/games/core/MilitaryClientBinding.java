package fr.reapxr.games.core;
import java.io.IOException;
import java.util.*;

/** Client-thread state, tied to the currently authenticated packet listener by identity. */
public final class MilitaryClientBinding {
    private final Thread owner=Thread.currentThread();
    private Object listener;
    private GamesNetwork.ClientState state=new GamesNetwork.ClientState();
    private void thread(){if(Thread.currentThread()!=owner)throw new IllegalStateException("Not client thread");}
    public void connect(Object current){thread();Objects.requireNonNull(current);if(listener!=current){listener=current;state=new GamesNetwork.ClientState();}}
    public void disconnect(Object old){thread();if(listener==old){listener=null;state=new GamesNetwork.ClientState();}}
    public boolean accept(Object current,Object sender,byte[] response)throws IOException{
        thread();if(current==null||current!=sender)return false;
        connect(current);return state.accept(response);
    }
    public Optional<byte[]> request(Object current,GamesWire.Request request)throws IOException{
        thread();if(current==null||listener!=current)return Optional.empty();return Optional.of(GamesWire.encodeRequest(request));
    }
    public GamesNetwork.ClientState state(Object current){thread();if(current==null||listener!=current)return new GamesNetwork.ClientState();return state;}
}
