package me.tbrk.uhc;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import com.comphenix.protocol.events.ListenerPriority;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.wrappers.WrappedDataValue;
import com.comphenix.protocol.wrappers.WrappedDataWatcher;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

/**
 * Glow tim: teman satu tim terlihat dengan garis tepi bercahaya (tembus tembok),
 * hanya oleh timnya sendiri. Memakai ProtocolLib (paket metadata entity).
 */
public final class TeamGlow implements AutoCloseable {

    private final TBRKUHC plugin;
    private final ProtocolManager pm;
    private final PacketAdapter adapter;
    private final BukkitTask task;

    private volatile Map<Integer, Integer> entityTeam = Map.of();  // entityId -> nomor tim
    private volatile Map<UUID, Integer> viewerTeam = Map.of();     // pemain -> nomor tim
    private Set<String> active = new HashSet<>();                  // "penonton|target"
    private boolean warned;

    public TeamGlow(TBRKUHC plugin) {
        this.plugin = plugin;
        this.pm = ProtocolLibrary.getProtocolManager();
        this.adapter = new PacketAdapter(plugin, ListenerPriority.NORMAL, PacketType.Play.Server.ENTITY_METADATA) {
            @Override
            public void onPacketSending(PacketEvent event) {
                handle(event);
            }
        };
        pm.addPacketListener(adapter);
        this.task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 10L);
    }

    /** Setiap paket metadata milik teman satu tim diberi bit glow sebelum dikirim ke penonton. */
    private void handle(PacketEvent event) {
        try {
            Player viewer = event.getPlayer();
            if (viewer == null) return;
            PacketContainer packet = event.getPacket();
            int entityId = packet.getIntegers().read(0);
            if (entityId == viewer.getEntityId()) return;

            Integer targetTeam = entityTeam.get(entityId);
            Integer viewerTeamId = viewerTeam.get(viewer.getUniqueId());
            if (targetTeam == null || !targetTeam.equals(viewerTeamId)) return;

            PacketContainer copy = packet.deepClone();
            List<WrappedDataValue> values = copy.getDataValueCollectionModifier().read(0);
            boolean changed = false;
            for (WrappedDataValue v : values) {
                if (v.getIndex() == 0 && v.getValue() instanceof Byte b) {
                    v.setValue((byte) (b | 0x40));
                    changed = true;
                }
            }
            if (changed) {
                copy.getDataValueCollectionModifier().write(0, values);
                event.setPacket(copy);
            }
        } catch (Throwable ignored) {
            // jangan sampai mengganggu server
        }
    }

    private void tick() {
        try {
            Game g = plugin.game();
            boolean on = plugin.getConfig().getBoolean("team-glow.enabled", true)
                    && g.isTeamMode() && g.getPhase() == Game.Phase.RUNNING;

            Map<Integer, Integer> et = new HashMap<>();
            Map<UUID, Integer> vt = new HashMap<>();
            Map<Integer, List<Player>> byTeam = new HashMap<>();
            if (on) {
                for (UUID u : g.participants()) {
                    if (!g.isAlive(u)) continue;
                    Integer tid = g.teamIdOf(u);
                    Player p = Bukkit.getPlayer(u);
                    if (tid == null || p == null) continue;
                    et.put(p.getEntityId(), tid);
                    vt.put(u, tid);
                    byTeam.computeIfAbsent(tid, k -> new ArrayList<>()).add(p);
                }
            }
            entityTeam = et;
            viewerTeam = vt;

            Set<String> now = new HashSet<>();
            for (List<Player> members : byTeam.values()) {
                for (Player viewer : members) {
                    for (Player target : members) {
                        if (viewer.equals(target) || !viewer.getWorld().equals(target.getWorld())) continue;
                        String key = viewer.getUniqueId() + "|" + target.getUniqueId();
                        now.add(key);
                        if (!active.contains(key)) push(viewer, target, true);
                    }
                }
            }
            for (String key : active) {
                if (now.contains(key)) continue;
                String[] parts = key.split("\\|");
                Player viewer = Bukkit.getPlayer(UUID.fromString(parts[0]));
                Player target = Bukkit.getPlayer(UUID.fromString(parts[1]));
                if (viewer != null && target != null) push(viewer, target, false);
            }
            active = now;
        } catch (Throwable t) {
            warnOnce(t);
        }
    }

    private byte flagsOf(Player p) {
        byte f = 0;
        if (p.getFireTicks() > 0) f |= 0x01;
        if (p.isSneaking()) f |= 0x02;
        if (p.isSprinting()) f |= 0x08;
        if (p.isSwimming()) f |= 0x10;
        if (p.hasPotionEffect(PotionEffectType.INVISIBILITY)) f |= 0x20;
        if (p.isGliding()) f |= 0x80;
        return f;
    }

    private void push(Player viewer, Player target, boolean glow) {
        try {
            PacketContainer packet = pm.createPacket(PacketType.Play.Server.ENTITY_METADATA);
            packet.getIntegers().write(0, target.getEntityId());
            byte flags = flagsOf(target);
            if (glow) flags |= 0x40;
            List<WrappedDataValue> values = new ArrayList<>();
            values.add(new WrappedDataValue(0, WrappedDataWatcher.Registry.get(Byte.class), flags));
            packet.getDataValueCollectionModifier().write(0, values);
            pm.sendServerPacket(viewer, packet);
        } catch (Throwable t) {
            warnOnce(t);
        }
    }

    private void warnOnce(Throwable t) {
        if (warned) return;
        warned = true;
        plugin.getLogger().warning("Glow tim bermasalah (ProtocolLib): " + t);
    }

    @Override
    public void close() {
        task.cancel();
        try {
            pm.removePacketListener(adapter);
        } catch (Throwable ignored) {
        }
    }
}
