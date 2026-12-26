package me.tbrk.uhc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Buku Resep di hotbar slot 1: menu semua resep craft khusus UHC beserta susunannya. */
public final class RecipeBook implements Listener {

    public static final int SLOT = 0;
    private static final int[] GRID = {2, 3, 4, 11, 12, 13, 20, 21, 22};
    private static final int RESULT = 15;
    private static final int BACK = 26;
    private static final int[] MENU_SLOTS = {10, 12, 14, 16};

    public static final class MenuGui implements InventoryHolder {
        private Inventory inv;
        private final Map<Integer, Integer> recipeBySlot = new HashMap<>();

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    public static final class DetailGui implements InventoryHolder {
        private Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    /** Satu resep untuk ditampilkan: 9 kotak grid (null = kosong), hasil, dan catatan. */
    private record Entry(String name, ItemStack icon, ItemStack[] grid, ItemStack result, String note) {}

    private final TBRKUHC plugin;
    private final NamespacedKey key;

    public RecipeBook(TBRKUHC plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "recipe_book");
    }

    private static Component plain(String mini) {
        return TBRKUHC.mm(mini).decoration(TextDecoration.ITALIC, false);
    }

    // ---------- item buku ----------

    private ItemStack create() {
        ItemStack it = new ItemStack(Material.BOOK);
        ItemMeta m = it.getItemMeta();
        m.displayName(plain("<yellow><bold>Buku Resep"));
        m.lore(List.of(plain("<gray>Klik kanan untuk melihat resep craft")));
        m.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
        return it;
    }

    public boolean isBook(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    private boolean has(Player p) {
        for (int i = 0; i < p.getInventory().getSize(); i++) {
            if (isBook(p.getInventory().getItem(i))) return true;
        }
        return false;
    }

    /** Taruh di hotbar slot 1; kalau terisi, di slot hotbar kosong pertama. */
    public void give(Player p) {
        if (has(p)) return;
        for (int i = SLOT; i < 9; i++) {
            ItemStack cur = p.getInventory().getItem(i);
            if (cur == null || cur.getType() == Material.AIR) {
                p.getInventory().setItem(i, create());
                return;
            }
        }
    }

    // ---------- daftar resep ----------

    private ItemStack named(Material m, String name) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(plain(name));
        it.setItemMeta(meta);
        return it;
    }

    private List<Entry> entries() {
        List<Entry> list = new ArrayList<>();

        int xpAmount = Math.max(1, plugin.getConfig().getInt("recipes.xp-bottle-amount", 4));
        ItemStack xp = new ItemStack(Material.EXPERIENCE_BOTTLE, xpAmount);
        list.add(new Entry("Experience Bottle", new ItemStack(Material.EXPERIENCE_BOTTLE),
                new ItemStack[]{
                        null, new ItemStack(Material.LAPIS_LAZULI), null,
                        new ItemStack(Material.LAPIS_LAZULI), new ItemStack(Material.GLASS_BOTTLE), new ItemStack(Material.LAPIS_LAZULI),
                        null, new ItemStack(Material.LAPIS_LAZULI), null},
                xp, "1 glass bottle + 4 lapis lazuli = " + xpAmount + " botol"));

        ItemStack gold = new ItemStack(Material.GOLD_INGOT);
        list.add(new Entry("Golden Apple", new ItemStack(Material.GOLDEN_APPLE),
                new ItemStack[]{
                        null, gold, null,
                        gold, new ItemStack(Material.APPLE), gold,
                        null, gold, null},
                new ItemStack(Material.GOLDEN_APPLE), "1 apple + 4 gold ingot"));

        ItemStack iron = new ItemStack(Material.IRON_INGOT);
        list.add(new Entry("Anvil", new ItemStack(Material.ANVIL),
                new ItemStack[]{
                        iron, iron, iron,
                        null, iron, null,
                        iron, iron, iron},
                new ItemStack(Material.ANVIL), "7 iron ingot (tanpa iron block)"));

        ItemStack head = named(Material.PLAYER_HEAD, "<yellow>Kepala pemain (jatuh saat pemain mati)");
        list.add(new Entry("Golden Head", GoldenHead.create(plugin, 1),
                new ItemStack[]{
                        null, null, null,
                        head, new ItemStack(Material.GOLDEN_APPLE), null,
                        null, null, null},
                GoldenHead.create(plugin, 1), "Bentuk bebas: 1 kepala pemain + 1 golden apple"));
        return list;
    }

