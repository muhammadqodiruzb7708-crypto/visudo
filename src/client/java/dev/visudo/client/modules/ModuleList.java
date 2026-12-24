package dev.visudo.client.modules;

import dev.visudo.core.Modules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Every module the client ships with. A module that fails to build is skipped, the rest still load. */
public final class ModuleList {
    private static final Logger LOG = LoggerFactory.getLogger("visudo");

    private ModuleList() {
    }

    public static void registerAll() {
        add(new SprintModule());
        add(new FullbrightModule());
        add(new ZoomModule());
        add(new FlightModule());
        add(new StepModule());
        add(new AutoWalkModule());
        add(new SafeWalkModule());
        add(new AutoRespawnModule());
        add(new AutoEatModule());
        add(new AutoToolModule());
        add(new ToolSaverModule()); // after auto-tool: it has the last word on a worn tool
        add(new AutoFishModule());
        add(new AutoFarmModule());
        add(new AutoBreedModule());
        add(new LightOverlayModule());
        add(new PhysicsTwinModule());
        add(new JitterCompensatorModule());
        add(new PortalRouterModule());
        add(new AutoBuilderModule());
        add(new CollapseMapModule());
        add(new PearlEscapeModule());
        add(new CrystalSolverModule());
        add(new AutoTrapModule());
        add(new ThreatMatrixModule());
        add(new CombatAdvisorModule());
        add(new NetJitterModule());
        add(new SurvivalOracleModule());
        add(new PixelArtModule());
        add(new WatermarkModule());
        add(new CoordinatesHudModule());
        add(new StatsHudModule());
        add(new KeystrokesModule());
        add(new EspModule());
        add(new NametagsModule());
        add(new TracersModule());
        add(new FreecamModule());
        add(new WaypointsModule());
        add(new OreFinderModule());
        add(new NukerModule());
        add(new VeinMinerModule());
        add(new AutoArmorModule());
        add(new AutoReplenishModule());
        add(new InventorySortModule());
        add(new ChatMacrosModule());
        add(new ProfilerModule());
        add(new FpsBoostModule());
        add(new AutopilotModule());
        add(new KillAuraModule());
        add(new CrystalAuraModule());
        add(new ScaffoldModule());
        add(new SurroundModule());
        add(new ElytraFlyModule());
        add(new HighwayBuilderModule());
        add(new NotebotModule());
        add(new ArmyModule());
    }

    private static void add(dev.visudo.core.Module m) {
        try {
            Modules.register(m);
        } catch (RuntimeException e) {
            LOG.error("Module {} not registered", m.name, e);
        }
    }
}
