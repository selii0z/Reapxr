package fr.reapxr.games.core;

import java.io.IOException;
import java.util.*;

/** Exact provider registry. Values must be immutable or defensive copies. A caller must hold a durable
 * survival snapshot and freeze external writes before calling replace/clear. Never roll back blindly. */
public final class ModSlotIsolation<T> {
    public interface Provider<T> {
        T capture()throws IOException;
        T empty()throws IOException;
        void validate(T value)throws IOException;
        void replace(T value)throws IOException;
    }
    private final Map<String,Provider<T>> providers;
    public ModSlotIsolation(Set<String> required,Map<String,Provider<T>> providers)throws IOException{
        this.providers=Map.copyOf(providers);
        if(!this.providers.keySet().equals(Set.copyOf(required)))throw new IOException("Unsupported mod slot provider set");
    }
    public Map<String,T> capture()throws IOException{
        var out=new TreeMap<String,T>();for(var e:providers.entrySet())out.put(e.getKey(),Objects.requireNonNull(e.getValue().capture()));
        validate(out);return Map.copyOf(out);
    }
    public void validate(Map<String,T> state)throws IOException{
        if(!providers.keySet().equals(state.keySet()))throw new IOException("Mod slot schema mismatch");
        for(var e:providers.entrySet())e.getValue().validate(Objects.requireNonNull(state.get(e.getKey())));
    }
    public void clear()throws IOException{
        var out=new TreeMap<String,T>();for(var e:providers.entrySet())out.put(e.getKey(),Objects.requireNonNull(e.getValue().empty()));replace(out);
    }
    public void replace(Map<String,T> state)throws IOException{
        state=Map.copyOf(state);validate(state); // all providers validated before first write
        for(var name:new TreeSet<>(providers.keySet()))providers.get(name).replace(state.get(name));
        if(!capture().equals(state))throw new IOException("Mod slot verification failed; retain snapshot");
    }
}
