package me.tbrk.uhc;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.*;

public final class TeamManager {

    public static final class UTeam {
        public final int id;
        public UUID leader;
        public final Set<UUID> members = new LinkedHashSet<>();

        UTeam(int id, UUID leader) {
            this.id = id;
            this.leader = leader;
            this.members.add(leader);
        }
    }

    private record Invite(UTeam team, UUID from, long expires) {}

    private final TBRKUHC plugin;
    private final Map<UUID, UTeam> byPlayer = new HashMap<>();
    private final Map<Integer, UTeam> teams = new LinkedHashMap<>();
    private final Map<UUID, Invite> invites = new HashMap<>();
    private int nextId = 1;

    public TeamManager(TBRKUHC plugin) {
        this.plugin = plugin;
    }

    private int maxSize() {
        return plugin.game().teamSize();
    }

    /** Nomor tim selalu 2 digit: 01, 02, ... */
    public static String label(int id) {
        return String.format("%02d", id);
    }

    /** Kode warna & untuk nomor tim; berulang kalau tim lebih banyak dari warna. */
    public String color(int id) {
        List<String> colors = plugin.getConfig().getStringList("tab.team-colors");
        if (colors.isEmpty()) return "&e";
        return colors.get(Math.floorMod(id - 1, colors.size()));
    }

    /** Warna tim sebagai NamedTextColor (untuk warna glow dan nama). */
    public NamedTextColor namedColor(int id) {
        String c = color(id);
        if (c.length() >= 2 && c.charAt(0) == '&') {
            switch (Character.toLowerCase(c.charAt(1))) {
                case '0': return NamedTextColor.BLACK;
                case '1': return NamedTextColor.DARK_BLUE;
                case '2': return NamedTextColor.DARK_GREEN;
                case '3': return NamedTextColor.DARK_AQUA;
                case '4': return NamedTextColor.DARK_RED;
                case '5': return NamedTextColor.DARK_PURPLE;
                case '6': return NamedTextColor.GOLD;
                case '7': return NamedTextColor.GRAY;
                case '8': return NamedTextColor.DARK_GRAY;
                case '9': return NamedTextColor.BLUE;
                case 'a': return NamedTextColor.GREEN;
                case 'b': return NamedTextColor.AQUA;
                case 'c': return NamedTextColor.RED;
                case 'd': return NamedTextColor.LIGHT_PURPLE;
                case 'e': return NamedTextColor.YELLOW;
                default: return NamedTextColor.WHITE;
            }
        }
        return NamedTextColor.WHITE;
    }

    public UTeam get(UUID id) { return byPlayer.get(id); }

    public Collection<UTeam> all() { return teams.values(); }

    public UTeam create(UUID leader) {
        UTeam t = new UTeam(nextId++, leader);
        teams.put(t.id, t);
        byPlayer.put(leader, t);
        plugin.teamUi().refresh(leader);
        return t;
    }

    public String invite(Player from, Player to) {
        if (from.getUniqueId().equals(to.getUniqueId())) return "Tidak bisa invite diri sendiri.";
        if (!plugin.game().isParticipant(to.getUniqueId())) return to.getName() + " bukan peserta UHC.";
        if (byPlayer.containsKey(to.getUniqueId())) return to.getName() + " sudah punya tim.";
        UTeam t = byPlayer.get(from.getUniqueId());
        if (t != null && t.members.size() >= maxSize()) return "Tim sudah penuh (maks " + maxSize() + ").";
        if (t == null) t = create(from.getUniqueId());

        long exp = System.currentTimeMillis() + plugin.getConfig().getInt("team-invite-expire-seconds", 60) * 1000L;
        invites.put(to.getUniqueId(), new Invite(t, from.getUniqueId(), exp));
        to.sendMessage(plugin.prefixed("<yellow>" + TBRKUHC.esc(from.getName())
                + " mengundangmu ke tim. Ketik <green>/team accept</green> atau <red>/team deny</red>."));
        return null;
    }

