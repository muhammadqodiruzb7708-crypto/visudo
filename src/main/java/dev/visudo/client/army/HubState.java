package dev.visudo.client.army;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.visudo.army.AiHttp;
import dev.visudo.army.AiPlanner;
import dev.visudo.army.ArmyConfig;
import dev.visudo.army.ArmyJson;
import dev.visudo.army.Blueprint;
import dev.visudo.army.Cells;
import dev.visudo.army.Cmd;
import dev.visudo.army.Formation;
import dev.visudo.army.JobSpec;
import dev.visudo.army.Kind;
import dev.visudo.army.Limits;
import dev.visudo.army.OrderKind;
import dev.visudo.army.Plan;
import dev.visudo.army.Role;
import dev.visudo.army.Scheduler;
import dev.visudo.army.Survival;
import dev.visudo.web.ArmyApi;
import dev.visudo.web.WebConsole;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Armiyaning hozirgi holati veb-panel, menyu va karta o'qiydigan JSON ko'rinishida. */
final class HubState {
    private HubState() {
    }

    static void publish(ServerPlayer owner, ServerLevel lv) {
        JsonObject o = new JsonObject();
        o.addProperty("tick", ArmyHub.tick);
        o.addProperty("world", ArmyHub.worldKey);
        JsonObject ow = new JsonObject();
        ow.addProperty("name", owner.getName().getString());
        ow.addProperty("x", Snapshots.r1(owner.getX()));
        ow.addProperty("y", Snapshots.r1(owner.getY()));
        ow.addProperty("z", Snapshots.r1(owner.getZ()));
        ow.addProperty("yaw", Snapshots.r1(owner.getYRot()));
        o.add("owner", ow);

        JsonArray ua = new JsonArray();
        List<String> ids = new ArrayList<>();
        List<double[]> pts = new ArrayList<>();
        List<String> lines = new ArrayList<>();
        for (Unit u : ArmyHub.units.values()) {
            JsonObject j = new JsonObject();
            j.addProperty("id", u.id);
            j.addProperty("name", u.name);
            j.addProperty("role", u.role.key);
            Bot m = u.bot;
            double x = m != null ? m.getX() : u.lastX, y = m != null ? m.getY() : u.lastY, z = m != null ? m.getZ() : u.lastZ;
            j.addProperty("x", Snapshots.r1(x));
            j.addProperty("y", Snapshots.r1(y));
            j.addProperty("z", Snapshots.r1(z));
            j.addProperty("hp", m == null ? 0 : Math.round(m.getHealth()));
            j.addProperty("max", m == null ? 0 : Math.round(m.getMaxHealth()));
            String label = m == null ? "Uzoqda (yuklanmagan)" : u.label;
            j.addProperty("label", label);
            if (m != null) {
                j.addProperty("yaw", Snapshots.r1(m.getYRot()));
                j.addProperty("food", m.getFoodData().getFoodLevel());
                net.minecraft.world.item.ItemStack hand = m.getMainHandItem();
                if (!hand.isEmpty()) j.addProperty("held", Survivor.path(hand.getItem()));
                String arm = Survivor.armorTier(m);
                if (!arm.isEmpty()) j.addProperty("armor", arm);
            }
            if (u.survive && u.surv != null) {
                j.addProperty("surv", u.order == OrderKind.SURVIVE);
                j.addProperty("goal", u.surv.goal.key);
                if (u.order == OrderKind.SURVIVE) {
                    j.addProperty("stage", u.surv.stage);
                    j.addProperty("act", label);
                }
                JsonObject inv = new JsonObject();
                for (var en : u.surv.inv.entrySet()) inv.addProperty(en.getKey(), en.getValue());
                j.add("inv", inv);
                JsonArray ms = new JsonArray();
                for (String k : u.surv.milestones) ms.add(k);
                j.add("ms", ms);
            }
            if (u.order == OrderKind.MOVE || u.order == OrderKind.ATTACK_MOVE || u.order == OrderKind.GUARD || u.order == OrderKind.PATROL) {
                j.addProperty("tx", Snapshots.r1(u.tx));
                j.addProperty("tz", Snapshots.r1(u.tz));
            }
            if (u.jobId != 0) {
                Scheduler.Job job = ArmyHub.scheduler.job(u.jobId);
                if (job != null) j.addProperty("job", job.key);
            }
            ua.add(j);
            if (m != null) {
                ids.add(u.id);
                pts.add(new double[] {x, y + 0.9, z});
            }
            lines.add(u.id + ": " + u.name + " - " + label + (m == null ? "" : String.format(Locale.ROOT, " (%.0f, %.0f, %.0f)", x, y, z)));
        }
        o.add("units", ua);
        ArmyHub.listing = lines;

        JsonArray ea = new JsonArray();
        List<String> eids = new ArrayList<>(), etypes = new ArrayList<>();
        List<double[]> epts = new ArrayList<>();
        for (LivingEntity e : Snapshots.enemies(lv, owner)) {
            JsonObject j = new JsonObject();
            String type = Snapshots.typeKey(e);
            j.addProperty("id", e.getUUID().toString());
            j.addProperty("type", type);
            j.addProperty("x", Snapshots.r1(e.getX()));
            j.addProperty("y", Snapshots.r1(e.getY()));
            j.addProperty("z", Snapshots.r1(e.getZ()));
            j.addProperty("hp", Math.round(e.getHealth()));
            ea.add(j);
            eids.add(e.getUUID().toString());
            etypes.add(type);
            epts.add(new double[] {e.getX(), e.getY() + 0.9, e.getZ()});
        }
        o.add("enemies", ea);
        ArmyHub.snap = new Snapshots.Snap(ids.toArray(new String[0]), pts.toArray(new double[0][]), eids.toArray(new String[0]),
            etypes.toArray(new String[0]), epts.toArray(new double[0][]));

        JsonArray sa = new JsonArray();
        for (String id : ArmyHub.selected) sa.add(id);
        o.add("selected", sa);
        o.add("missions", ArmyJson.missions(ArmyHub.scheduler));
        JsonArray la = new JsonArray();
        for (JsonObject e : ArmyHub.log) la.add(e);
        o.add("log", la);
        o.add("proposal", proposalJson());
        JsonObject ai = new JsonObject();
        ai.addProperty("enabled", !ArmyHub.config.agents().isEmpty());
        o.add("ai", ai);
        JsonObject lim = new JsonObject();
        lim.addProperty("maxDistance", ArmyHub.config.maxDistance());
        lim.addProperty("maxVolume", ArmyHub.config.maxVolume());
        lim.addProperty("maxEdge", 64);
        o.add("limits", lim);
        if (ArmyHub.tick - ArmyHub.lastSchematicList >= 100 || ArmyHub.lastSchematicList > ArmyHub.tick) {
            ArmyHub.lastSchematicList = ArmyHub.tick;
            ArmyHub.schematics = Blueprints.list();
        }
        JsonArray files = new JsonArray();
        for (String f : ArmyHub.schematics) files.add(f);
        o.add("schematics", files);
        o.addProperty("body", BodySwap.keeper() == null ? "" : BodySwap.keeper().name);
        o.addProperty("guards", Guardian.squad() != null);
        o.addProperty("supply", ArmyHub.host.unlimitedSupply() ? "unlimited" : "inventory");
        o.addProperty("dim", lv.dimension().identifier().getPath());
        o.addProperty("mapVer", ArmyHub.explored.ver());
        o.addProperty("mapEpoch", ArmyHub.explored.epoch());
        o.addProperty("chunks", ArmyHub.explored.chunkCount());
        if (Atlas.get() != null) o.add("atlas", Atlas.get().json(owner.getX(), owner.getZ()));
        o.addProperty("maxUnits", ArmyHub.host.maxUnits());
        ArmyHub.stateJson = o.toString();
    }

    private static JsonElement proposalJson() {
        ArmyHub.Proposal p = ArmyHub.proposal;
        if (p == null) return com.google.gson.JsonNull.INSTANCE;
        JsonObject o = new JsonObject();
        o.addProperty("status", p.status());
        o.addProperty("title", p.title());
        o.addProperty("agent", p.agent());
        JsonArray jobs = new JsonArray();
        if (p.plan() != null) {
            for (JobSpec s : p.plan().jobs()) {
                JsonObject j = new JsonObject();
                j.addProperty("id", s.id());
                j.addProperty("title", s.title());
                j.addProperty("kind", s.kind().key);
                JsonArray deps = new JsonArray();
                for (String d : s.deps()) deps.add(d);
                j.add("deps", deps);
                jobs.add(j);
            }
        }
        o.add("jobs", jobs);
        JsonArray w = new JsonArray();
        for (String s : p.warnings()) w.add(s);
        o.add("warnings", w);
        o.addProperty("error", p.error());
        JsonArray t = new JsonArray();
        for (String s : p.tried()) t.add(s);
        o.add("tried", t);
        return o;
    }
}
