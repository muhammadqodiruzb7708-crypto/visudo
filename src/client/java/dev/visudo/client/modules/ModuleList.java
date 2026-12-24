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
        add(new XrayModule());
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
        add(new MacePvpModule());
        add(new CrystalAuraModule());
        add(new ScaffoldModule());
        add(new SurroundModule());
        add(new ElytraFlyModule());
        add(new HighwayBuilderModule());
        add(new NotebotModule());
        add(new ArmyModule());
        add(new AutoTotemModule());
        add(new AutoWeaponModule());
        add(new AutoGappleModule());
        add(new ArmorAlertModule());
        add(new AutoDropModule());
        add(new AutoWaterModule());
        add(new AutoShearModule());
        add(new AutoMountModule());
        add(new AutoTorchModule());
        add(new AutoPotionModule());
        add(new AutoSmeltModule());
        add(new TargetInfoModule());
        add(new EffectAlertModule());
        add(new CombatStatsModule());
        add(new AutoSortChestModule());
        add(new SafeHoleModule());
        add(new CooldownAlertModule());
        add(new TrajectoryModule());
        add(new BoatSpeedModule());
        add(new ChestFinderModule());
        add(new ToolSaverModule());
        add(new HealthAlertModule());
        add(new LightAlertModule());
        add(new BoatFlyModule());
        add(new BoatBoostModule());
        add(new WaterWalkModule());
        add(new InventoryHudModule());
        add(new ShulkerViewModule());
        add(new DayCounterModule());
        add(new AutoLadderModule());
        add(new BoatClutchModule());
        add(new SpiderModule());
        add(new HorseFlyModule());
        add(new BreadcrumbsModule());
        add(new AutoDoorModule());
        add(new DeathCoordsModule());
        add(new ToggleSneakModule());
        add(new DeathPointModule());
        add(new InventoryAlertModule());
        add(new CreeperAlertModule());
        add(new PortalCalcModule());
        add(new MeasureModule());
        add(new AntiAfkModule());
        add(new LandingPreviewModule());
        add(new SchematicBuilderModule());
        add(new ParticleAuraModule());
        add(new HitEffectsModule());
        add(new TreasureHuntModule());
        add(new BuildChallengeModule());
        add(new SpeedrunTimerModule());
        add(new MobHitModule());
        add(new MobShieldModule());
        add(new MobFaceModule());
        add(new TotemHotbarModule());
        add(new ArrowDodgeModule());
    }

    private static void add(dev.visudo.core.Module m) {
        try {
            Modules.register(m);
        } catch (RuntimeException e) {
            LOG.error("Module {} not registered", m.name, e);
        }
    }
}
