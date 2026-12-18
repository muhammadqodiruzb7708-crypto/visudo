package dev.visudo.test;

/** Prints the exact signatures of the classes the fake players need, compactly (never fails the test). */
final class ReflDump {
    private ReflDump() {
    }

    private static String shorten(Object o) {
        return String.valueOf(o).replace("net.minecraft.", "").replace("java.lang.", "").replace("java.util.", "").replace("com.mojang.", "")
            .replace("public ", "").replace("world.entity.", "we.").replace("network.protocol.", "np.");
    }

    static void refl(String cn, String ctorRegex, String fieldRegex, String methodRegex) {
        try {
            Class<?> c = Class.forName(cn);
            Class<?> sup = c.getSuperclass();
            System.out.println("VISUDO-REFL class " + shorten(cn) + " extends " + (sup == null ? "-" : shorten(sup.getName())));
            if (ctorRegex != null) for (java.lang.reflect.Constructor<?> k : c.getDeclaredConstructors()) System.out.println("VISUDO-REFL  c " + shorten(k));
            if (fieldRegex != null) {
                java.util.regex.Pattern p = java.util.regex.Pattern.compile(fieldRegex);
                for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                    if (p.matcher(f.getName()).matches()) System.out.println("VISUDO-REFL  f " + shorten(f));
                }
            }
            if (methodRegex != null) {
                java.util.regex.Pattern p = java.util.regex.Pattern.compile(methodRegex);
                for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
                    if (p.matcher(m.getName()).matches()) System.out.println("VISUDO-REFL  m " + shorten(m));
                }
            }
        } catch (Throwable t) {
            System.out.println("VISUDO-REFL class " + cn + " FAILED " + t);
        }
    }

    static void all() {
        String auth = ".*Authoritative.*|.*ControlledByLocal.*|isEffectiveAi|isImmobile|.*[Ii]nput.*";
        refl("net.minecraft.server.level.ServerPlayer", ".*", "connection|gameMode|clientInformation|server|.*[Ll]oaded.*|lastClientInput|.*[Cc]lient.*",
            "tick|doTick|die|disconnect|clientInformation|updateOptions|resetFallDistance|setClientLoaded|.*Loaded.*|restoreFrom|.*[Rr]espawn.*|"
                + "teleportTo|jumpFromGround|swing|drop|isTextFilteringEnabled|getTabListDisplayName|getIpAddress|" + auth);
        refl("net.minecraft.network.Connection", ".*", "channel|receiving|sending|packetListener|disconnectionHandled|address|.*[Pp]ending.*|.*[Dd]isconn.*",
            "send|isConnected|isConnecting|isMemoryConnection|disconnect|handleDisconnection|setReadOnly|setListenerForServerboundHandshake|setupInboundProtocol|"
                + "setupOutboundProtocol|tick|getPacketListener|flushChannel|getRemoteAddress|getDisconnectionDetails|isOpen|channel.*");
        refl("net.minecraft.server.players.PlayerList", null, null,
            "placeNewPlayer|remove|respawn|getPlayer.*|canPlayerLogin|load.*|save.*|broadcastAll|getPlayers|disconnectAllPlayers|addPlayerToLevel|.*[Ss]ingleplayer.*|isOp|getServer");
        refl("net.minecraft.server.network.CommonListenerCookie", ".*", ".*", ".*");
        refl("net.minecraft.server.level.ClientInformation", ".*", ".*", "createDefault|.*Default.*");
        refl("net.minecraft.server.level.ServerPlayerGameMode", ".*", null, "changeGameModeForPlayer|getGameModeForPlayer|destroyBlock|useItem.*|useItemOn|isCreative|setGameModeForPlayer|tick|handleBlockBreakAction");
        refl("net.minecraft.server.network.ServerGamePacketListenerImpl", ".*", null,
            "disconnect|onDisconnect|tick|resetPosition|teleport.*|send|isSingleplayerOwner|handleMovePlayer|.*[Dd]isconnect.*|latency|getConnection");
        refl("net.minecraft.server.network.ServerCommonPacketListenerImpl", ".*", null, "disconnect|onDisconnect|send|latency|.*Disconnect.*|isSingleplayerOwner");
        refl("net.minecraft.world.entity.Avatar", null, null, ".*");
        refl("net.minecraft.world.entity.LivingEntity", null, null, auth + "|getLastHurtByMob|getLastHurtByMobTimestamp|setLastHurtByMob|aiStep|getSpeed");
        refl("net.minecraft.world.entity.Entity", null, null, auth + "|move|setRot|getRemovalReason|moveRelative");
        refl("net.minecraft.world.entity.player.Player", null, null, auth + "|getAttackStrengthScale|isLocalPlayer");
        refl("net.minecraft.world.entity.player.Inventory", null, null, "getSelectedItem|setSelectedSlot|getSelectedSlot|add|getItem|setItem|selectSlot|removeItem|clearContent|getContainerSize|setSelectedItem");
        refl("net.minecraft.world.entity.player.Input", ".*", null, null);
    }
}
