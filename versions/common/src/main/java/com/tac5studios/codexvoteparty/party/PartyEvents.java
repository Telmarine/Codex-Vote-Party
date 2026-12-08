package com.tac5studios.codexvoteparty.party;

import com.tac5studios.codexvoteparty.CodexVoteParty;
import com.tac5studios.codexvoteparty.config.Features;
import com.tac5studios.codexvoteparty.data.PartyData;
import com.tac5studios.codexvoteparty.detect.RewardDetector;
import com.tac5studios.codexvoteparty.menu.PresentMenu;
import com.tac5studios.codexvoteparty.party.styles.BossRun;
import com.tac5studios.codexvoteparty.party.styles.PinataRun;
import com.tac5studios.codexvoteparty.reward.PartyItems;
import com.tac5studios.codexvoteparty.reward.Rewards;
import com.tac5studios.codexvoteparty.util.Msg;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

import java.util.List;

/** Game events: owner-only loot, the party mobs, Presents, the party Vault, login notices. */
@EventBusSubscriber(modid = CodexVoteParty.MOD_ID)
public final class PartyEvents {

    private PartyEvents() {}

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking e) {
        if (e.getEntity() instanceof ServerPlayer viewer) OwnedItems.onStartTracking(viewer, e.getTarget().getId());
    }

    /** Party mobs left over from a crash are removed; reloaded party loot stays owner-only. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide()) return;
        Entity en = e.getEntity();
        if (en.getTags().contains(PinataRun.TAG)) {
            PinataRun run = PinataRun.active();
            if (run == null || !run.adopt(en)) e.setCanceled(true);
        } else if (en.getTags().contains(BossRun.TAG)) {
            BossRun run = BossRun.active();
            if (run == null || !run.adopt(en)) e.setCanceled(true);
        } else if (VaultFx.orphan(en)) {
            e.setCanceled(true);
        } else if (en instanceof ItemEntity item && en.getTags().contains(OwnedItems.TAG)) {
            OwnedItems.onJoin(item);
        }
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent e) {
        if (!e.getLevel().isClientSide()) OwnedItems.forget(e.getEntity().getId());
    }

    // ---------- party mobs ----------

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncoming(LivingIncomingDamageEvent e) {
        Entity target = e.getEntity();
        Entity attacker = e.getSource().getEntity();
        if (attacker != null && target.getTags().contains(PopFx.TAG)) {
            // Already popping: no more hits land (/kill still works)
            e.setCanceled(true);
            return;
        }
        if (target.getTags().contains(PinataRun.TAG) || target.getTags().contains(BossRun.TAG)) {
            // Only players can hurt the party mobs (/kill and the void still work)
            if (!(attacker instanceof ServerPlayer) && !e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
                e.setCanceled(true);
                return;
            }
            // Protection (pinata.toml / boss.toml): less damage from players' hits
            if (attacker instanceof ServerPlayer) {
                double protection = target.getTags().contains(BossRun.TAG) ? BossRun.protection() : PinataRun.protection();
                if (protection > 0) e.setAmount((float) (e.getAmount() * (1 - protection)));
            }
            return;
        }
        if (target instanceof ServerPlayer p) {
            PartyManager.onPlayerHurt(p);
            // The boss's own hits do nothing; its fireballs do normal damage
            Entity direct = e.getSource().getDirectEntity();
            BossRun fight = BossRun.active();
            if (fight != null && direct != null && direct.getTags().contains(BossRun.FIREBALL_TAG)
                    && e.getAmount() >= p.getHealth() && fight.knockOut(p)) {
                // A fireball that would take the last heart knocks the player out instead
                e.setCanceled(true);
                return;
            }
            if (attacker != null && attacker.getTags().contains(BossRun.TAG)
                    && (direct == null || !direct.getTags().contains(BossRun.FIREBALL_TAG))) {
                e.setCanceled(true);
                return;
            }
            BossRun boss = BossRun.active();
            if (boss != null && boss.protects(p) && e.getAmount() >= p.getHealth()
                    && !e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
                e.setAmount(Math.max(0f, p.getHealth() - 1f));
            }
        }
    }

    @SubscribeEvent
    public static void onDamaged(LivingDamageEvent.Post e) {
        if (!(e.getSource().getEntity() instanceof ServerPlayer p)) return;
        float dealt = e.getNewDamage();
        if (e.getEntity() instanceof Llama l && l.getTags().contains(PinataRun.TAG)) {
            PinataRun run = PinataRun.active();
            if (run != null) {
                run.onHit(l, p, dealt);
                if (dealt > 0 && Features.on(Features.Switch.PINATA_STRIKE)) PartyItems.giveStrike(p);
            }
        } else if (e.getEntity().getTags().contains(BossRun.TAG)) {
            BossRun run = BossRun.active();
            if (run != null && run.isBoss(e.getEntity())) {
                run.onHit(p, dealt);
                if (dealt > 0 && Features.on(Features.Switch.BOSS_STRIKE)) PartyItems.giveStrike(p);
            }
        }
    }

    /** The boss's fireballs never break blocks or start fires. */
    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate e) {
        Entity src = e.getExplosion().getDirectSourceEntity();
        if (src != null && src.getTags().contains(BossRun.FIREBALL_TAG)) e.getAffectedBlocks().clear();
    }

    @SubscribeEvent
    @SuppressWarnings("resource")
    public static void onDeath(LivingDeathEvent e) {
        // Beaten by a player: pop like a party balloon instead of falling over (staff /kill still just kills)
        boolean byPlayer = e.getSource().getEntity() instanceof ServerPlayer;
        if (e.getEntity() instanceof Llama l && l.getTags().contains(PinataRun.TAG)) {
            PinataRun run = PinataRun.active();
            if (run != null && byPlayer && run.startPop(l)) {
                e.setCanceled(true);
                return;
            }
            if (run != null && com.tac5studios.codexvoteparty.CodexVoteParty.server() != null) run.onBreak(l, com.tac5studios.codexvoteparty.CodexVoteParty.server());
        } else if (e.getEntity().getTags().contains(BossRun.TAG)) {
            BossRun run = BossRun.active();
            if (run != null && byPlayer && run.isBoss(e.getEntity()) && run.startPop(e.getEntity())) e.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onDrops(LivingDropsEvent e) {
        if (isPartyMob(e.getEntity())) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onXp(LivingExperienceDropEvent e) {
        if (isPartyMob(e.getEntity())) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onMount(EntityMountEvent e) {
        if (e.isMounting() && isPartyMob(e.getEntityBeingMounted())) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onInteractEntity(PlayerInteractEvent.EntityInteract e) {
        // No leads, saddles, chests or taming on the Piñatas
        if (isPartyMob(e.getTarget())) {
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.FAIL);
        }
    }

    private static boolean isPartyMob(Entity e) {
        return e != null && (e.getTags().contains(PinataRun.TAG) || e.getTags().contains(BossRun.TAG));
    }

    // ---------- Presents ----------

    @SubscribeEvent
    public static void onUseItem(PlayerInteractEvent.RightClickItem e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        if (PartyItems.isPresent(e.getItemStack())) {
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
            PresentMenu.open(p, e.getHand());
        }
    }

    @SubscribeEvent
    public static void onUseBlock(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        ItemStack held = e.getItemStack();
        if (PartyItems.isPresent(held)) {
            // Never place a Present as a block; open it instead
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
            if (e.getHand() == InteractionHand.MAIN_HAND || !PartyItems.isPresent(p.getMainHandItem())) PresentMenu.open(p, e.getHand());
            return;
        }
        if (isPartyVault(p, e.getPos())) {
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
            if (e.getHand() != InteractionHand.MAIN_HAND) return;
            if (!PartyItems.isKey(held)) {
                Msg.send(p, "vault_need_key");
                return;
            }
            PartyData.Spot vs = PartyManager.spot(Style.VAULT);
            if (vs != null) VaultFx.hologram(com.tac5studios.codexvoteparty.compat.V.C.level(p), vs);
            // One key at a time: the next one works once this reward has landed
            if (VaultFx.spinning(p)) return;
            List<Rewards.Result> r = Rewards.roll(com.tac5studios.codexvoteparty.CodexVoteParty.server(), "vault", 1);
            if (r.isEmpty()) {
                Msg.send(p, "vault_empty");
                return;
            }
            held.shrink(1);
            if (!VaultFx.open(p, com.tac5studios.codexvoteparty.compat.V.C.level(p), e.getPos(), r)) Rewards.give(p, r);
        }
    }

    @SuppressWarnings("resource")
    private static boolean isPartyVault(ServerPlayer p, BlockPos pos) {
        if (!Features.on(Features.Switch.VAULT)) return false;
        PartyData.Spot spot = PartyManager.spot(Style.VAULT);
        if (spot == null) return false;
        return PartyUtil.spotLevel(com.tac5studios.codexvoteparty.CodexVoteParty.server(), spot) == p.level() && VaultBlock.pos(spot).equals(pos);
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p)) return;
        if (isPartyVault(p, e.getPos()) && !p.isCreative()) e.setCanceled(true);
    }

    // ---------- login ----------

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        com.tac5studios.codexvoteparty.vote.KnownPlayers.remember(p);
        List<PartyData.Pending> waiting = PartyData.get().claims.get(p.getUUID().toString());
        if (waiting != null && !waiting.isEmpty()) Msg.send(p, "claim_login", "count", waiting.size());
        PartyManager.onLogin(p);
        RewardDetector.notifyOnLogin(p);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) PartyManager.removeFromBar(p);
    }
}
