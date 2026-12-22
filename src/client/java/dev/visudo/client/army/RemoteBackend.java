package dev.visudo.client.army;

import com.google.gson.JsonObject;
import dev.visudo.web.ArmyApi;
import java.util.concurrent.atomic.AtomicBoolean;

/** What the web page sees when the army runs on a server: every question goes over the game connection. */
final class RemoteBackend implements ArmyApi.Backend {
    private volatile String state = ArmyHub.stateText();
    private volatile long asked;
    private final AtomicBoolean inFlight = new AtomicBoolean();

    @Override
    public String state() {
        long now = System.currentTimeMillis();
        if (now - asked > 250 && inFlight.compareAndSet(false, true)) {
            asked = now;
            ClientRpc.send(ClientRpc.op("state"), 3).whenComplete((r, e) -> {
                inFlight.set(false);
                if (r != null && r.ok() && !r.body().isEmpty()) state = r.body();
            });
        }
        return state;
    }

    @Override
    public String map(int known) {
        return map(known, 0, 0, 0);
    }

    @Override
    public String map(int known, int pal, int epoch, int states) {
        JsonObject o = ClientRpc.op("map");
        o.addProperty("v", known);
        o.addProperty("p", pal);
        o.addProperty("e", epoch);
        o.addProperty("s", states);
        ClientRpc.Reply r = ClientRpc.call(o, 10);
        if (r == null || !r.ok() || r.empty() || r.body().isEmpty()) return null;
        return r.body();
    }

    @Override
    public byte[] resource(String path) {
        return ClientArmy.resource(path);
    }

    @Override
    public String submit(JsonObject command) {
        JsonObject o = ClientRpc.op("submit");
        o.add("cmd", command);
        if (o.toString().length() > 29000) throw new IllegalArgumentException("buyruq juda katta");
        ClientRpc.Reply r = ClientRpc.call(o, 8);
        if (r == null) throw new IllegalArgumentException("server javob bermadi");
        if (!r.ok()) throw new IllegalArgumentException(r.msg());
        return r.msg();
    }
}
