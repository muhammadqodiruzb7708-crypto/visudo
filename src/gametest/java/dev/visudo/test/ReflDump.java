package dev.visudo.test;

/** Prints the exact signatures of the classes the fake players need (never fails the test). */
final class ReflDump {
    private ReflDump() {
    }

    static void refl(String cn, boolean ctors, boolean fields, String methodRegex) {
        try {
            Class<?> c = Class.forName(cn);
            Class<?> sup = c.getSuperclass();
            System.out.println("VISUDO-REFL class " + cn + " extends " + (sup == null ? "-" : sup.getName()));
            if (ctors) for (java.lang.reflect.Constructor<?> k : c.getDeclaredConstructors()) System.out.println("VISUDO-REFL   ctor " + k);
            if (fields) for (java.lang.reflect.Field f : c.getDeclaredFields()) System.out.println("VISUDO-REFL   field " + f);
            if (methodRegex != null) {
                java.util.regex.Pattern p = java.util.regex.Pattern.compile(methodRegex);
                for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
                    if (p.matcher(m.getName()).matches()) System.out.println("VISUDO-REFL   method " + m);
                }
            }
        } catch (Throwable t) {
            System.out.println("VISUDO-REFL class " + cn + " FAILED " + t);
        }
    }

    static void all() {
        refl("net.minecraft.server.level.ServerPlayer", true, true, ".*");
        refl("net.minecraft.network.Connection", true, true, ".*");
        refl("net.minecraft.server.players.PlayerList", false, false, "(placeNewPlayer|remove|load.*|save.*|getPlayer.*|broadcast.*|respawn|getPlayers|disconnectAllPlayers|canPlayerLogin|get.*Data.*)");
        refl("net.minecraft.server.network.CommonListenerCookie", true, true, ".*");
        refl("net.minecraft.server.level.ClientInformation", true, true, ".*");
        refl("net.minecraft.server.level.ServerPlayerGameMode", true, false, ".*");
        refl("net.minecraft.server.network.ServerGamePacketListenerImpl", true, false, "(disconnect|onDisconnect|tick|resetPosition|teleport.*|handleMovePlayer|send|isSingleplayerOwner|.*Disconnect.*)");
        refl("net.minecraft.server.network.ServerCommonPacketListenerImpl", true, false, ".*");
        refl("net.minecraft.world.entity.LivingEntity", false, true, "(jump.*|travel|aiStep|setJumping|setSpeed|swing|startUsingItem|releaseUsingItem|stopUsingItem|getUseItem.*|isUsingItem|die|setSprinting|getAttackStrengthScale|detectEquipmentUpdates|setItemInHand|getItemInHand|isBlocking|serverAiStep|setNoActionTime|updateFallFlying|getJumpPower)");
        refl("net.minecraft.world.entity.player.Player", false, true, "(attack|swing|resetAttackStrengthTicker|getAttackStrengthScale|getInventory|getAbilities|drop|setItemInHand|getFoodData|getCooldowns|giveExperiencePoints|isCreative|isSpectator|startFallFlying|setSprinting|getCurrentItemAttackStrengthDelay|canInteractWithBlock|blockInteractionRange|entityInteractionRange|tick|aiStep|updateSwingTime)");
        refl("net.minecraft.world.entity.Entity", false, false, "(snapTo|moveTo|absMoveTo|teleportTo|setPos|setYRot|setXRot|setYHeadRot|unsetRemoved|setRemoved|discard|kill|setShiftKeyDown|setOnGround|setDeltaMovement|getEyePosition|lookAt|setSprinting|isRemoved|setCustomName|setCustomNameVisible|addTag|getTags|changeDimension|teleport.*|setPose)");
        refl("net.minecraft.server.MinecraftServer", false, false, "(getPlayerList|getLevel|getAllLevels|.*[Pp]rofile.*|.*Cache.*|.*Resolver.*|isDedicatedServer|usesAuthentication|isSingleplayer|isSingleplayerOwner|getSingleplayerProfile|isSingleplayerOwner)");
        refl("com.mojang.authlib.GameProfile", true, false, "(id|name|getId|getName|properties|getProperties)");
        refl("net.minecraft.core.UUIDUtil", false, false, ".*[Oo]ffline.*");
        refl("net.minecraft.network.protocol.PacketFlow", false, true, "values");
        refl("net.minecraft.world.level.storage.PlayerDataStorage", true, false, "(load.*|save.*)");
        refl("net.minecraft.server.level.ServerLevel", false, false, "(getEntity|getPlayerByUUID|getEntities|players|addNewPlayer|addDuringTeleport|removePlayerImmediately|getChunkSource|getServer)");
        refl("net.minecraft.server.level.ServerChunkCache", false, false, "(move|removeEntity|addEntity|updateChunkForced|.*[Pp]layer.*)");
        refl("net.minecraft.world.entity.ai.attributes.Attributes", false, true, "(x)");
        refl("net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket", true, false, "(createPlayerInitializing|.*)");
        try {
            Class.forName("io.netty.channel.embedded.EmbeddedChannel");
            System.out.println("VISUDO-REFL EmbeddedChannel present");
        } catch (Throwable t) {
            System.out.println("VISUDO-REFL EmbeddedChannel MISSING " + t);
        }
    }
}