    public String accept(Player p) {
        Invite inv = invites.remove(p.getUniqueId());
        if (inv == null || inv.expires() < System.currentTimeMillis()) return "Tidak ada invite aktif.";
        if (byPlayer.containsKey(p.getUniqueId())) return "Kamu sudah punya tim.";
        if (!teams.containsKey(inv.team().id)) return "Tim itu sudah bubar.";
        if (inv.team().members.size() >= maxSize()) return "Tim sudah penuh.";
        inv.team().members.add(p.getUniqueId());
        byPlayer.put(p.getUniqueId(), inv.team());
        notifyTeam(inv.team(), "<green>" + TBRKUHC.esc(p.getName()) + " bergabung ke tim.");
        plugin.teamUi().refresh(p.getUniqueId());
        return null;
    }

    public String deny(Player p) {
        Invite inv = invites.remove(p.getUniqueId());
        if (inv == null) return "Tidak ada invite aktif.";
        Player from = Bukkit.getPlayer(inv.from());
        if (from != null) from.sendMessage(plugin.prefixed("<red>" + TBRKUHC.esc(p.getName()) + " menolak invite."));
        return null;
    }

    public String leave(UUID id) {
        UTeam t = byPlayer.remove(id);
        if (t == null) return "Kamu tidak punya tim.";
        plugin.teamUi().refresh(id);
        t.members.remove(id);
        if (t.members.isEmpty()) {
            teams.remove(t.id);
        } else {
            if (t.leader.equals(id)) t.leader = t.members.iterator().next();
            Player p = Bukkit.getPlayer(id);
            notifyTeam(t, "<red>" + TBRKUHC.esc(p != null ? p.getName() : "Seseorang") + " keluar dari tim.");
        }
        return null;
    }

    /** Pemain bergabung langsung ke tim yang masih punya slot (item Gabung Tim). */
    public String joinTeam(Player p, int teamId) {
        if (plugin.game().getPhase() != Game.Phase.LOBBY) return "Tim tidak bisa diubah setelah match dimulai.";
        if (byPlayer.containsKey(p.getUniqueId())) return "Kamu sudah punya tim.";
        UTeam t = teams.get(teamId);
        if (t == null) return "Tim itu sudah bubar.";
        if (t.members.size() >= maxSize()) return "Tim sudah penuh.";
        t.members.add(p.getUniqueId());
        byPlayer.put(p.getUniqueId(), t);
        notifyTeam(t, "<green>" + TBRKUHC.esc(p.getName()) + " bergabung ke tim.");
        plugin.teamUi().refresh(p.getUniqueId());
        return null;
    }

    public void notifyTeam(UTeam t, String msg) {
        for (UUID u : t.members) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.sendMessage(plugin.prefixed(msg));
        }
    }

    public UTeam byId(int id) { return teams.get(id); }

    /** Admin: masukkan pemain ke tim (teamId null = buat tim baru). */
    public String forceAdd(UUID id, Integer teamId) {
        UTeam cur = byPlayer.get(id);
        if (teamId == null) {
            leave(id);
            create(id);
            return null;
        }
        UTeam target = teams.get(teamId);
        if (target == null) return "Tim " + label(teamId) + " tidak ada. Pakai 'new' untuk membuat tim baru.";
        if (cur == target) return "Pemain sudah di tim itu.";
        leave(id);
        target.members.add(id);
        byPlayer.put(id, target);
        Player p = Bukkit.getPlayer(id);
        notifyTeam(target, "<green>" + TBRKUHC.esc(p != null ? p.getName() : "Seseorang") + " dimasukkan ke tim oleh admin.");
        plugin.teamUi().refresh(id);
        return null;
    }

    /** Admin: bubarkan tim. */
    public String disband(int teamId) {
        UTeam t = teams.remove(teamId);
        if (t == null) return "Tim " + label(teamId) + " tidak ada.";
        for (UUID u : t.members) {
            byPlayer.remove(u);
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.sendMessage(plugin.prefixed("<red>Tim kamu dibubarkan oleh admin."));
            plugin.teamUi().refresh(u);
        }
        t.members.clear();
        return null;
    }

    public void clear() {
        byPlayer.clear();
        teams.clear();
        invites.clear();
        nextId = 1;
    }
}
