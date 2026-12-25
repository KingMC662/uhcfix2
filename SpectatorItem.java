package me.tbrk.uhc;

import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/** Item "Spectator Match" untuk pemain yang masuk saat match berlangsung. Klik kanan = menonton sebagai spectator. */
public final class SpectatorItem implements Listener {

    private final TBRKUHC plugin;
    private final NamespacedKey key;

    public SpectatorItem(TBRKUHC plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "spectator_item");
    }

    private ItemStack create() {
        ItemStack it = new ItemStack(Material.ENDER_EYE);
        ItemMeta m = it.getItemMeta();
        m.displayName(TBRKUHC.mm("<yellow><bold>Spectator Match").decoration(TextDecoration.ITALIC, false));
        m.lore(List.of(TBRKUHC.mm("<gray>Klik kanan untuk menonton match").decoration(TextDecoration.ITALIC, false)));
        m.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
        return it;
    }

    public boolean isItem(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    public boolean has(Player p) {
        for (int i = 0; i < p.getInventory().getSize(); i++) {
            if (isItem(p.getInventory().getItem(i))) return true;
        }
        return false;
    }

    public void remove(Player p) {
        for (int i = 0; i < p.getInventory().getSize(); i++) {
            if (isItem(p.getInventory().getItem(i))) p.getInventory().setItem(i, null);
        }
    }

    /** Taruh di slot hotbar kosong, dimulai dari slot paling kanan. */
    public void give(Player p) {
        if (has(p)) return;
        for (int i = 8; i >= 0; i--) {
            ItemStack cur = p.getInventory().getItem(i);
            if (cur == null || cur.getType() == Material.AIR) {
                p.getInventory().setItem(i, create());
                return;
            }
        }
        p.sendMessage(plugin.prefixed("<yellow>Hotbar penuh, kosongkan satu slot agar item Spectator Match bisa diberikan."));
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!isItem(e.getItem())) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        if (!plugin.game().isWaiting(p.getUniqueId())) {
            remove(p);
            return;
        }
        plugin.game().joinSpectate(p);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (isItem(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        boolean moving = isItem(e.getCurrentItem()) || isItem(e.getCursor());
        if (!moving && e.getClick() == ClickType.NUMBER_KEY) {
            moving = isItem(p.getInventory().getItem(e.getHotbarButton()));
        }
        if (moving) e.setCancelled(true);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        e.getDrops().removeIf(this::isItem);
    }
}
