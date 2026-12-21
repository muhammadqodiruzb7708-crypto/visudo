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

    /** Second dump: permission checks, block-state queries, spear/mace/shield items, resource access (for the server part and the new modules). */
    static void next() {
        String perm = ".*[Pp]ermission.*|hasPermission.*|.*[Ii]sOp.*|isOp|.*[Oo]perator.*|getOps";
        refl("net.minecraft.commands.CommandSourceStack", null, null, perm + "|getPlayer.*|isPlayer|getEntity");
        refl("net.minecraft.commands.Commands", null, ".*[Pp]erm.*|LEVEL.*", perm + "|literal|argument");
        refl("net.minecraft.server.level.ServerPlayer", null, null, perm + "|createCommandSourceStack|sendSystemMessage|displayClientMessage");
        refl("net.minecraft.world.entity.player.Player", null, null, perm + "|sendSystemMessage|displayClientMessage|disableShield|blockUsingItem|attack|stabAttack|.*[Ss]pear.*|.*[Kk]inetic.*|.*[Pp]iercing.*");
        refl("net.minecraft.server.players.PlayerList", null, null, perm + "|getOps|isOp");
        refl("net.minecraft.server.MinecraftServer", null, null, "isSingleplayer.*|isDedicatedServer|isSingleplayerOwner|getPlayerList|getWorldPath|isDedicated.*");
        for (String n : new String[] {"Permissions", "PermissionSet", "Permission", "PermissionLevel", "LevelBasedPermissionSet", "PermissionCheck"}) {
            refl("net.minecraft.server.permissions." + n, null, ".*", ".*");
        }
        refl("net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase", null, null,
            "isSolidRender|canOcclude|isAir|isFaceSturdy|getRenderShape|propagatesSkylightDown|getLightEmission|isCollisionShapeFullBlock|getFluidState|isSolid|getCollisionShape|"
                + "getValues|getBlock|is|isRedstoneConductor|isViewBlocking|getLightBlock|isSuffocating|hasBlockEntity");
        refl("net.minecraft.world.level.block.state.StateHolder", null, null, "getValues|getValue|hasProperty|toString|setValue");
        refl("net.minecraft.world.level.chunk.LevelChunk", null, null, "getSection.*|getHighestSectionPosition|getMinY|getMaxY|getHeight|getSectionsCount|getSections|getHeightmapPos|getFluidState|getBlockState");
        refl("net.minecraft.world.level.chunk.ChunkAccess", null, null, "getSection.*|getHighestSectionPosition|getMinY|getMaxY|getHeight|getSectionsCount|getSections|getHeightmapPos|getHeight");
        refl("net.minecraft.client.Minecraft", null, null, "getResourceManager|getSingleplayerServer|getConnection|isLocalServer|getCurrentServer|startAttack|startUseItem|getTextureManager");
        refl("net.minecraft.server.packs.resources.ResourceManager", null, null, ".*");
        refl("net.minecraft.server.packs.resources.Resource", null, null, ".*");
        refl("net.minecraft.world.item.Items", null, ".*SPEAR.*|MACE|WIND_CHARGE|SHIELD|.*_AXE|BOW|CROSSBOW|TRIDENT|MILK_BUCKET", null);
        refl("net.minecraft.tags.ItemTags", null, ".*SPEAR.*|AXES|SWORDS|PICKAXES|SHOVELS|HOES|.*ENCHANTABLE.*", null);
        refl("net.minecraft.tags.BlockTags", null, ".*ORES.*|.*MINEABLE.*|NEEDS.*|LEAVES|LOGS|CLIMBABLE|.*WATER.*", null);
        refl("net.minecraft.core.component.DataComponents", null, ".*KINETIC.*|.*PIERCING.*|.*ATTACK_RANGE.*|.*WEAPON.*|.*BLOCKS_ATTACKS.*|.*USE_EFFECTS.*|.*SWING.*", null);
        refl("net.minecraft.world.item.KineticWeapon", null, null, ".*");
        refl("net.minecraft.world.item.component.KineticWeapon", null, null, ".*");
        refl("net.minecraft.world.item.component.PiercingWeapon", null, null, ".*");
        refl("net.minecraft.world.item.component.AttackRange", null, null, ".*");
        refl("net.minecraft.world.item.component.BlocksAttacks", null, null, ".*");
        refl("net.minecraft.world.item.MaceItem", null, null, ".*");
        refl("net.minecraft.world.item.ItemStack", null, null, "get|getOrDefault|has|is|getItem|isDamaged|getDamageValue|getMaxDamage|getUseDuration|.*[Ss]pear.*|.*[Kk]inetic.*|.*[Pp]iercing.*|.*[Aa]ttack.*|.*[Ss]tab.*|.*[Ll]unge.*|.*[Bb]lock.*");
        refl("net.minecraft.world.entity.LivingEntity", null, null, "isBlocking|getUseItem|isUsingItem|startUsingItem|releaseUsingItem|stopUsingItem|getUseItemRemainingTicks|.*[Ss]hield.*|.*[Ss]pear.*|.*[Kk]inetic.*|.*[Pp]iercing.*|.*[Ss]tab.*|.*[Ll]unge.*|swing|getItemBySlot|.*[Ff]all.*|getKnownMovement");
        refl("net.minecraft.world.entity.Entity", null, "fallDistance", ".*[Ff]all.*|getKnownMovement|getDeltaMovement|.*[Ll]ungeR.*");
        refl("net.minecraft.client.multiplayer.MultiPlayerGameMode", null, null, "attack|stab.*|.*[Pp]ierc.*|useItem.*|releaseUsingItem|.*[Aa]ttack.*|startDestroyBlock|continueDestroyBlock|ensureHasSentCarriedItem");
        refl("net.minecraft.world.item.enchantment.Enchantments", null, ".*LUNGE.*|.*DENSITY.*|.*BREACH.*|.*WIND_BURST.*", null);
        refl("net.minecraft.world.entity.projectile.windcharge.WindCharge", null, null, "explode|getKnockbackMultiplier|.*[Kk]nockback.*");
        refl("net.minecraft.world.entity.LivingEntity", null, null, "calculateEntityAnimation|jumpFromGround|getJumpPower|.*[Ee]ffect.*|hasEffect");
    }

    /** Third dump, kept short because the CI log keeps only its last lines: permissions, block-state queries, chunks, biome colours. */
    static void last() {
        String perm = ".*[Pp]ermission.*|hasPermission.*|isOp|.*[Oo]perator.*|getOps";
        refl("net.minecraft.commands.CommandSourceStack", null, null, perm);
        refl("net.minecraft.commands.Commands", null, ".*[Pp]erm.*|LEVEL.*", perm);
        refl("net.minecraft.server.level.ServerPlayer", null, null, perm);
        refl("net.minecraft.world.entity.Entity", null, null, perm);
        refl("net.minecraft.server.players.PlayerList", null, null, perm + "|.*[Oo]p.*");
        refl("net.minecraft.server.permissions.Permissions", null, "COMMANDS.*|.*GAMEMASTER.*|.*ADMIN.*", null);
        refl("net.minecraft.server.permissions.PermissionSet", null, null, "hasPermission|.*[Ll]evel.*");
        refl("net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase", null, null,
            "isSolidRender|canOcclude|isAir|isFaceSturdy|getRenderShape|getLightEmission|isCollisionShapeFullBlock|getFluidState|getValues|getBlock|isRedstoneConductor|isViewBlocking|getLightBlock|getMapColor");
        refl("net.minecraft.world.level.chunk.ChunkAccess", null, null, "getSection|getSectionIndex|getMinY|getHeight|getMaxY|getSections|getHighestFilledSectionIndex|getHeight");
        refl("net.minecraft.world.level.biome.Biome", null, null, "get.*Color.*|getSpecialEffects");
        refl("net.minecraft.client.Minecraft", null, null, "getResourceManager|getSingleplayerServer|getConnection|isLocalServer|getCurrentServer");
        refl("net.minecraft.server.packs.resources.ResourceManager", null, null, "getResource");
    }
}