    // ---------- GUI ----------

    private ItemStack pane() {
        ItemStack it = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta m = it.getItemMeta();
        m.displayName(Component.text(" "));
        it.setItemMeta(m);
        return it;
    }

    public void openMenu(Player p) {
        MenuGui holder = new MenuGui();
        Inventory inv = Bukkit.createInventory(holder, 27, TBRKUHC.mm("<yellow><bold>Resep Craft"));
        holder.inv = inv;
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, pane());

        List<Entry> list = entries();
        for (int i = 0; i < list.size() && i < MENU_SLOTS.length; i++) {
            Entry e = list.get(i);
            ItemStack icon = e.icon().clone();
            ItemMeta m = icon.getItemMeta();
            m.displayName(plain("<yellow><bold>" + e.name()));
            m.lore(List.of(plain("<gray>" + e.note()), Component.empty(), plain("<green>Klik untuk melihat susunan")));
            icon.setItemMeta(m);
            inv.setItem(MENU_SLOTS[i], icon);
            holder.recipeBySlot.put(MENU_SLOTS[i], i);
        }
        p.openInventory(inv);
    }

    private void openDetail(Player p, int index) {
        List<Entry> list = entries();
        if (index < 0 || index >= list.size()) return;
        Entry e = list.get(index);

        DetailGui holder = new DetailGui();
        Inventory inv = Bukkit.createInventory(holder, 27, TBRKUHC.mm("<yellow><bold>" + e.name()));
        holder.inv = inv;
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, pane());

        for (int i = 0; i < GRID.length; i++) {
            inv.setItem(GRID[i], e.grid()[i] == null ? null : e.grid()[i].clone());
        }
        inv.setItem(14, named(Material.ARROW, "<gray>menjadi"));

        ItemStack result = e.result().clone();
        ItemMeta m = result.getItemMeta();
        List<Component> lore = m.lore() == null ? new ArrayList<>() : new ArrayList<>(m.lore());
        lore.add(Component.empty());
        lore.add(plain("<gray>" + e.note()));
        m.lore(lore);
        result.setItemMeta(m);
        inv.setItem(RESULT, result);

        inv.setItem(BACK, named(Material.BARRIER, "<red><bold>Kembali"));
        p.openInventory(inv);
    }

    // ---------- events ----------

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!isBook(e.getItem())) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        openMenu(e.getPlayer());
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        InventoryHolder h = e.getInventory().getHolder();

        if (h instanceof MenuGui menu) {
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;
            Integer index = menu.recipeBySlot.get(e.getSlot());
            if (index != null) Bukkit.getScheduler().runTask(plugin, () -> openDetail(p, index));
            return;
        }
        if (h instanceof DetailGui) {
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;
            if (e.getSlot() == BACK) Bukkit.getScheduler().runTask(plugin, () -> openMenu(p));
            return;
        }

        // buku tidak boleh dipindah
        boolean moving = isBook(e.getCurrentItem()) || isBook(e.getCursor());
        if (!moving && e.getClick() == ClickType.NUMBER_KEY) {
            moving = isBook(p.getInventory().getItem(e.getHotbarButton()));
        }
        if (moving) e.setCancelled(true);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        InventoryHolder h = e.getInventory().getHolder();
        if (h instanceof MenuGui || h instanceof DetailGui) e.setCancelled(true);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (isBook(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        e.getDrops().removeIf(this::isBook);
    }
}
